package com.barezen.saas.catalog;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.barezen.saas.catalog.plan.PlanEntity;
import com.barezen.saas.catalog.plan.PlanRepository;
import com.barezen.saas.catalog.plan.PlanStatus;
import com.barezen.saas.catalog.price.PriceEntity;
import com.barezen.saas.catalog.price.PriceRepository;
import com.barezen.saas.catalog.price.PriceStatus;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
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
    private static final String TENANT = "11111111-1111-4111-8111-111111111111";
    private static final String OTHER_TENANT = "22222222-2222-4222-8222-222222222222";

    private final HttpClient httpClient = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(5))
            .build();

    @LocalServerPort
    private int serverPort;

    @Autowired
    private PlanRepository planRepository;

    @Autowired
    private PriceRepository priceRepository;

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
    void paginatesProductsPlansAndPrices() throws Exception {
        String productId = createProduct("Paging Product");
        String monthlyPlanId = createPlanForProduct(productId, "Monthly", "MONTH");
        createPlanForProduct(productId, "Yearly", "YEAR");
        createPrice(monthlyPlanId, "CNY", 1000L);
        createPrice(monthlyPlanId, "USD", 200L);

        HttpResponse<String> products = get(BASE + "/products?page=0&size=1");
        assertEquals(200, products.statusCode(), products.body());
        assertEquals("1", products.headers().firstValue("X-Page-Size").orElse(null));
        assertEquals(1, dataListOf(products.body()).size());
        assertTrue(Long.parseLong(products.headers().firstValue("X-Total-Count")
                .orElse("0")) >= 2);

        HttpResponse<String> plans = get(BASE + "/products/" + productId
                + "/plans?page=0&size=1");
        assertEquals(200, plans.statusCode(), plans.body());
        assertEquals("2", plans.headers().firstValue("X-Total-Count").orElse(null));
        assertEquals("1", plans.headers().firstValue("X-Page-Size").orElse(null));
        assertEquals(1, dataListOf(plans.body()).size());

        HttpResponse<String> prices = get(BASE + "/plans/" + monthlyPlanId
                + "/prices?page=0&size=1");
        assertEquals(200, prices.statusCode(), prices.body());
        assertEquals("2", prices.headers().firstValue("X-Total-Count").orElse(null));
        assertEquals("1", prices.headers().firstValue("X-Page-Size").orElse(null));
        assertEquals(1, dataListOf(prices.body()).size());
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
    void archivesPriceAndAllowsNewVersion() throws Exception {
        String planId = createPlan("Version Product");
        String oldPriceId = createPrice(planId, "CNY", 9900L);

        HttpResponse<String> archived = post(
                BASE + "/plans/" + planId + "/prices/" + oldPriceId + "/archive", "");

        assertEquals(200, archived.statusCode(), archived.body());
        assertEquals("ARCHIVED", dataOf(archived.body()).get("status"));

        HttpResponse<String> recreated = post(BASE + "/plans/" + planId + "/prices",
                priceBody("CNY", 12800, "RECURRING"));
        assertEquals(200, recreated.statusCode(), recreated.body());

        HttpResponse<String> list = get(BASE + "/plans/" + planId + "/prices");
        List<Map<String, Object>> prices = dataListOf(list.body());
        assertEquals(2, prices.size(), list.body());
        assertEquals("ARCHIVED", prices.get(0).get("status"));
        assertEquals("ACTIVE", prices.get(1).get("status"));
    }

    @Test
    void duplicateActivePriceConflictsButArchivedDoesNot() throws Exception {
        String planId = createPlan("Conflict Product");
        createPrice(planId, "CNY", 9900L);

        HttpResponse<String> duplicate = post(BASE + "/plans/" + planId + "/prices",
                priceBody("CNY", 500, "RECURRING"));
        assertEquals(409, duplicate.statusCode(), duplicate.body());

        HttpResponse<String> active = get(BASE + "/plans/" + planId + "/active-price"
                + "?currency=CNY&type=RECURRING");
        assertEquals(200, active.statusCode(), active.body());
        assertEquals(9900, dataOf(active.body()).get("unitAmount"));
    }

    @Test
    void archiveTwiceReturnsConflict() throws Exception {
        String planId = createPlan("Archive Product");
        String priceId = createPrice(planId, "CNY", 9900L);
        assertEquals(200, post(BASE + "/plans/" + planId + "/prices/" + priceId
                + "/archive", "").statusCode());

        HttpResponse<String> again = post(BASE + "/plans/" + planId + "/prices/"
                + priceId + "/archive", "");

        assertEquals(409, again.statusCode(), again.body());
        assertEquals("COMMON_CONFLICT", errorOf(again.body()).get("code"));
    }

    @Test
    void archiveUnknownPriceReturnsNotFound() throws Exception {
        String planId = createPlan("Unknown Price Product");

        HttpResponse<String> missingPrice = post(BASE + "/plans/" + planId
                + "/prices/" + UUID.randomUUID() + "/archive", "");
        assertEquals(404, missingPrice.statusCode(), missingPrice.body());

        HttpResponse<String> missingPlan = post(BASE + "/plans/" + UUID.randomUUID()
                + "/prices/" + UUID.randomUUID() + "/archive", "");
        assertEquals(404, missingPlan.statusCode(), missingPlan.body());

        HttpResponse<String> noActivePrice = get(BASE + "/plans/" + planId
                + "/active-price?currency=CNY&type=RECURRING");
        assertEquals(404, noActivePrice.statusCode(), noActivePrice.body());
        assertEquals("COMMON_NOT_FOUND", errorOf(noActivePrice.body()).get("code"));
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
    void checkoutDetailReturnsDisplayData() throws Exception {
        String productId = createProduct("Checkout Product");
        String planId = createPlanForProduct(productId, "Monthly", "MONTH");
        String priceId = createPrice(planId, "CNY", 9900);

        HttpResponse<String> response = get(BASE + "/checkout-detail?planId=" + planId
                + "&priceId=" + priceId);

        assertEquals(200, response.statusCode(), response.body());
        Map<String, Object> data = dataOf(response.body());
        assertEquals(productId, data.get("productId"));
        assertEquals("Checkout Product", data.get("productName"));
        assertEquals(planId, data.get("planId"));
        assertEquals("Monthly", data.get("planName"));
        assertEquals("MONTH", data.get("billingInterval"));
        assertEquals(1, data.get("intervalCount"));
        assertEquals(priceId, data.get("priceId"));
        assertEquals(9900, data.get("unitAmount"));
        assertEquals("CNY", data.get("currency"));
        assertEquals(true, data.get("active"));
    }

    @Test
    void checkoutDetailRejectsPriceFromAnotherPlan() throws Exception {
        String firstPlanId = createPlan("First Checkout Product");
        String secondPlanId = createPlan("Second Checkout Product");
        String foreignPriceId = createPrice(secondPlanId, "CNY", 5000);

        HttpResponse<String> wrongPrice = get(BASE + "/checkout-detail?planId=" + firstPlanId
                + "&priceId=" + foreignPriceId);
        HttpResponse<String> unknownPlan = get(BASE + "/checkout-detail?planId="
                + UUID.randomUUID() + "&priceId=" + foreignPriceId);
        HttpResponse<String> unknownPrice = get(BASE + "/checkout-detail?planId=" + firstPlanId
                + "&priceId=" + UUID.randomUUID());

        assertEquals(404, wrongPrice.statusCode(), wrongPrice.body());
        assertEquals(404, unknownPlan.statusCode(), unknownPlan.body());
        assertEquals(404, unknownPrice.statusCode(), unknownPrice.body());
        assertEquals("COMMON_NOT_FOUND", errorOf(wrongPrice.body()).get("code"));
        assertTrue(detailsOf(errorOf(wrongPrice.body())).containsKey("priceId"));
    }

    @Test
    void checkoutDetailRejectsInvalidIdentifier() throws Exception {
        HttpResponse<String> invalid = get(BASE + "/checkout-detail?planId=not-a-uuid&priceId="
                + UUID.randomUUID());
        HttpResponse<String> missing = get(BASE + "/checkout-detail?planId=" + UUID.randomUUID());

        assertEquals(400, invalid.statusCode(), invalid.body());
        assertEquals("COMMON_INVALID_ARGUMENT", errorOf(invalid.body()).get("code"));
        assertTrue(detailsOf(errorOf(invalid.body())).containsKey("id"));
        assertEquals(400, missing.statusCode(), missing.body());
    }

    @Test
    void checkoutDetailMarksArchivedPlanInactive() throws Exception {
        String productId = createProduct("Archived Plan Product");
        String planId = createPlanForProduct(productId, "Monthly", "MONTH");
        String priceId = createPrice(planId, "CNY", 4200);

        PlanEntity plan = planRepository.findById(UUID.fromString(planId)).orElseThrow();
        plan.setStatus(PlanStatus.ARCHIVED);
        planRepository.saveAndFlush(plan);

        HttpResponse<String> response = get(BASE + "/checkout-detail?planId=" + planId
                + "&priceId=" + priceId);

        assertEquals(200, response.statusCode(), response.body());
        assertEquals(false, dataOf(response.body()).get("active"));
    }

    @Test
    void checkoutDetailMarksArchivedPriceInactive() throws Exception {
        String planId = createPlan("Archived Price Product");
        String priceId = createPrice(planId, "CNY", 4300);

        PriceEntity price = priceRepository.findById(UUID.fromString(priceId)).orElseThrow();
        price.setStatus(PriceStatus.ARCHIVED);
        priceRepository.saveAndFlush(price);

        HttpResponse<String> response = get(BASE + "/checkout-detail?planId=" + planId
                + "&priceId=" + priceId);

        assertEquals(200, response.statusCode(), response.body());
        assertEquals(false, dataOf(response.body()).get("active"));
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

    @Test
    void catalogIsIsolatedBetweenTenants() throws Exception {
        String code = uniqueCode("p");
        HttpResponse<String> created = post(BASE + "/products",
                productBody(code, "Isolated Product"));
        assertEquals(200, created.statusCode(), created.body());
        String productId = (String) dataOf(created.body()).get("id");

        HttpResponse<String> otherTenantProduct = get(BASE + "/products/" + productId
                + "?tenantId=" + OTHER_TENANT);
        HttpResponse<String> otherTenantList = get(BASE + "/products?tenantId=" + OTHER_TENANT);
        HttpResponse<String> otherTenantCreate = post(BASE + "/products"
                + "?tenantId=" + OTHER_TENANT, productBody(code, "Other Tenant Product"));

        assertEquals(404, otherTenantProduct.statusCode(), otherTenantProduct.body());
        assertEquals(200, otherTenantList.statusCode(), otherTenantList.body());
        assertEquals(0, dataListOf(otherTenantList.body()).size(),
                "其他租户不应看到本租户的产品");
        assertEquals(200, otherTenantCreate.statusCode(),
                "不同租户可以使用同一产品编码");    }

    @Test
    void priceOfAnotherTenantIsNotFound() throws Exception {
        String planId = createPlan("Cross Tenant Price Product");
        String priceId = createPrice(planId, "CNY", 6600);

        HttpResponse<String> response = get(BASE + "/checkout-detail?planId=" + planId
                + "&priceId=" + priceId + "&tenantId=" + OTHER_TENANT);

        assertEquals(404, response.statusCode(), response.body());
        assertEquals("COMMON_NOT_FOUND", errorOf(response.body()).get("code"));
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

    private String createPrice(String planId, String currency, long amount) throws Exception {
        HttpResponse<String> response = post(BASE + "/plans/" + planId + "/prices",
                priceBody(currency, amount, "RECURRING"));
        assertEquals(200, response.statusCode(), response.body());
        return (String) dataOf(response.body()).get("id");
    }

    private HttpResponse<String> post(String path, String body) throws Exception {
        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create("http://127.0.0.1:" + serverPort + withTenant(path)))
                .timeout(Duration.ofSeconds(10))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(body))
                .build();
        return httpClient.send(request, HttpResponse.BodyHandlers.ofString());
    }

    private HttpResponse<String> get(String path) throws Exception {
        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create("http://127.0.0.1:" + serverPort + withTenant(path)))
                .timeout(Duration.ofSeconds(10))
                .GET()
                .build();
        return httpClient.send(request, HttpResponse.BodyHandlers.ofString());
    }

    /**
     * 目录接口都按租户隔离，请求统一带上当前租户。
     */
    private static String withTenant(String path) {
        if (path.contains("tenantId=")) {
            return path;
        }
        return path.contains("?") ? path + "&tenantId=" + TENANT : path + "?tenantId=" + TENANT;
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

    @Test
    void rejectsOneTimePriceForRecurringPlan() throws Exception {
        String productId = createProduct("一次性价格产品");
        String planId = createPlanForProduct(productId, "月付", "MONTH");

        HttpResponse<String> response = post(BASE + "/plans/" + planId + "/prices",
                priceBody("CNY", 9900, "ONE_TIME"));

        assertEquals(400, response.statusCode(), response.body());
        assertEquals("COMMON_INVALID_ARGUMENT", errorOf(response.body()).get("code"));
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
