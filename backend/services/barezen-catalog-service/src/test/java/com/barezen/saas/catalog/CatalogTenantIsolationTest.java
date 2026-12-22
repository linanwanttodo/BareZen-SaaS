package com.barezen.saas.catalog;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.barezen.saas.catalog.price.PriceRepository;
import com.barezen.saas.catalog.product.ProductRepository;
import com.barezen.saas.common.web.security.TenantMembershipResolver;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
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
 * 目录接口租户归属校验：非成员不能读写其他租户的产品、套餐与价格，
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
                "spring.datasource.url=jdbc:h2:mem:catalogtenant;MODE=PostgreSQL;DB_CLOSE_DELAY=-1",
                "spring.datasource.driver-class-name=org.h2.Driver",
                "spring.datasource.username=sa",
                "spring.datasource.password=",
                "management.server.port=0",
                "barezen.security.trust-incoming-trace-parent=false",
                "barezen.tenant-scope.enforcement-enabled=true"
        })
class CatalogTenantIsolationTest {

    private static final ObjectMapper MAPPER = JsonMapper.builder().build();
    private static final String BASE = "/internal-api/v1/catalog";
    private static final Map<String, Set<String>> MEMBERSHIPS = new ConcurrentHashMap<>();

    private final HttpClient httpClient = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(5))
            .build();

    @LocalServerPort
    private int serverPort;

    @Autowired
    private ProductRepository productRepository;

    @Autowired
    private PriceRepository priceRepository;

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
    void nonMemberCannotReadOrWriteOtherTenantCatalog() throws Exception {
        UUID tenantId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        String code = uniqueCode("p");

        HttpResponse<String> create = postJson(BASE + "/products?tenantId=" + tenantId,
                productBody(code), userId.toString());
        assertEquals(404, create.statusCode(), create.body());
        assertEquals(0, productRepository.findAll().stream()
                .filter(product -> tenantId.equals(product.getTenantId())).count());

        String productId = createProduct(tenantId, code);
        String planId = createPlan(tenantId, productId);
        String priceId = createPrice(tenantId, planId);

        String query = "?tenantId=" + tenantId;
        assertEquals(404, get(BASE + "/products" + query, userId.toString()).statusCode());
        assertEquals(404, get(BASE + "/products?code=" + code + "&tenantId=" + tenantId,
                userId.toString()).statusCode());
        assertEquals(404, get(BASE + "/products/" + productId + query,
                userId.toString()).statusCode());
        assertEquals(404, get(BASE + "/products/" + productId + "/detail" + query,
                userId.toString()).statusCode());
        assertEquals(404, get(BASE + "/products/" + productId + "/plans" + query,
                userId.toString()).statusCode());
        assertEquals(404, get(BASE + "/plans/" + planId + "/prices" + query,
                userId.toString()).statusCode());
        assertEquals(404, get(BASE + "/plans/" + planId + "/active-price" + query
                        + "&currency=CNY&type=RECURRING", userId.toString()).statusCode());
        assertEquals(404, get(BASE + "/checkout-detail" + query + "&planId=" + planId
                        + "&priceId=" + priceId, userId.toString()).statusCode());

        assertEquals(404, postJson(BASE + "/products/" + productId + "/plans" + query,
                planBody(uniqueCode("pl")), userId.toString()).statusCode());
        assertEquals(404, postJson(BASE + "/plans/" + planId + "/prices" + query,
                priceBody(), userId.toString()).statusCode());
        assertEquals(404, postJson(BASE + "/plans/" + planId + "/prices/" + priceId
                        + "/archive" + query, "", userId.toString()).statusCode());
        assertEquals("ACTIVE", priceRepository.findById(UUID.fromString(priceId))
                .orElseThrow().getStatus().name());
    }

    @Test
    void memberCanManageOwnTenantCatalog() throws Exception {
        UUID tenantId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        MEMBERSHIPS.put(tenantId.toString(), Set.of(userId.toString()));
        String code = uniqueCode("p");

        HttpResponse<String> create = postJson(BASE + "/products?tenantId=" + tenantId,
                productBody(code), userId.toString());
        assertEquals(200, create.statusCode(), create.body());
        String productId = String.valueOf(dataOf(create.body()).get("id"));
        assertEquals(200, get(BASE + "/products?tenantId=" + tenantId,
                userId.toString()).statusCode());
        assertEquals(200, get(BASE + "/products/" + productId + "?tenantId=" + tenantId,
                userId.toString()).statusCode());

        String planId = createPlan(tenantId, productId);
        String priceId = createPrice(tenantId, planId);
        HttpResponse<String> archive = postJson(BASE + "/plans/" + planId + "/prices/"
                        + priceId + "/archive?tenantId=" + tenantId,
                "", userId.toString());
        assertEquals(200, archive.statusCode(), archive.body());
    }

    @Test
    void platformAdminCanAccessOtherTenantCatalog() throws Exception {
        UUID tenantId = UUID.randomUUID();
        createProduct(tenantId, uniqueCode("p"));

        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create("http://127.0.0.1:" + serverPort + BASE
                        + "/products?tenantId=" + tenantId))
                .timeout(Duration.ofSeconds(10))
                .header("X-BareZen-User-Id", UUID.randomUUID().toString())
                .header("X-BareZen-Roles", "PLATFORM_ADMIN")
                .GET()
                .build();
        HttpResponse<String> response = httpClient.send(request,
                HttpResponse.BodyHandlers.ofString());

        assertEquals(200, response.statusCode(), response.body());
        assertTrue(!dataListOf(response.body()).isEmpty());
    }

    private String createProduct(UUID tenantId, String code) throws Exception {
        HttpResponse<String> response = postJson(BASE + "/products?tenantId=" + tenantId,
                productBody(code), null);
        assertEquals(200, response.statusCode(), response.body());
        return String.valueOf(dataOf(response.body()).get("id"));
    }

    private String createPlan(UUID tenantId, String productId) throws Exception {
        HttpResponse<String> response = postJson(BASE + "/products/" + productId
                        + "/plans?tenantId=" + tenantId,
                planBody(uniqueCode("pl")), null);
        assertEquals(200, response.statusCode(), response.body());
        return String.valueOf(dataOf(response.body()).get("id"));
    }

    private String createPrice(UUID tenantId, String planId) throws Exception {
        HttpResponse<String> response = postJson(BASE + "/plans/" + planId
                        + "/prices?tenantId=" + tenantId,
                priceBody(), null);
        assertEquals(200, response.statusCode(), response.body());
        return String.valueOf(dataOf(response.body()).get("id"));
    }

    private static String productBody(String code) throws Exception {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("code", code);
        body.put("name", "测试产品");
        return MAPPER.writeValueAsString(body);
    }

    private static String planBody(String code) throws Exception {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("code", code);
        body.put("name", "月付套餐");
        body.put("billingInterval", "MONTH");
        body.put("intervalCount", 1);
        return MAPPER.writeValueAsString(body);
    }

    private static String priceBody() throws Exception {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("currency", "CNY");
        body.put("unitAmount", 9900L);
        body.put("type", "RECURRING");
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

    private static List<Map<String, Object>> dataListOf(String body) {
        Map<String, Object> root = MAPPER.readValue(body,
                new TypeReference<LinkedHashMap<String, Object>>() {
                });
        Object data = root.get("data");
        if (!(data instanceof List<?>)) {
            return List.of();
        }
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> list = (List<Map<String, Object>>) data;
        return list;
    }

    private static String uniqueCode(String prefix) {
        return prefix + UUID.randomUUID().toString().replace("-", "").substring(0, 10);
    }
}
