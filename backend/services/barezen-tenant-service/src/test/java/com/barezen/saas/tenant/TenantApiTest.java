package com.barezen.saas.tenant;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.barezen.saas.tenant.application.ApiSecretBackfill;
import com.barezen.saas.tenant.application.ApiSecretCipher;
import com.barezen.saas.tenant.application.TenantApplicationEntity;
import com.barezen.saas.tenant.application.TenantApplicationRepository;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.ByteBuffer;
import java.nio.channels.Channels;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

/**
 * Tenant 真实端口接口测试。
 *
 * <p>使用 H2 内存库并由 JPA 建表，Flyway 在测试中关闭，不依赖外部 PostgreSQL。</p>
 */
@SpringBootTest(
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {
                "spring.profiles.active=dev",
                "spring.cloud.nacos.discovery.enabled=false",
                "spring.cloud.nacos.config.enabled=false",
                "spring.config.import=",
                "spring.flyway.enabled=false",
                "spring.jpa.hibernate.ddl-auto=create-drop",
                "spring.jpa.open-in-view=false",
                "spring.datasource.url=jdbc:h2:mem:tenantapi;MODE=PostgreSQL;DB_CLOSE_DELAY=-1",
                "spring.datasource.driver-class-name=org.h2.Driver",
                "spring.datasource.username=sa",
                "spring.datasource.password=",
                "management.server.port=0",
                "barezen.security.trust-incoming-trace-parent=false",
                "barezen.tenant.api-secret-encryption-key=MDEyMzQ1Njc4OWFiY2RlZjAxMjM0NTY3ODlhYmNkZWY="
        })
class TenantApiTest {

    private static final ObjectMapper MAPPER = JsonMapper.builder().build();

    /**
     * 桩只把这个 ID 当作不存在的用户，其余 UUID 一律视为存在。
     */
    private static final String MISSING_USER_ID = "00000000-0000-0000-0000-00000000dead";

    private static final String FAIL_USER_ID = "00000000-0000-0000-0000-00000000beef";

