package com.barezen.saas.entitlement;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.barezen.saas.common.web.security.TenantMembershipResolver;
import com.barezen.saas.entitlement.feature.FeatureRepository;
import com.barezen.saas.entitlement.grant.CustomerEntitlementRepository;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

/**
 * 权益接口租户归属校验：非成员不能读写其他租户的功能项与权益，
 * 成员与平台管理员按归属放行。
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
                "spring.datasource.url=jdbc:h2:mem:entitlementtenant;MODE=PostgreSQL;DB_CLOSE_DELAY=-1",
                "spring.datasource.driver-class-name=org.h2.Driver",
                "spring.datasource.username=sa",
                "spring.datasource.password=",
                "management.server.port=0",
                "barezen.security.trust-incoming-trace-parent=false",
                "barezen.entitlement.events-enabled=false",
                "spring.rabbitmq.listener.simple.auto-startup=false",
                "barezen.tenant-scope.enforcement-enabled=true"
        })
class EntitlementTenantIsolationTest {

    private static final ObjectMapper MAPPER = JsonMapper.builder().build();
    private static final String BASE = "/internal-api/v1/entitlements";
    private static final Map<String, Set<String>> MEMBERSHIPS = new ConcurrentHashMap<>();

    private final HttpClient httpClient = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(5))
            .build();

    @LocalServerPort
    private int serverPort;

    @Autowired
    private FeatureRepository featureRepository;

    @Autowired
    private CustomerEntitlementRepository entitlementRepository;

    @TestConfiguration
    static class MembershipStub {
        @Bean
        @Primary
        TenantMembershipResolver tenantMembershipResolver() {
            return (tenantId, userId) -> MEMBERSHIPS
                    .getOrDefault(tenantId.toString(), Set.of())
                    .contains(userId.toString());
        }
    }

    @BeforeEach
    void resetMemberships() {
        MEMBERSHIPS.clear();
    }

    @Test
    void nonMemberCannotReadOrWriteOtherTenantEntitlements() throws Exception {
        UUID tenantId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        UUID customerId = UUID.randomUUID();
        String code = uniqueCode("feature");

        HttpResponse<String> createFeature = postJson(BASE + "/features?tenantId=" + tenantId,
                featureBody(code), userId.toString());
        assertEquals(404, createFeature.statusCode(), createFeature.body());
        assertEquals(0, featureRepository.findAll().stream()
                .filter(feature -> tenantId.equals(feature.getTenantId())).count());

        assertEquals(200, createFeature(tenantId, code).statusCode());
        assertEquals(404, get(BASE + "/features?tenantId=" + tenantId, userId.toString())
                .statusCode());
        assertEquals(404, get(BASE + "/features/" + code + "?tenantId=" + tenantId,
                userId.toString()).statusCode());

        UUID planId = UUID.randomUUID();
        HttpResponse<String> bind = postJson(BASE + "/plans/" + planId
                        + "/features?tenantId=" + tenantId,
                MAPPER.writeValueAsString(Map.of("featureCode", code, "limitValue", 100L)),
                userId.toString());
        assertEquals(404, bind.statusCode(), bind.body());

        Instant start = Instant.now().minus(Duration.ofDays(1));
        Instant end = Instant.now().plus(Duration.ofDays(30));
        HttpResponse<String> grant = postJson(BASE + "/entitlements/grant?tenantId=" + tenantId,
                grantBody(tenantId, customerId, code, start, end), userId.toString());
        assertEquals(404, grant.statusCode(), grant.body());
        assertEquals(0, entitlementRepository.findAll().stream()
                .filter(item -> tenantId.equals(item.getTenantId())).count());

        HttpResponse<String> check = postJson(BASE + "/entitlements/check?tenantId=" + tenantId,
                MAPPER.writeValueAsString(Map.of(
                        "customerId", customerId.toString(), "featureCode", code)),
                userId.toString());
        assertEquals(404, check.statusCode(), check.body());

        HttpResponse<String> consume = postJson(BASE + "/entitlements/consume?tenantId="
                        + tenantId,
                MAPPER.writeValueAsString(Map.of(
                        "customerId", customerId.toString(), "featureCode", code,
                        "amount", 1L)),
                userId.toString());
        assertEquals(404, consume.statusCode(), consume.body());
    }

    @Test
    void memberCanManageOwnTenantEntitlements() throws Exception {
        UUID tenantId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        UUID customerId = UUID.randomUUID();
        MEMBERSHIPS.put(tenantId.toString(), Set.of(userId.toString()));
        String code = uniqueCode("feature");

        HttpResponse<String> feature = postJson(BASE + "/features?tenantId=" + tenantId,
                featureBody(code), userId.toString());
        assertEquals(200, feature.statusCode(), feature.body());

        Instant start = Instant.now().minus(Duration.ofDays(1));
        Instant end = Instant.now().plus(Duration.ofDays(30));
        HttpResponse<String> grant = postJson(BASE + "/entitlements/grant?tenantId=" + tenantId,
                grantBody(tenantId, customerId, code, start, end), userId.toString());
        assertEquals(200, grant.statusCode(), grant.body());

        HttpResponse<String> check = postJson(BASE + "/entitlements/check?tenantId=" + tenantId,
                MAPPER.writeValueAsString(Map.of(
                        "customerId", customerId.toString(), "featureCode", code)),
                userId.toString());
        assertEquals(200, check.statusCode(), check.body());
        assertTrue(dataOf(check.body()).containsKey("allowed"));

        assertEquals(200, get(BASE + "/entitlements?tenantId=" + tenantId
                + "&customerId=" + customerId, userId.toString()).statusCode());
    }

    @Test
    void platformAdminCanAccessOtherTenantFeatures() throws Exception {
        UUID tenantId = UUID.randomUUID();
        String code = uniqueCode("admin");
        assertEquals(200, createFeature(tenantId, code).statusCode());

        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create("http://127.0.0.1:" + serverPort + BASE
                        + "/features?tenantId=" + tenantId))
                .timeout(Duration.ofSeconds(10))
                .header("X-BareZen-User-Id", UUID.randomUUID().toString())
                .header("X-BareZen-Roles", "PLATFORM_ADMIN")
                .GET()
                .build();
        HttpResponse<String> response = httpClient.send(request,
                HttpResponse.BodyHandlers.ofString());

        assertEquals(200, response.statusCode(), response.body());
    }

    private HttpResponse<String> createFeature(UUID tenantId, String code) throws Exception {
        return postJson(BASE + "/features?tenantId=" + tenantId, featureBody(code), null);
    }

    private static String featureBody(String code) throws Exception {
        return MAPPER.writeValueAsString(Map.of(
                "code", code,
                "name", "接口调用",
                "type", "QUOTA"));
    }

    private static String grantBody(UUID tenantId, UUID customerId, String code,
                                    Instant start, Instant end) throws Exception {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("tenantId", tenantId.toString());
        body.put("customerId", customerId.toString());
        body.put("featureCode", code);
        body.put("limitValue", 100L);
        body.put("periodStart", start.toString());
        body.put("periodEnd", end.toString());
        return MAPPER.writeValueAsString(body);
    }

    private HttpResponse<String> get(String path, String userId) throws Exception {
        HttpRequest.Builder builder = HttpRequest.newBuilder()
                .uri(URI.create("http://127.0.0.1:" + serverPort + path))
                .timeout(Duration.ofSeconds(10))
                .GET();
        if (userId != null) {
            builder.header("X-BareZen-User-Id", userId);
        }
        return httpClient.send(builder.build(), HttpResponse.BodyHandlers.ofString());
    }

    private HttpResponse<String> postJson(String path, String body, String userId)
            throws Exception {
        HttpRequest.Builder builder = HttpRequest.newBuilder()
                .uri(URI.create("http://127.0.0.1:" + serverPort + path))
                .timeout(Duration.ofSeconds(10))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(body == null ? "" : body));
        if (userId != null) {
            builder.header("X-BareZen-User-Id", userId);
        }
        return httpClient.send(builder.build(), HttpResponse.BodyHandlers.ofString());
    }

    private static Map<String, Object> dataOf(String body) {
        Map<String, Object> root = MAPPER.readValue(body,
                new TypeReference<LinkedHashMap<String, Object>>() {
                });
        @SuppressWarnings("unchecked")
        Map<String, Object> data = (Map<String, Object>) root.get("data");
        return data == null ? Map.of() : data;
    }

    private static String uniqueCode(String prefix) {
        String suffix = UUID.randomUUID().toString().replace("-", "").substring(0, 12);
        return prefix + "_" + suffix;
    }
}
