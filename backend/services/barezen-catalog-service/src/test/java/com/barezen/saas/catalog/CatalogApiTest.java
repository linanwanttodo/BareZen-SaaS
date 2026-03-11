package com.barezen.saas.catalog;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

/**
 * Catalog 真实端口接口测试。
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
                "spring.datasource.url=jdbc:h2:mem:catalogapi;MODE=PostgreSQL;DB_CLOSE_DELAY=-1",
                "spring.datasource.driver-class-name=org.h2.Driver",
                "spring.datasource.username=sa",
                "spring.datasource.password=",
                "management.server.port=0",
                "barezen.security.trust-incoming-trace-parent=false"
        })
class CatalogApiTest {

    private static final ObjectMapper MAPPER = JsonMapper.builder().build();
    private static final String BASE = "/internal-api/v1/catalog";

    private final HttpClient httpClient = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(5))
            .build();

    @LocalServerPort
    private int serverPort;

    @Test
    void createsProductAndReturnsActiveView() throws Exception {
        String code = uniqueCode("p");

        HttpResponse<String> response = post(BASE + "/products",
                MAPPER.writeValueAsString(Map.of(
                        "code", code, "name", "Starter", "description", "入门版产品")));

        assertEquals(200, response.statusCode(), response.body());
        Map<String, Object> data = dataOf(response.body());
        assertNotNull(data.get("id"));
        assertEquals(code, data.get("code"));
        assertEquals("Starter", data.get("name"));
        assertEquals("入门版产品", data.get("description"));
        assertEquals("ACTIVE", data.get("status"));
        assertNotNull(data.get("createdAt"));
        assertNotNull(data.get("updatedAt"));
        assertFalse(response.body().contains("password"));
    }

    @Test
    void duplicateCodeReturnsConflict() throws Exception {
        String code = uniqueCode("p");
        assertEquals(200, post(BASE + "/products",
                productBody(code, "First Product")).statusCode());

        HttpResponse<String> second = post(BASE + "/products",
                productBody(code, "Second Product"));

        assertEquals(409, second.statusCode(), second.body());
        Map<String, Object> error = errorOf(second.body());
        assertEquals("COMMON_CONFLICT", error.get("code"));
        assertTrue(detailsOf(error).containsKey("code"));
    }

    @Test
    void invalidCodeReturnsInvalidArgument() throws Exception {
        HttpResponse<String> response = post(BASE + "/products",
                MAPPER.writeValueAsString(Map.of("code", "Invalid Code", "name", "Invalid")));

        assertEquals(400, response.statusCode(), response.body());
        Map<String, Object> error = errorOf(response.body());
        assertEquals("COMMON_INVALID_ARGUMENT", error.get("code"));
        assertTrue(detailsOf(error).containsKey("code"));
    }

    @Test
    void getsProductByIdAndCode() throws Exception {
        String code = uniqueCode("p");
        Map<String, Object> created = dataOf(post(BASE + "/products",
                productBody(code, "Lookup Product")).body());
        String productId = (String) created.get("id");

        HttpResponse<String> byId = get(BASE + "/products/" + productId);
        HttpResponse<String> byCode = get(BASE + "/products?code=" + code);
        HttpResponse<String> all = get(BASE + "/products");

        assertEquals(200, byId.statusCode(), byId.body());
        assertEquals(200, byCode.statusCode(), byCode.body());
        assertEquals(200, all.statusCode(), all.body());
        assertEquals(productId, dataOf(byId.body()).get("id"));
        assertEquals(productId, dataOf(byCode.body()).get("id"));
        assertEquals(code, dataOf(byCode.body()).get("code"));

        List<Map<String, Object>> products = dataListOf(all.body());
        assertTrue(products.stream().anyMatch(item -> productId.equals(item.get("id"))));
    }

    @Test
    void createsPlan() throws Exception {
        String productId = createProduct("Plan Product");
        String code = uniqueCode("pl");

        HttpResponse<String> response = post(BASE + "/products/" + productId + "/plans",
                planBody(code, "Monthly", "MONTH", 1));

        assertEquals(200, response.statusCode(), response.body());
        Map<String, Object> data = dataOf(response.body());
        assertNotNull(data.get("id"));
        assertEquals(productId, data.get("productId"));
        assertEquals(code, data.get("code"));
        assertEquals("MONTH", data.get("billingInterval"));
        assertEquals(1, data.get("intervalCount"));
        assertEquals("ACTIVE", data.get("status"));

        HttpResponse<String> list = get(BASE + "/products/" + productId + "/plans");
        assertEquals(200, list.statusCode(), list.body());
        List<Map<String, Object>> plans = dataListOf(list.body());
        assertEquals(1, plans.size());
        assertEquals(code, plans.get(0).get("code"));
    }

    @Test
    void invalidIntervalReturnsInvalidArgument() throws Exception {
        String productId = createProduct("Invalid Interval Product");

        HttpResponse<String> response = post(BASE + "/products/" + productId + "/plans",
                planBody(uniqueCode("pl"), "Weekly", "WEEK", 1));

        assertEquals(400, response.statusCode(), response.body());
        Map<String, Object> error = errorOf(response.body());
        assertEquals("COMMON_INVALID_ARGUMENT", error.get("code"));
        assertTrue(detailsOf(error).containsKey("billingInterval"));
    }

    @Test
    void invalidIntervalCountReturnsInvalidArgument() throws Exception {
        String productId = createProduct("Invalid Count Product");

        HttpResponse<String> response = post(BASE + "/products/" + productId + "/plans",
                planBody(uniqueCode("pl"), "Too Long", "YEAR", 13));

        assertEquals(400, response.statusCode(), response.body());
        assertEquals("COMMON_INVALID_ARGUMENT", errorOf(response.body()).get("code"));
        assertTrue(detailsOf(errorOf(response.body())).containsKey("intervalCount"));
    }

    @Test
    void createsPrice() throws Exception {
        String planId = createPlan("Price Product");

        HttpResponse<String> response = post(BASE + "/plans/" + planId + "/prices",
                priceBody("CNY", 9900, "RECURRING"));

        assertEquals(200, response.statusCode(), response.body());
        Map<String, Object> data = dataOf(response.body());
        assertNotNull(data.get("id"));
        assertEquals(planId, data.get("planId"));
        assertEquals("CNY", data.get("currency"));
        assertEquals(9900, data.get("unitAmount"));
        assertEquals("RECURRING", data.get("type"));
        assertEquals("ACTIVE", data.get("status"));

        HttpResponse<String> list = get(BASE + "/plans/" + planId + "/prices");
        assertEquals(200, list.statusCode(), list.body());
        List<Map<String, Object>> prices = dataListOf(list.body());
        assertEquals(1, prices.size());
        assertEquals(9900, prices.get(0).get("unitAmount"));
    }

    @Test
    void invalidAmountReturnsInvalidArgument() throws Exception {
        String planId = createPlan("Invalid Amount Product");

        HttpResponse<String> response = post(BASE + "/plans/" + planId + "/prices",
                priceBody("CNY", 0, "RECURRING"));

        assertEquals(400, response.statusCode(), response.body());
        Map<String, Object> error = errorOf(response.body());
        assertEquals("COMMON_INVALID_ARGUMENT", error.get("code"));
        assertTrue(detailsOf(error).containsKey("unitAmount"));
    }

    @Test
    void detailAggregatesProductPlansAndPrices() throws Exception {
        String productId = createProduct("Detail Product");
        String monthlyPlanId = createPlanForProduct(productId, "Monthly", "MONTH");
        createPlanForProduct(productId, "Yearly", "YEAR");
        assertEquals(200, post(BASE + "/plans/" + monthlyPlanId + "/prices",
                priceBody("CNY", 9900, "RECURRING")).statusCode());

        HttpResponse<String> response = get(BASE + "/products/" + productId + "/detail");

        assertEquals(200, response.statusCode(), response.body());
        Map<String, Object> data = dataOf(response.body());
        Map<String, Object> product = mapOf(data.get("product"));
        assertEquals(productId, product.get("id"));

        List<Map<String, Object>> plans = mapListOf(data.get("plans"));
        assertEquals(2, plans.size());

        Map<String, Object> monthly = plans.stream()
                .filter(item -> "MONTH".equals(mapOf(item.get("plan")).get("billingInterval")))
                .findFirst()
                .orElseThrow();
        List<Map<String, Object>> prices = mapListOf(monthly.get("prices"));
        assertEquals(1, prices.size());
        assertEquals("CNY", prices.get(0).get("currency"));
        assertEquals(9900, prices.get(0).get("unitAmount"));
        assertEquals("RECURRING", prices.get(0).get("type"));

        Map<String, Object> yearly = plans.stream()
                .filter(item -> "YEAR".equals(mapOf(item.get("plan")).get("billingInterval")))
                .findFirst()
                .orElseThrow();
        assertTrue(mapListOf(yearly.get("prices")).isEmpty());
    }

    @Test
    void unknownProductReturnsNotFound() throws Exception {
        String missingProductId = UUID.randomUUID().toString();

        HttpResponse<String> byId = get(BASE + "/products/" + missingProductId);
        HttpResponse<String> detail = get(BASE + "/products/" + missingProductId + "/detail");
        HttpResponse<String> createPlan = post(BASE + "/products/" + missingProductId + "/plans",
                planBody(uniqueCode("pl"), "Missing", "MONTH", 1));

        assertEquals(404, byId.statusCode(), byId.body());
        assertEquals(404, detail.statusCode(), detail.body());
        assertEquals(404, createPlan.statusCode(), createPlan.body());
        assertEquals("COMMON_NOT_FOUND", errorOf(byId.body()).get("code"));
        assertEquals("COMMON_NOT_FOUND", errorOf(detail.body()).get("code"));
        assertEquals("COMMON_NOT_FOUND", errorOf(createPlan.body()).get("code"));
    }

    private String createProduct(String name) throws Exception {
        HttpResponse<String> response = post(BASE + "/products",
                productBody(uniqueCode("p"), name));
        assertEquals(200, response.statusCode(), response.body());
        return (String) dataOf(response.body()).get("id");
    }

    private String createPlan(String productName) throws Exception {
        String productId = createProduct(productName);
        return createPlanForProduct(productId, "Monthly", "MONTH");
    }

    private String createPlanForProduct(String productId, String name, String interval)
            throws Exception {
        HttpResponse<String> response = post(BASE + "/products/" + productId + "/plans",
                planBody(uniqueCode("pl"), name, interval, 1));
        assertEquals(200, response.statusCode(), response.body());
        return (String) dataOf(response.body()).get("id");
    }

    private HttpResponse<String> post(String path, String body) throws Exception {
        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create("http://127.0.0.1:" + serverPort + path))
                .timeout(Duration.ofSeconds(10))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(body))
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

    private static String uniqueCode(String prefix) {
        return prefix + UUID.randomUUID().toString().replace("-", "").substring(0, 10);
    }

    private static String productBody(String code, String name) throws Exception {
        return MAPPER.writeValueAsString(Map.of("code", code, "name", name));
    }

    private static String planBody(String code, String name, String interval, int count)
            throws Exception {
        return MAPPER.writeValueAsString(Map.of(
                "code", code,
                "name", name,
                "billingInterval", interval,
                "intervalCount", count));
    }

    private static String priceBody(String currency, long amount, String type) throws Exception {
        return MAPPER.writeValueAsString(Map.of(
                "currency", currency,
                "unitAmount", amount,
                "type", type));
    }

    private static Map<String, Object> dataOf(String body) {
        Map<String, Object> root = parse(body);
        Map<String, Object> data = mapOf(root.get("data"));
        assertNotNull(data, "响应缺少 data: " + body);
        return data;
    }

    private static List<Map<String, Object>> dataListOf(String body) {
        Map<String, Object> root = parse(body);
        return mapListOf(root.get("data"));
    }

    private static Map<String, Object> errorOf(String body) {
        Map<String, Object> root = parse(body);
        Map<String, Object> error = mapOf(root.get("error"));
        assertNotNull(error, "响应缺少 error: " + body);
        return error;
    }

    private static Map<String, Object> detailsOf(Map<String, Object> error) {
        Map<String, Object> details = mapOf(error.get("details"));
        assertTrue(details != null, "错误缺少 details: " + error);
        return details;
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> mapOf(Object value) {
        return value instanceof Map<?, ?> ? (Map<String, Object>) value : null;
    }

    @SuppressWarnings("unchecked")
    private static List<Map<String, Object>> mapListOf(Object value) {
        assertTrue(value instanceof List<?>, "期望列表: " + value);
        return (List<Map<String, Object>>) value;
    }

    private static Map<String, Object> parse(String body) {
        return MAPPER.readValue(body, new TypeReference<Map<String, Object>>() {
        });
    }
}
