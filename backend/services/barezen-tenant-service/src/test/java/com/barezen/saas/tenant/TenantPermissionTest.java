package com.barezen.saas.tenant;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

/**
 * 权限点校验的集成测试。
 *
 * <p>启用认证后，服务端按 {@code X-BareZen-Permissions} 头校验接口权限：
 * 缺少权限返回 403，具备权限正常放行。该头由网关写入并清理伪造值。</p>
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
                "spring.datasource.url=jdbc:h2:mem:tenantperm;MODE=PostgreSQL;DB_CLOSE_DELAY=-1",
                "spring.datasource.driver-class-name=org.h2.Driver",
                "spring.datasource.username=sa",
                "spring.datasource.password=",
                "management.server.port=0",
                "barezen.security.authentication-enabled=true",
                "barezen.security.internal-token=test-internal-token",
                "barezen.security.cors.allowed-origins=http://127.0.0.1:5173",
                "barezen.security.trust-incoming-trace-parent=false"
        })
class TenantPermissionTest {

    private static final ObjectMapper MAPPER = JsonMapper.builder().build();

    private final HttpClient httpClient = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(5))
            .build();

    @LocalServerPort
    private int serverPort;

    @Test
    void writeWithoutPermissionIsForbidden() throws Exception {
        HttpResponse<String> response = post("/internal-api/v1/tenants",
                Map.of("name", "无权限租户", "slug", "no-permission"),
                "TENANT.READ");

        assertEquals(403, response.statusCode(), response.body());
        assertEquals("COMMON_FORBIDDEN", errorOf(response.body()).get("code"));
    }

    @Test
    void writeWithPermissionIsAllowed() throws Exception {
        HttpResponse<String> response = post("/internal-api/v1/tenants",
                Map.of("name", "有权限租户", "slug", "with-permission"),
                "TENANT.WRITE");

        assertEquals(200, response.statusCode(), response.body());
        Map<String, Object> data = dataOf(response.body());
        assertEquals("有权限租户", data.get("name"));
    }

    @Test
    void readWithoutPermissionIsForbidden() throws Exception {
        HttpResponse<String> response = get("/internal-api/v1/tenants", "CATALOG.READ");

        assertEquals(403, response.statusCode(), response.body());
    }

    @Test
    void readWithPermissionIsAllowed() throws Exception {
        HttpResponse<String> response = get("/internal-api/v1/tenants", "TENANT.READ");

        assertEquals(200, response.statusCode(), response.body());
    }

    @Test
    void missingPermissionHeaderIsForbidden() throws Exception {
        HttpResponse<String> response = post("/internal-api/v1/tenants",
                Map.of("name", "无头租户", "slug", "no-header"), null);

        assertEquals(403, response.statusCode(), response.body());
    }

    @Test
    void permittedInternalEndpointNeedsNoPermissionPoint() throws Exception {
        HttpResponse<String> response = get("/internal-api/v1/service-info", null);

        assertEquals(200, response.statusCode(), response.body());
        assertNotNull(dataOf(response.body()).get("service"));
    }

    @Test
    void signatureVerifyRequiresInternalTokenAndReturnsSecretWithToken() throws Exception {
        HttpResponse<String> noToken = get("/internal-api/v1/open-api-applications/verify",
                null);
        assertEquals(403, noToken.statusCode(), noToken.body());

        HttpResponse<String> tenant = post("/internal-api/v1/tenants",
                Map.of("name", "验签租户", "slug", "signature-verify-tenant"), "TENANT.WRITE");
        assertEquals(200, tenant.statusCode(), tenant.body());
        String tenantId = String.valueOf(dataOf(tenant.body()).get("id"));
        HttpResponse<String> application = post(
                "/internal-api/v1/tenants/" + tenantId + "/applications",
                Map.of("name", "Signature App"), "TENANT.WRITE");
        assertEquals(200, application.statusCode(), application.body());
        Map<String, Object> created = dataOf(application.body());
        String apiKey = String.valueOf(created.get("apiKey"));
        String apiSecret = String.valueOf(created.get("apiSecret"));

        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create("http://127.0.0.1:" + serverPort
                        + "/internal-api/v1/open-api-applications/verify"))
                .timeout(Duration.ofSeconds(10))
                .header("X-Api-Key", apiKey)
                .header("X-BareZen-Internal-Token", "test-internal-token")
                .GET()
                .build();
        HttpResponse<String> verified = httpClient.send(request,
                HttpResponse.BodyHandlers.ofString());
        assertEquals(200, verified.statusCode(), verified.body());
        assertEquals(apiSecret, dataOf(verified.body()).get("apiSecret"));
        assertEquals(tenantId, dataOf(verified.body()).get("tenantId"));
    }

    @Test
    void permittedInternalTenantScopeNeedsNoPermissionPoint() throws Exception {
        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create("http://127.0.0.1:" + serverPort + "/internal-api/v1/tenants/my"))
                .timeout(Duration.ofSeconds(10))
                .header("X-BareZen-User-Id", UUID.randomUUID().toString())
                .GET()
                .build();
        HttpResponse<String> response = httpClient.send(request,
                HttpResponse.BodyHandlers.ofString());

        assertEquals(200, response.statusCode(), response.body());
    }

    private HttpResponse<String> post(String path, Map<String, Object> body,
                                      String permissions) throws Exception {
        HttpRequest.Builder builder = HttpRequest.newBuilder()
                .uri(URI.create("http://127.0.0.1:" + serverPort + path))
                .timeout(Duration.ofSeconds(10))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(MAPPER.writeValueAsString(body)));
        if (permissions != null) {
            builder.header("X-BareZen-Permissions", permissions);
        }
        return httpClient.send(builder.build(), HttpResponse.BodyHandlers.ofString());
    }

    private HttpResponse<String> get(String path, String permissions) throws Exception {
        HttpRequest.Builder builder = HttpRequest.newBuilder()
                .uri(URI.create("http://127.0.0.1:" + serverPort + path))
                .timeout(Duration.ofSeconds(10))
                .GET();
        if (permissions != null) {
            builder.header("X-BareZen-Permissions", permissions);
        }
        return httpClient.send(builder.build(), HttpResponse.BodyHandlers.ofString());
    }

    private static Map<String, Object> dataOf(String body) {
        Map<String, Object> root = parse(body);
        @SuppressWarnings("unchecked")
        Map<String, Object> data = (Map<String, Object>) root.get("data");
        return data == null ? Map.of() : data;
    }

    private static Map<String, Object> errorOf(String body) {
        Map<String, Object> root = parse(body);
        @SuppressWarnings("unchecked")
        Map<String, Object> error = (Map<String, Object>) root.get("error");
        return error == null ? Map.of() : error;
    }

    private static Map<String, Object> parse(String body) {
        try {
            return MAPPER.readValue(body, new TypeReference<Map<String, Object>>() {
            });
        } catch (Exception exception) {
            throw new IllegalStateException(exception);
        }
    }
}