    private final HttpClient httpClient = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(5))
            .build();

    /**
     * 成员接口会向身份服务确认用户存在；测试内起一个桩替代真实身份服务。
     */
    private static final HttpServer IDENTITY_STUB = createIdentityStub();

    private static HttpServer createIdentityStub() {
        HttpServer server;
        try {
            server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        } catch (IOException exception) {
            throw new IllegalStateException("无法启动身份服务测试桩", exception);
        }
        server.createContext("/internal-api/v1/identity/users/", exchange -> {
            String path = exchange.getRequestURI().getPath();
            String requestedId = path.substring(path.lastIndexOf('/') + 1);
            String body;
            int status;
            if (MISSING_USER_ID.equals(requestedId)) {
                body = "{\"error\":{\"code\":\"COMMON_NOT_FOUND\",\"message\":\"用户不存在\"}}";
                status = 404;
            } else if (FAIL_USER_ID.equals(requestedId)) {
                // 模拟身份服务故障：不响应直接断开连接
                exchange.close();
                return;
            } else {
                // 与真实身份服务一致，返回包含未知字段的完整用户视图
                body = "{\"data\":{\"id\":\"" + requestedId + "\","
                        + "\"email\":\"user@example.com\",\"displayName\":\"Test User\","
                        + "\"status\":\"ACTIVE\",\"roles\":[\"TENANT_ADMIN\"],"
                        + "\"createdAt\":\"2026-01-01T00:00:00Z\"}}";
                status = 200;
            }
            byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(status, bytes.length);
            Channels.newChannel(exchange.getResponseBody()).write(ByteBuffer.wrap(bytes));
            exchange.close();
        });
        server.start();
        return server;
    }

    @DynamicPropertySource
    private static void registerIdentityStub(DynamicPropertyRegistry registry) {
        registry.add("barezen.clients.identity.base-url",
                () -> "http://127.0.0.1:" + IDENTITY_STUB.getAddress().getPort());
    }

    @AfterAll
    static void stopIdentityStub() {
        IDENTITY_STUB.stop(0);
    }

    @LocalServerPort
    private int serverPort;

    @Autowired
    private TenantApplicationRepository applicationRepository;

    @Autowired
    private ApiSecretCipher secretCipher;

    @Autowired
    private ApiSecretBackfill secretBackfill;

    @Test
    void createsTenantAndReturnsSafeView() throws Exception {
        String slug = uniqueSlug();

        HttpResponse<String> response = post("/internal-api/v1/tenants",
                MAPPER.writeValueAsString(Map.of("name", "Acme Corp", "slug", slug)));

        assertEquals(200, response.statusCode(), response.body());
        Map<String, Object> data = dataOf(response.body());
        assertNotNull(data.get("id"));
        assertEquals("Acme Corp", data.get("name"));
        assertEquals(slug, data.get("slug"));
        assertEquals("ACTIVE", data.get("status"));
        assertNotNull(data.get("createdAt"));
        assertNotNull(data.get("updatedAt"));
        assertFalse(response.body().contains("password"));
        assertFalse(response.body().contains("note"));
    }

    @Test
    void duplicateSlugReturnsConflict() throws Exception {
        String slug = uniqueSlug();
        assertEquals(200, post("/internal-api/v1/tenants",
                tenantBody("First Tenant", slug)).statusCode());

        HttpResponse<String> second = post("/internal-api/v1/tenants",
                tenantBody("Second Tenant", slug));

        assertEquals(409, second.statusCode(), second.body());
        Map<String, Object> error = errorOf(second.body());
        assertEquals("COMMON_CONFLICT", error.get("code"));
        Map<String, Object> details = detailsOf(error);
        assertTrue(details.containsKey("slug"));
    }

    @Test
    void invalidSlugReturnsInvalidArgument() throws Exception {
        HttpResponse<String> response = post("/internal-api/v1/tenants",
                MAPPER.writeValueAsString(Map.of("name", "Invalid Tenant", "slug", "Invalid Slug")));

        assertEquals(400, response.statusCode(), response.body());
        Map<String, Object> error = errorOf(response.body());
        assertEquals("COMMON_INVALID_ARGUMENT", error.get("code"));
        assertTrue(detailsOf(error).containsKey("slug"));
    }

    @Test
    void getsTenantByIdAndSlug() throws Exception {
        String slug = uniqueSlug();
        Map<String, Object> created = dataOf(post("/internal-api/v1/tenants",
                tenantBody("Lookup Tenant", slug)).body());
        String tenantId = (String) created.get("id");

        HttpResponse<String> byId = get("/internal-api/v1/tenants/" + tenantId);
        HttpResponse<String> bySlug = get("/internal-api/v1/tenants?slug=" + slug);

        assertEquals(200, byId.statusCode(), byId.body());
        assertEquals(200, bySlug.statusCode(), bySlug.body());
        assertEquals(tenantId, dataOf(byId.body()).get("id"));
        assertEquals(tenantId, dataOf(bySlug.body()).get("id"));
        assertEquals(slug, dataOf(bySlug.body()).get("slug"));
        assertFalse(byId.body().contains("password"));
        assertFalse(bySlug.body().contains("password"));
    }

    @Test
    void listsTenantsIncludingCreatedOne() throws Exception {
        String slug = uniqueSlug();
        assertEquals(200, post("/internal-api/v1/tenants",
                tenantBody("Listed Tenant", slug)).statusCode());

        HttpResponse<String> response = get("/internal-api/v1/tenants");

        assertEquals(200, response.statusCode(), response.body());
        assertTrue(response.body().startsWith("{\"data\":["));
        assertTrue(response.body().contains(slug));
    }

    @Test
    void paginatesTenantsAndApplications() throws Exception {
        String tenantId = createTenant("Paging Tenant");
        assertEquals(200, post("/internal-api/v1/tenants/" + tenantId + "/applications",
                MAPPER.writeValueAsString(Map.of("name", "Paging App A"))).statusCode());
        assertEquals(200, post("/internal-api/v1/tenants/" + tenantId + "/applications",
                MAPPER.writeValueAsString(Map.of("name", "Paging App B"))).statusCode());

        HttpResponse<String> tenants = get("/internal-api/v1/tenants?page=0&size=1");
        assertEquals(200, tenants.statusCode(), tenants.body());
        assertEquals("1", tenants.headers().firstValue("X-Page-Size").orElse(null));
        assertEquals("0", tenants.headers().firstValue("X-Page").orElse(null));
        assertEquals(1, dataListOf(tenants.body()).size());
        assertTrue(Long.parseLong(tenants.headers().firstValue("X-Total-Count")
                .orElse("0")) >= 2);

        HttpResponse<String> applications = get("/internal-api/v1/tenants/" + tenantId
                + "/applications?page=0&size=1");
        assertEquals(200, applications.statusCode(), applications.body());
        assertEquals("2", applications.headers().firstValue("X-Total-Count").orElse(null));
        assertEquals("1", applications.headers().firstValue("X-Page-Size").orElse(null));
        assertEquals(1, dataListOf(applications.body()).size());
    }

    @Test
    void addsMemberAndListsMembers() throws Exception {
        String tenantId = createTenant("Members Tenant");
        String userId = UUID.randomUUID().toString();

        HttpResponse<String> response = postAsPlatformAdmin(
                "/internal-api/v1/tenants/" + tenantId + "/members",
                MAPPER.writeValueAsString(Map.of("userId", userId, "role", "ADMIN")));

        assertEquals(200, response.statusCode(), response.body());
        Map<String, Object> data = dataOf(response.body());
        assertEquals(tenantId, data.get("tenantId"));
        assertEquals(userId, data.get("userId"));
        assertEquals("ADMIN", data.get("role"));
        assertEquals("ACTIVE", data.get("status"));
        assertNotNull(data.get("id"));

        HttpResponse<String> list = get("/internal-api/v1/tenants/" + tenantId + "/members");
        assertEquals(200, list.statusCode(), list.body());
        List<Map<String, Object>> members = dataListOf(list.body());
        assertEquals(1, members.size());
        assertEquals(userId, members.get(0).get("userId"));
    }

    @Test
    void addMemberWithUnknownUserReturnsNotFound() throws Exception {
        String tenantId = createTenant("Missing Member Tenant");
        String userId = MISSING_USER_ID;

        HttpResponse<String> response = postAsPlatformAdmin(
                "/internal-api/v1/tenants/" + tenantId + "/members",
                MAPPER.writeValueAsString(Map.of("userId", userId, "role", "MEMBER")));

        assertEquals(404, response.statusCode(), response.body());
        Map<String, Object> error = errorOf(response.body());
        assertEquals("COMMON_NOT_FOUND", error.get("code"));
        assertTrue(detailsOf(error).containsKey("userId"));
    }

    @Test
    void addMemberWithUnreachableIdentityServiceReturnsServiceUnavailable() throws Exception {
        String tenantId = createTenant("Identity Down Tenant");

        HttpResponse<String> response = postAsPlatformAdmin(
                "/internal-api/v1/tenants/" + tenantId + "/members",
                MAPPER.writeValueAsString(Map.of("userId", FAIL_USER_ID, "role", "MEMBER")));

        assertEquals(503, response.statusCode(), response.body());
        assertEquals("COMMON_SERVICE_UNAVAILABLE", errorOf(response.body()).get("code"));
    }

    @Test
    void changesMemberRoleAndRemovesMember() throws Exception {
        String tenantId = createTenant("Member Role Tenant");
        String demotedUser = UUID.randomUUID().toString();
        String keptOwner = UUID.randomUUID().toString();

        assertEquals(200, postAsPlatformAdmin("/internal-api/v1/tenants/" + tenantId + "/members",
                MAPPER.writeValueAsString(Map.of("userId", keptOwner, "role", "OWNER")))
                .statusCode());
        assertEquals(200, postAsPlatformAdmin("/internal-api/v1/tenants/" + tenantId + "/members",
                MAPPER.writeValueAsString(Map.of("userId", demotedUser, "role", "OWNER")))
                .statusCode());

        Map<String, Object> member = dataListOf(
                get("/internal-api/v1/tenants/" + tenantId + "/members").body()).stream()
                .filter(item -> demotedUser.equals(item.get("userId")))
                .findFirst().orElseThrow();
        String memberId = (String) member.get("id");

        HttpResponse<String> changed = patchAs(
                "/internal-api/v1/tenants/" + tenantId + "/members/" + memberId + "/role",
                MAPPER.writeValueAsString(Map.of("role", "MEMBER")),
                UUID.fromString(keptOwner));
        assertEquals(200, changed.statusCode(), changed.body());
        assertEquals("MEMBER", dataOf(changed.body()).get("role"));

        HttpResponse<String> removed = deleteAs(
                "/internal-api/v1/tenants/" + tenantId + "/members/" + memberId,
                UUID.fromString(keptOwner));
        assertEquals(204, removed.statusCode(), removed.body());

        List<Map<String, Object>> remaining = dataListOf(
                get("/internal-api/v1/tenants/" + tenantId + "/members").body());
        assertEquals(1, remaining.size());
        assertEquals(keptOwner, remaining.get(0).get("userId"));
        assertEquals("OWNER", remaining.get(0).get("role"));
    }

    @Test
    void keepsAtLeastOneOwner() throws Exception {
        String tenantId = createTenant("Last Owner Tenant");
        String ownerUser = UUID.randomUUID().toString();
        assertEquals(200, postAsPlatformAdmin("/internal-api/v1/tenants/" + tenantId + "/members",
                MAPPER.writeValueAsString(Map.of("userId", ownerUser, "role", "OWNER")))
                .statusCode());

        Map<String, Object> member = dataListOf(
                get("/internal-api/v1/tenants/" + tenantId + "/members").body()).get(0);
        String memberId = (String) member.get("id");

        HttpResponse<String> changed = patchAs(
                "/internal-api/v1/tenants/" + tenantId + "/members/" + memberId + "/role",
                MAPPER.writeValueAsString(Map.of("role", "MEMBER")),
                UUID.fromString(ownerUser));
        assertEquals(400, changed.statusCode(), changed.body());
        assertEquals("COMMON_INVALID_ARGUMENT", errorOf(changed.body()).get("code"));

        HttpResponse<String> removed = deleteAs(
                "/internal-api/v1/tenants/" + tenantId + "/members/" + memberId,
                UUID.fromString(ownerUser));
        assertEquals(400, removed.statusCode(), removed.body());
        assertEquals("COMMON_INVALID_ARGUMENT", errorOf(removed.body()).get("code"));
    }

    @Test
    void memberRoleIsRequiredForMemberManagement() throws Exception {
        String tenantId = createTenant("Role Enforced Tenant");
        UUID ownerUser = UUID.randomUUID();
        UUID memberUser = UUID.randomUUID();
        UUID adminUser = UUID.randomUUID();
        assertEquals(200, postAsPlatformAdmin("/internal-api/v1/tenants/" + tenantId + "/members",
                MAPPER.writeValueAsString(Map.of(
                        "userId", ownerUser.toString(), "role", "OWNER"))).statusCode());
        assertEquals(200, postAsPlatformAdmin("/internal-api/v1/tenants/" + tenantId + "/members",
                MAPPER.writeValueAsString(Map.of(
                        "userId", memberUser.toString(), "role", "MEMBER"))).statusCode());
        assertEquals(200, postAsPlatformAdmin("/internal-api/v1/tenants/" + tenantId + "/members",
                MAPPER.writeValueAsString(Map.of(
                        "userId", adminUser.toString(), "role", "ADMIN"))).statusCode());
        Map<String, Object> ownerMember = dataListOf(
                get("/internal-api/v1/tenants/" + tenantId + "/members").body()).stream()
                .filter(item -> ownerUser.toString().equals(item.get("userId")))
                .findFirst().orElseThrow();
        String ownerMemberId = (String) ownerMember.get("id");
        Map<String, Object> plainMember = dataListOf(
                get("/internal-api/v1/tenants/" + tenantId + "/members").body()).stream()
                .filter(item -> memberUser.toString().equals(item.get("userId")))
                .findFirst().orElseThrow();
        String plainMemberId = (String) plainMember.get("id");

        HttpResponse<String> demoteByMember = patchAs(
                "/internal-api/v1/tenants/" + tenantId + "/members/" + ownerMemberId + "/role",
                MAPPER.writeValueAsString(Map.of("role", "MEMBER")), memberUser);
        HttpResponse<String> removeByMember = deleteAs(
                "/internal-api/v1/tenants/" + tenantId + "/members/" + ownerMemberId,
                memberUser);
        HttpResponse<String> promoteByMember = patchAs(
                "/internal-api/v1/tenants/" + tenantId + "/members/" + plainMemberId + "/role",
                MAPPER.writeValueAsString(Map.of("role", "OWNER")), memberUser);
        HttpResponse<String> demoteOwnerByAdmin = patchAs(
                "/internal-api/v1/tenants/" + tenantId + "/members/" + ownerMemberId + "/role",
                MAPPER.writeValueAsString(Map.of("role", "MEMBER")), adminUser);
        HttpResponse<String> removeOwnerByAdmin = deleteAs(
                "/internal-api/v1/tenants/" + tenantId + "/members/" + ownerMemberId,
                adminUser);

        assertEquals(403, demoteByMember.statusCode(), demoteByMember.body());
        assertEquals("COMMON_FORBIDDEN", errorOf(demoteByMember.body()).get("code"));
        assertEquals(403, removeByMember.statusCode(), removeByMember.body());
        assertEquals(403, promoteByMember.statusCode(), promoteByMember.body());
        assertEquals(403, demoteOwnerByAdmin.statusCode(), demoteOwnerByAdmin.body());
        assertEquals(403, removeOwnerByAdmin.statusCode(), removeOwnerByAdmin.body());

        HttpResponse<String> promoteByAdmin = patchAs(
                "/internal-api/v1/tenants/" + tenantId + "/members/" + plainMemberId + "/role",
                MAPPER.writeValueAsString(Map.of("role", "ADMIN")), adminUser);
        assertEquals(200, promoteByAdmin.statusCode(), promoteByAdmin.body());
        assertEquals("ADMIN", dataOf(promoteByAdmin.body()).get("role"));
    }

    @Test
    void memberManagementRequiresCallerIdentity() throws Exception {
        String tenantId = createTenant("Missing Caller Tenant");
        UUID ownerUser = UUID.randomUUID();
        assertEquals(200, postAsPlatformAdmin("/internal-api/v1/tenants/" + tenantId + "/members",
                MAPPER.writeValueAsString(Map.of(
                        "userId", ownerUser.toString(), "role", "OWNER"))).statusCode());
        String ownerMemberId = (String) dataListOf(
                get("/internal-api/v1/tenants/" + tenantId + "/members").body())
                .get(0).get("id");

        HttpResponse<String> add = post("/internal-api/v1/tenants/" + tenantId + "/members",
                MAPPER.writeValueAsString(Map.of(
                        "userId", UUID.randomUUID().toString(), "role", "MEMBER")));
        HttpResponse<String> change = patch(
                "/internal-api/v1/tenants/" + tenantId + "/members/" + ownerMemberId + "/role",
                MAPPER.writeValueAsString(Map.of("role", "MEMBER")));
        HttpResponse<String> remove = delete(
                "/internal-api/v1/tenants/" + tenantId + "/members/" + ownerMemberId);

        assertEquals(401, add.statusCode(), add.body());
        assertEquals(401, change.statusCode(), change.body());
        assertEquals(401, remove.statusCode(), remove.body());
    }

    @Test
    void listsTenantsForCurrentUser() throws Exception {
        UUID userId = UUID.randomUUID();
        String tenantId = createTenant("My Tenant");
        assertEquals(200, postAsPlatformAdmin("/internal-api/v1/tenants/" + tenantId + "/members",
                MAPPER.writeValueAsString(Map.of("userId", userId.toString(), "role", "MEMBER")))
                .statusCode());
        String otherTenant = createTenant("Other Tenant");

        HttpResponse<String> mine = getWithUser("/internal-api/v1/tenants/my", userId);
        assertEquals(200, mine.statusCode(), mine.body());
        List<Map<String, Object>> tenants = dataListOf(mine.body());
        assertEquals(1, tenants.size());
        assertEquals(tenantId, tenants.get(0).get("id"));

        HttpResponse<String> applications = getWithUser(
                "/internal-api/v1/tenants/my/" + tenantId + "/applications", userId);
        assertEquals(200, applications.statusCode(), applications.body());

        HttpResponse<String> otherApplications = getWithUser(
                "/internal-api/v1/tenants/my/" + otherTenant + "/applications", userId);
        assertEquals(404, otherApplications.statusCode(), otherApplications.body());
    }

    @Test
    void myTenantsWithoutUserReturnsUnauthorized() throws Exception {
        HttpResponse<String> response = get("/internal-api/v1/tenants/my");

        assertEquals(401, response.statusCode(), response.body());
    }

    @Test
    void duplicateMemberReturnsConflict() throws Exception {
        String tenantId = createTenant("Duplicate Member Tenant");
        String userId = UUID.randomUUID().toString();
        String body = MAPPER.writeValueAsString(Map.of("userId", userId, "role", "MEMBER"));
        assertEquals(200, postAsPlatformAdmin("/internal-api/v1/tenants/" + tenantId + "/members",
                body).statusCode());

        HttpResponse<String> second = postAsPlatformAdmin(
                "/internal-api/v1/tenants/" + tenantId + "/members", body);

        assertEquals(409, second.statusCode(), second.body());
        Map<String, Object> error = errorOf(second.body());
        assertEquals("COMMON_CONFLICT", error.get("code"));
        assertTrue(detailsOf(error).containsKey("userId"));
    }

    @Test
    void invalidRoleReturnsInvalidArgument() throws Exception {
        String tenantId = createTenant("Invalid Role Tenant");

        HttpResponse<String> response = postAsPlatformAdmin(
                "/internal-api/v1/tenants/" + tenantId + "/members",
                MAPPER.writeValueAsString(Map.of(
                        "userId", UUID.randomUUID().toString(), "role", "SUPERADMIN")));

        assertEquals(400, response.statusCode(), response.body());
        Map<String, Object> error = errorOf(response.body());
        assertEquals("COMMON_INVALID_ARGUMENT", error.get("code"));
        assertTrue(detailsOf(error).containsKey("role"));
    }

    @Test
    void createsApplicationAndReturnsClientId() throws Exception {
        String tenantId = createTenant("Application Tenant");

        HttpResponse<String> response = post("/internal-api/v1/tenants/" + tenantId + "/applications",
                MAPPER.writeValueAsString(Map.of("name", "Checkout App")));

        assertEquals(200, response.statusCode(), response.body());
        Map<String, Object> data = dataOf(response.body());
        assertNotNull(data.get("id"));
        assertEquals(tenantId, data.get("tenantId"));
        assertEquals("Checkout App", data.get("name"));
        assertEquals("ACTIVE", data.get("status"));
        String clientId = (String) data.get("clientId");
        assertNotNull(clientId);
        assertTrue(clientId.matches("^app_[0-9a-f]{24}$"), "clientId 格式不正确: " + clientId);
        String apiKey = (String) data.get("apiKey");
        assertNotNull(apiKey);
        assertTrue(apiKey.startsWith("bz_live_"));
        String apiSecret = (String) data.get("apiSecret");
        assertNotNull(apiSecret);
        assertTrue(apiSecret.startsWith("bz_sk_"));
        assertNotNull(data.get("apiKeyPrefix"));

        HttpResponse<String> list = get("/internal-api/v1/tenants/" + tenantId + "/applications");
        assertEquals(200, list.statusCode(), list.body());
        List<Map<String, Object>> applications = dataListOf(list.body());
        assertEquals(1, applications.size());
        assertEquals(clientId, applications.get(0).get("clientId"));
        assertEquals(null, applications.get(0).get("apiKey"));
        assertEquals(null, applications.get(0).get("apiSecret"));
        assertEquals(data.get("apiKeyPrefix"), applications.get(0).get("apiKeyPrefix"));

        HttpRequest verifyRequest = HttpRequest.newBuilder()
                .uri(URI.create("http://127.0.0.1:" + serverPort
                        + "/internal-api/v1/tenants/applications/verify"))
                .header("X-Api-Key", apiKey)
                .GET()
                .build();
        HttpResponse<String> verify = httpClient.send(verifyRequest,
                HttpResponse.BodyHandlers.ofString());
        assertEquals(200, verify.statusCode(), verify.body());
        assertEquals(tenantId, dataOf(verify.body()).get("tenantId"));
        assertEquals(null, dataOf(verify.body()).get("apiSecret"));

        HttpResponse<String> signatureVerify = verifySignatureKey(apiKey);
        assertEquals(200, signatureVerify.statusCode(), signatureVerify.body());
        assertEquals(tenantId, dataOf(signatureVerify.body()).get("tenantId"));
        assertEquals(data.get("id"), dataOf(signatureVerify.body()).get("id"));
        assertEquals(apiSecret, dataOf(signatureVerify.body()).get("apiSecret"));
    }

    @Test
    void storesApiSecretEncryptedAndBackfillsLegacyPlaintext() throws Exception {
        String tenantId = createTenant("Encrypted Secret Tenant");
        HttpResponse<String> created = post("/internal-api/v1/tenants/" + tenantId
                        + "/applications",
                MAPPER.writeValueAsString(Map.of("name", "Encrypted App")));
        assertEquals(200, created.statusCode(), created.body());
        Map<String, Object> data = dataOf(created.body());
        String applicationId = String.valueOf(data.get("id"));
        String apiKey = String.valueOf(data.get("apiKey"));
        String apiSecret = String.valueOf(data.get("apiSecret"));

        TenantApplicationEntity stored = applicationRepository.findById(UUID.fromString(applicationId))
                .orElseThrow();
        assertTrue(stored.getApiSecret().startsWith("enc:v1:"), "数据库中应保存密文");
        assertFalse(stored.getApiSecret().contains(apiSecret));
        assertEquals(apiSecret, secretCipher.decrypt(stored.getApiSecret()));

        String legacySecret = "bz_sk_legacy-plaintext-secret";
        stored.setApiSecret(legacySecret);
        applicationRepository.saveAndFlush(stored);

        assertTrue(secretBackfill.backfillLegacySecrets() >= 1);
        TenantApplicationEntity migrated = applicationRepository.findById(UUID.fromString(applicationId))
                .orElseThrow();
        assertTrue(migrated.getApiSecret().startsWith("enc:v1:"));
        HttpResponse<String> verify = verifySignatureKey(apiKey);
        assertEquals(200, verify.statusCode(), verify.body());
        assertEquals(legacySecret, dataOf(verify.body()).get("apiSecret"));
    }

    @Test
    void duplicateApplicationNameReturnsConflict() throws Exception {
        String tenantId = createTenant("Duplicate App Tenant");
        String body = MAPPER.writeValueAsString(Map.of("name", "Portal"));
        assertEquals(200, post("/internal-api/v1/tenants/" + tenantId + "/applications",
                body).statusCode());

        HttpResponse<String> second = post("/internal-api/v1/tenants/" + tenantId + "/applications", body);

        assertEquals(409, second.statusCode(), second.body());
        assertEquals("COMMON_CONFLICT", errorOf(second.body()).get("code"));
    }

    @Test
    void unknownTenantReturnsNotFound() throws Exception {
        String missingTenantId = UUID.randomUUID().toString();

        HttpResponse<String> byId = get("/internal-api/v1/tenants/" + missingTenantId);
        HttpResponse<String> addMember = postAsPlatformAdmin(
                "/internal-api/v1/tenants/" + missingTenantId + "/members",
                MAPPER.writeValueAsString(Map.of(
                        "userId", UUID.randomUUID().toString(), "role", "MEMBER")));

        assertEquals(404, byId.statusCode(), byId.body());
        assertEquals(404, addMember.statusCode(), addMember.body());
        assertEquals("COMMON_NOT_FOUND", errorOf(byId.body()).get("code"));
        assertEquals("COMMON_NOT_FOUND", errorOf(addMember.body()).get("code"));
    }

    @Test
    void rotatesAndDisablesApplicationKey() throws Exception {
        String tenantId = createTenant("Rotate Tenant");
        Map<String, Object> created = dataOf(post(
                "/internal-api/v1/tenants/" + tenantId + "/applications",
                MAPPER.writeValueAsString(Map.of("name", "Rotate App"))).body());
        String applicationId = (String) created.get("id");
        String oldKey = (String) created.get("apiKey");
        String oldSecret = (String) created.get("apiSecret");

        Map<String, Object> rotated = dataOf(post(
                "/internal-api/v1/tenants/" + tenantId + "/applications/" + applicationId
                        + "/rotate-key", "").body());
        String newKey = (String) rotated.get("apiKey");
        String newSecret = (String) rotated.get("apiSecret");
        assertNotNull(newKey);
        assertNotNull(newSecret);
        assertFalse(oldKey.equals(newKey));
        assertFalse(oldSecret.equals(newSecret));
        assertEquals(401, verifyKey(oldKey).statusCode());
        assertEquals(200, verifyKey(newKey).statusCode());
        // verify 只确认 Key 有效，绝不能回传签名密钥
        assertEquals(null, dataOf(verifyKey(newKey).body()).get("apiSecret"));
        assertEquals(tenantId, dataOf(verifyKey(newKey).body()).get("tenantId"));
        assertEquals(401, verifySignatureKey(oldKey).statusCode());
        HttpResponse<String> signatureVerify = verifySignatureKey(newKey);
        assertEquals(200, signatureVerify.statusCode(), signatureVerify.body());
        assertEquals(newSecret, dataOf(signatureVerify.body()).get("apiSecret"));

        assertEquals(200, post("/internal-api/v1/tenants/" + tenantId + "/applications/"
                + applicationId + "/disable", "").statusCode());
        assertEquals(401, verifyKey(newKey).statusCode());
        assertEquals(401, verifySignatureKey(newKey).statusCode());

        HttpResponse<String> audit = get("/internal-api/v1/tenants/" + tenantId
                + "/applications/" + applicationId + "/audit");
        assertEquals(200, audit.statusCode(), audit.body());
        List<String> actions = dataListOf(audit.body()).stream()
                .map(item -> (String) item.get("action")).toList();
        assertTrue(actions.contains("CREATED"));
        assertTrue(actions.contains("KEY_ROTATED"));
        assertTrue(actions.contains("DISABLED"));
    }

    private HttpResponse<String> verifyKey(String apiKey) throws Exception {
        return verifyAt("/internal-api/v1/tenants/applications/verify", apiKey);
    }

    private HttpResponse<String> verifySignatureKey(String apiKey) throws Exception {
        return verifyAt("/internal-api/v1/open-api-applications/verify", apiKey);
    }

    private HttpResponse<String> verifyAt(String path, String apiKey) throws Exception {
        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create("http://127.0.0.1:" + serverPort + path))
                .header("X-Api-Key", apiKey)
                .GET()
                .build();
        return httpClient.send(request, HttpResponse.BodyHandlers.ofString());
    }

    @Test
    void statsReportTenantCounts() throws Exception {
        String tenantId = createTenant("Stats Tenant");

        HttpResponse<String> response = get("/internal-api/v1/tenants/stats");

        assertEquals(200, response.statusCode(), response.body());
        Map<String, Object> data = dataOf(response.body());
        assertTrue(((Number) data.get("total")).longValue() >= 1);
        assertTrue(((Number) data.get("active")).longValue() >= 1);
        assertNotNull(tenantId);
    }

    private String createTenant(String name) throws Exception {
        HttpResponse<String> response = post("/internal-api/v1/tenants",
                tenantBody(name, uniqueSlug()));
        assertEquals(200, response.statusCode(), response.body());
        return (String) dataOf(response.body()).get("id");
    }

    private HttpResponse<String> post(String path, String body) throws Exception {
        return request("POST", path, body);
    }

    private HttpResponse<String> request(String method, String path, String body)
            throws Exception {
        return request(method, path, body, null, null);
    }

    private HttpResponse<String> request(String method, String path, String body,
                                         UUID userId, String roles) throws Exception {
        HttpRequest.Builder builder = HttpRequest.newBuilder()
                .uri(URI.create("http://127.0.0.1:" + serverPort + path))
                .timeout(Duration.ofSeconds(10))
                .header("Content-Type", "application/json");
        if (userId != null) {
            builder.header("X-BareZen-User-Id", userId.toString());
        }
        if (roles != null) {
            builder.header("X-BareZen-Roles", roles);
        }
        builder.method(method, HttpRequest.BodyPublishers.ofString(body));
        return httpClient.send(builder.build(), HttpResponse.BodyHandlers.ofString());
    }

    private HttpResponse<String> postAsPlatformAdmin(String path, String body)
            throws Exception {
        return request("POST", path, body, UUID.randomUUID(), "ADMIN");
    }

    private HttpResponse<String> patchAs(String path, String body, UUID userId)
            throws Exception {
        return request("PATCH", path, body, userId, null);
    }

    private HttpResponse<String> deleteAs(String path, UUID userId) throws Exception {
        return request("DELETE", path, "", userId, null);
    }

    private HttpResponse<String> patch(String path, String body) throws Exception {
        return request("PATCH", path, body);
    }

    private HttpResponse<String> delete(String path) throws Exception {
        return request("DELETE", path, "");
    }

    private HttpResponse<String> getWithUser(String path, UUID userId) throws Exception {
        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create("http://127.0.0.1:" + serverPort + path))
                .timeout(Duration.ofSeconds(10))
                .header("X-BareZen-User-Id", userId.toString())
                .GET()
                .build();
        return httpClient.send(request, HttpResponse.BodyHandlers.ofString());
    }

    private HttpResponse<String> get(String path) throws Exception {
        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create("http://127.0.0.1:" + serverPort + path))
                .timeout(Duration.ofSeconds(10))
                .GET()
                .build();
        return httpClient.send(request, HttpResponse.BodyHandlers.ofString());
    }

    private static String uniqueSlug() {
        return "t" + UUID.randomUUID().toString().replace("-", "").substring(0, 12);
    }

    private static String tenantBody(String name, String slug) throws Exception {
        return MAPPER.writeValueAsString(Map.of("name", name, "slug", slug));
    }

    private static Map<String, Object> dataOf(String body) {
        Map<String, Object> root = parse(body);
        @SuppressWarnings("unchecked")
        Map<String, Object> data = (Map<String, Object>) root.get("data");
        assertNotNull(data, "响应缺少 data: " + body);
        return data;
    }

    @SuppressWarnings("unchecked")
    private static List<Map<String, Object>> dataListOf(String body) {
        Map<String, Object> root = parse(body);
        Object data = root.get("data");
        assertTrue(data instanceof List<?>, "响应缺少 data 列表: " + body);
        return (List<Map<String, Object>>) data;
    }

    private static Map<String, Object> errorOf(String body) {
        Map<String, Object> root = parse(body);
        @SuppressWarnings("unchecked")
        Map<String, Object> error = (Map<String, Object>) root.get("error");
        assertNotNull(error, "响应缺少 error: " + body);
        return error;
    }

    private static Map<String, Object> parse(String body) {
        return MAPPER.readValue(body, new TypeReference<Map<String, Object>>() {
        });
    }

    private static Map<String, Object> detailsOf(Map<String, Object> error) {
        Object details = error.get("details");
        assertTrue(details instanceof Map<?, ?>, "错误缺少 details: " + error);
        @SuppressWarnings("unchecked")
        Map<String, Object> result = (Map<String, Object>) details;
        return result;
    }
}