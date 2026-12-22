package com.barezen.saas.billing;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

/**
 * Billing 真实端口接口测试。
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
                "spring.datasource.url=jdbc:h2:mem:billingapi;MODE=PostgreSQL;DB_CLOSE_DELAY=-1",
                "spring.datasource.driver-class-name=org.h2.Driver",
                "spring.datasource.username=sa",
                "spring.datasource.password=",
                "management.server.port=0",
                "barezen.security.trust-incoming-trace-parent=false",
                "barezen.billing.events-enabled=false",
                "spring.rabbitmq.listener.simple.auto-startup=false"
        })
class BillingApiTest {

    private static final ObjectMapper MAPPER = JsonMapper.builder().build();
    private static final String BASE = "/internal-api/v1/billing";
    private static final String PERIOD_START = "2026-03-01T00:00:00Z";
    private static final String PERIOD_END = "2026-04-01T00:00:00Z";
    private static final String DUE_AT = "2026-03-15T00:00:00Z";

    private final HttpClient httpClient = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(5))
            .build();

    @LocalServerPort
    private int serverPort;

    @Test
    void createsDraftInvoiceWithZeroAmounts() throws Exception {
        UUID tenantId = UUID.randomUUID();
        UUID customerId = UUID.randomUUID();
        UUID subscriptionId = UUID.randomUUID();

        HttpResponse<String> response = post(BASE + "/invoices",
                invoiceBody(tenantId, customerId, subscriptionId, "usd",
                        PERIOD_START, PERIOD_END, DUE_AT));

        assertEquals(200, response.statusCode(), response.body());
        Map<String, Object> data = dataOf(response.body());
        assertNotNull(data.get("id"));
        assertEquals(tenantId.toString(), data.get("tenantId"));
        assertEquals(customerId.toString(), data.get("customerId"));
        assertEquals(subscriptionId.toString(), data.get("subscriptionId"));
        assertTrue(((String) data.get("number")).startsWith("DRAFT-"));
        assertEquals("DRAFT", data.get("status"));
        assertEquals("USD", data.get("currency"));
        assertEquals(0, data.get("subtotal"));
        assertEquals(0, data.get("total"));
        assertEquals(0, data.get("amountPaid"));
        assertEquals(PERIOD_START, data.get("periodStart"));
        assertEquals(PERIOD_END, data.get("periodEnd"));
        assertEquals(DUE_AT, data.get("dueAt"));
        assertNotNull(data.get("createdAt"));
        assertNotNull(data.get("updatedAt"));
        assertTrue(dataListOf(mapValue(data, "lines")).isEmpty());
    }

    @Test
    void invalidPeriodOrCurrencyReturnsInvalidArgument() throws Exception {
        UUID tenantId = UUID.randomUUID();
        UUID customerId = UUID.randomUUID();

        HttpResponse<String> samePeriod = post(BASE + "/invoices",
                invoiceBody(tenantId, customerId, null, "USD",
                        PERIOD_START, PERIOD_START, DUE_AT));
        HttpResponse<String> dueBeforeStart = post(BASE + "/invoices",
                invoiceBody(tenantId, customerId, null, "USD",
                        PERIOD_START, PERIOD_END, "2026-02-01T00:00:00Z"));
        HttpResponse<String> badCurrency = post(BASE + "/invoices",
                invoiceBody(tenantId, customerId, null, "US",
                        PERIOD_START, PERIOD_END, DUE_AT));

        assertEquals(400, samePeriod.statusCode(), samePeriod.body());
        assertEquals("COMMON_INVALID_ARGUMENT", errorOf(samePeriod.body()).get("code"));
        assertTrue(detailsOf(errorOf(samePeriod.body())).containsKey("periodEnd"));

        assertEquals(400, dueBeforeStart.statusCode(), dueBeforeStart.body());
        assertEquals("COMMON_INVALID_ARGUMENT", errorOf(dueBeforeStart.body()).get("code"));
        assertTrue(detailsOf(errorOf(dueBeforeStart.body())).containsKey("dueAt"));

        assertEquals(400, badCurrency.statusCode(), badCurrency.body());
        assertEquals("COMMON_INVALID_ARGUMENT", errorOf(badCurrency.body()).get("code"));
        assertTrue(detailsOf(errorOf(badCurrency.body())).containsKey("currency"));
    }

    @Test
    void paginatesInvoicesByCustomer() throws Exception {
        UUID tenantId = UUID.randomUUID();
        UUID customerId = UUID.randomUUID();
        createInvoice(tenantId, customerId);
        createInvoice(tenantId, customerId);

        HttpResponse<String> response = get(BASE + "/invoices?customerId=" + customerId
                + "&page=0&size=1");

        assertEquals(200, response.statusCode(), response.body());
        assertEquals("2", response.headers().firstValue("X-Total-Count").orElse(null));
        assertEquals("1", response.headers().firstValue("X-Page-Size").orElse(null));
        assertEquals(1, dataListOf(response.body()).size());
    }

    @Test
    void addsLineWithComputedAmount() throws Exception {
        String invoiceId = createInvoice(UUID.randomUUID(), UUID.randomUUID());

        HttpResponse<String> response = post(BASE + "/invoices/" + invoiceId + "/lines",
                lineBody("基础订阅", 3, 500L));

        assertEquals(200, response.statusCode(), response.body());
        Map<String, Object> data = dataOf(response.body());
        assertEquals(invoiceId, data.get("id"));
        assertEquals(1500, data.get("subtotal"));
        assertEquals(1500, data.get("total"));
        List<Map<String, Object>> lines = dataListOf(mapValue(data, "lines"));
        assertEquals(1, lines.size());
        assertEquals(1500, lines.get(0).get("amount"));

        HttpResponse<String> invoice = get(BASE + "/invoices/" + invoiceId);
        assertEquals(1500, dataOf(invoice.body()).get("total"));
    }

    @Test
    void addLineToNonDraftInvoiceReturnsConflict() throws Exception {
        String invoiceId = createInvoice(UUID.randomUUID(), UUID.randomUUID());
        assertEquals(200, post(BASE + "/invoices/" + invoiceId + "/lines",
                lineBody("项目", 1, 1000L)).statusCode());
        assertEquals(200, post(BASE + "/invoices/" + invoiceId + "/finalize", "")
                .statusCode());

        HttpResponse<String> response = post(BASE + "/invoices/" + invoiceId + "/lines",
                lineBody("追加项目", 1, 100L));

        assertEquals(409, response.statusCode(), response.body());
        Map<String, Object> error = errorOf(response.body());
        assertEquals("COMMON_CONFLICT", error.get("code"));
        assertTrue(detailsOf(error).containsKey("status"));
    }

    @Test
    void deletesDraftLine() throws Exception {
        String invoiceId = createInvoice(UUID.randomUUID(), UUID.randomUUID());
        HttpResponse<String> added = post(BASE + "/invoices/" + invoiceId + "/lines",
                lineBody("待删除项目", 1, 800L));
        List<Map<String, Object>> lines =
                dataListOf(mapValue(dataOf(added.body()), "lines"));
        String lineId = (String) lines.get(0).get("id");

        HttpResponse<String> deleted = delete(BASE + "/invoices/" + invoiceId
                + "/lines/" + lineId);

        assertEquals(200, deleted.statusCode(), deleted.body());
        HttpResponse<String> invoice = get(BASE + "/invoices/" + invoiceId);
        Map<String, Object> invoiceData = dataOf(invoice.body());
        assertTrue(dataListOf(mapValue(invoiceData, "lines")).isEmpty());
        assertEquals(0L, ((Number) invoiceData.get("subtotal")).longValue());
        assertEquals(0L, ((Number) invoiceData.get("total")).longValue());

        HttpResponse<String> again = delete(BASE + "/invoices/" + invoiceId
                + "/lines/" + lineId);
        assertEquals(404, again.statusCode(), again.body());
    }

    @Test
    void finalizeGeneratesNumberAndTotals() throws Exception {
        String invoiceId = createInvoice(UUID.randomUUID(), UUID.randomUUID());
        assertEquals(200, post(BASE + "/invoices/" + invoiceId + "/lines",
                lineBody("席位", 2, 500L)).statusCode());
        assertEquals(200, post(BASE + "/invoices/" + invoiceId + "/lines",
                lineBody("附加服务", 1, 250L)).statusCode());

        HttpResponse<String> response = post(BASE + "/invoices/" + invoiceId + "/finalize", "");

        assertEquals(200, response.statusCode(), response.body());
        Map<String, Object> data = dataOf(response.body());
        assertEquals("OPEN", data.get("status"));
        assertEquals(1250, data.get("subtotal"));
        assertEquals(1250, data.get("total"));
        assertEquals(0, data.get("amountPaid"));
        String number = (String) data.get("number");
        assertTrue(number.matches("^INV-202603-\\d{6}$"), "编号格式不正确: " + number);
        assertEquals(2, dataListOf(mapValue(data, "lines")).size());

        HttpResponse<String> fetched = get(BASE + "/invoices/" + invoiceId);
        assertEquals(number, dataOf(fetched.body()).get("number"));
        assertEquals("OPEN", dataOf(fetched.body()).get("status"));
    }

    @Test
    void concurrentFinalizeAllocatesUniqueNumbersForNewPeriod() throws Exception {
        String periodStart = "2037-07-01T00:00:00Z";
        String periodEnd = "2037-08-01T00:00:00Z";
        String dueAt = "2037-07-15T00:00:00Z";
        int count = 4;
        List<String> invoiceIds = new ArrayList<>();
        for (int index = 0; index < count; index++) {
            HttpResponse<String> created = post(BASE + "/invoices",
                    invoiceBody(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), "USD",
                            periodStart, periodEnd, dueAt));
            assertEquals(200, created.statusCode(), created.body());
            String invoiceId = (String) dataOf(created.body()).get("id");
            assertEquals(200, post(BASE + "/invoices/" + invoiceId + "/lines",
                    lineBody("并发定稿", 1, 100L)).statusCode());
            invoiceIds.add(invoiceId);
        }
        ExecutorService executor = Executors.newFixedThreadPool(count);
        CountDownLatch start = new CountDownLatch(1);
        try {
            List<Future<HttpResponse<String>>> futures = new ArrayList<>();
            for (String invoiceId : invoiceIds) {
                futures.add(executor.submit(() -> {
                    start.await(5, TimeUnit.SECONDS);
                    return post(BASE + "/invoices/" + invoiceId + "/finalize", "");
                }));
            }
            start.countDown();
            Set<String> numbers = new HashSet<>();
            for (Future<HttpResponse<String>> future : futures) {
                HttpResponse<String> response = future.get(20, TimeUnit.SECONDS);
                assertEquals(200, response.statusCode(), response.body());
                numbers.add((String) dataOf(response.body()).get("number"));
            }
            assertEquals(count, numbers.size(), "并发定稿必须生成互不重复的账单编号");
        } finally {
            executor.shutdownNow();
        }
    }

    @Test
    void repeatedFinalizeReturnsConflict() throws Exception {
        String invoiceId = createInvoice(UUID.randomUUID(), UUID.randomUUID());
        assertEquals(200, post(BASE + "/invoices/" + invoiceId + "/lines",
                lineBody("一次定稿", 1, 1000L)).statusCode());
        assertEquals(200, post(BASE + "/invoices/" + invoiceId + "/finalize", "")
                .statusCode());

        HttpResponse<String> response = post(BASE + "/invoices/" + invoiceId + "/finalize", "");

        assertEquals(409, response.statusCode(), response.body());
        assertEquals("COMMON_CONFLICT", errorOf(response.body()).get("code"));
        assertTrue(detailsOf(errorOf(response.body())).containsKey("status"));
    }

    @Test
    void finalizeWithoutLinesReturnsInvalidArgument() throws Exception {
        String invoiceId = createInvoice(UUID.randomUUID(), UUID.randomUUID());

        HttpResponse<String> response = post(BASE + "/invoices/" + invoiceId + "/finalize", "");

        assertEquals(400, response.statusCode(), response.body());
        assertEquals("COMMON_INVALID_ARGUMENT", errorOf(response.body()).get("code"));
        assertTrue(detailsOf(errorOf(response.body())).containsKey("lines"));

        HttpResponse<String> fetched = get(BASE + "/invoices/" + invoiceId);
        assertEquals("DRAFT", dataOf(fetched.body()).get("status"));
    }

    @Test
    void partialPaymentKeepsInvoiceOpen() throws Exception {
        String invoiceId = createFinalizedInvoice(1000L);

        HttpResponse<String> response = post(BASE + "/invoices/" + invoiceId + "/mark-paid",
                paidBody(400L));

        assertEquals(200, response.statusCode(), response.body());
        Map<String, Object> data = dataOf(response.body());
        assertEquals("OPEN", data.get("status"));
        assertEquals(400, data.get("amountPaid"));
        assertEquals(1000, data.get("total"));
    }

    @Test
    void overpaymentReturnsInvalidArgument() throws Exception {
        String invoiceId = createFinalizedInvoice(1000L);

        HttpResponse<String> response = post(BASE + "/invoices/" + invoiceId + "/mark-paid",
                paidBody(1001L));

        assertEquals(400, response.statusCode(), response.body());
        assertEquals("COMMON_INVALID_ARGUMENT", errorOf(response.body()).get("code"));
        assertTrue(detailsOf(errorOf(response.body())).containsKey("amount"));

        HttpResponse<String> fetched = get(BASE + "/invoices/" + invoiceId);
        assertEquals(0, dataOf(fetched.body()).get("amountPaid"));
    }

    @Test
    void fullPaymentMarksInvoicePaid() throws Exception {
        String invoiceId = createFinalizedInvoice(1000L);

        HttpResponse<String> partial = post(BASE + "/invoices/" + invoiceId + "/mark-paid",
                paidBody(600L));
        assertEquals(200, partial.statusCode(), partial.body());
        assertEquals("OPEN", dataOf(partial.body()).get("status"));

        HttpResponse<String> response = post(BASE + "/invoices/" + invoiceId + "/mark-paid",
                paidBody(400L));

        assertEquals(200, response.statusCode(), response.body());
        Map<String, Object> data = dataOf(response.body());
        assertEquals("PAID", data.get("status"));
        assertEquals(1000, data.get("amountPaid"));
    }

    @Test
    void voidChangesInvoiceStatus() throws Exception {
        String invoiceId = createInvoice(UUID.randomUUID(), UUID.randomUUID());

        HttpResponse<String> response = post(BASE + "/invoices/" + invoiceId + "/void", "");

        assertEquals(200, response.statusCode(), response.body());
        assertEquals("VOID", dataOf(response.body()).get("status"));

        HttpResponse<String> fetched = get(BASE + "/invoices/" + invoiceId);
        assertEquals("VOID", dataOf(fetched.body()).get("status"));
    }

    @Test
    void payingVoidInvoiceReturnsConflict() throws Exception {
        String invoiceId = createInvoice(UUID.randomUUID(), UUID.randomUUID());
        assertEquals(200, post(BASE + "/invoices/" + invoiceId + "/void", "").statusCode());

        HttpResponse<String> response = post(BASE + "/invoices/" + invoiceId + "/mark-paid",
                paidBody(100L));

        assertEquals(409, response.statusCode(), response.body());
        assertEquals("COMMON_CONFLICT", errorOf(response.body()).get("code"));
        assertTrue(detailsOf(errorOf(response.body())).containsKey("status"));
    }

    @Test
    void findsInvoicesByCustomerAndNumber() throws Exception {
        UUID tenantId = UUID.randomUUID();
        UUID customerId = UUID.randomUUID();
        String firstId = createFinalizedInvoice(tenantId, customerId, 1000L);
        String secondId = createFinalizedInvoice(tenantId, customerId, 2000L);
        String secondNumber = (String) dataOf(get(BASE + "/invoices/" + secondId).body())
                .get("number");

        HttpResponse<String> byCustomer = get(BASE + "/invoices?customerId=" + customerId);
        assertEquals(200, byCustomer.statusCode(), byCustomer.body());
        List<Map<String, Object>> invoices = dataListOf(byCustomer.body());
        assertEquals(2, invoices.size());
        assertEquals(secondId, invoices.get(0).get("id"));
        assertEquals(firstId, invoices.get(1).get("id"));

        HttpResponse<String> byNumber = get(BASE + "/invoices?number="
                + URLEncoder.encode(secondNumber, StandardCharsets.UTF_8));
        assertEquals(200, byNumber.statusCode(), byNumber.body());
        assertEquals(secondId, dataOf(byNumber.body()).get("id"));
    }

    @Test
    void unknownInvoiceReturnsNotFound() throws Exception {
        String missingId = UUID.randomUUID().toString();

        HttpResponse<String> byId = get(BASE + "/invoices/" + missingId);
        HttpResponse<String> addLine = post(BASE + "/invoices/" + missingId + "/lines",
                lineBody("不存在", 1, 100L));
        HttpResponse<String> finalize = post(BASE + "/invoices/" + missingId + "/finalize", "");
        HttpResponse<String> markPaid = post(BASE + "/invoices/" + missingId + "/mark-paid",
                paidBody(100L));
        HttpResponse<String> voidInvoice = post(BASE + "/invoices/" + missingId + "/void", "");
        HttpResponse<String> deleteLine = delete(BASE + "/invoices/" + missingId
                + "/lines/" + UUID.randomUUID());

        assertEquals(404, byId.statusCode(), byId.body());
        assertEquals(404, addLine.statusCode(), addLine.body());
        assertEquals(404, finalize.statusCode(), finalize.body());
        assertEquals(404, markPaid.statusCode(), markPaid.body());
        assertEquals(404, voidInvoice.statusCode(), voidInvoice.body());
        assertEquals(404, deleteLine.statusCode(), deleteLine.body());
        assertEquals("COMMON_NOT_FOUND", errorOf(byId.body()).get("code"));
        assertEquals("COMMON_NOT_FOUND", errorOf(deleteLine.body()).get("code"));
    }

    @Test
    void unknownNumberReturnsNotFound() throws Exception {
        HttpResponse<String> response = get(BASE + "/invoices?number=INV-202603-999999");

        assertEquals(404, response.statusCode(), response.body());
        assertEquals("COMMON_NOT_FOUND", errorOf(response.body()).get("code"));
    }

    private String createInvoice(UUID tenantId, UUID customerId) throws Exception {
        HttpResponse<String> response = post(BASE + "/invoices",
                invoiceBody(tenantId, customerId, null, "USD",
                        PERIOD_START, PERIOD_END, DUE_AT));
        assertEquals(200, response.statusCode(), response.body());
        return (String) dataOf(response.body()).get("id");
    }

    private String createFinalizedInvoice(long total) throws Exception {
        return createFinalizedInvoice(UUID.randomUUID(), UUID.randomUUID(), total);
    }

    private String createFinalizedInvoice(UUID tenantId, UUID customerId, long total)
            throws Exception {
        String invoiceId = createInvoice(tenantId, customerId);
        HttpResponse<String> added = post(BASE + "/invoices/" + invoiceId + "/lines",
                lineBody("账单项目", 1, total));
        assertEquals(200, added.statusCode(), added.body());
        HttpResponse<String> finalized = post(BASE + "/invoices/" + invoiceId + "/finalize", "");
        assertEquals(200, finalized.statusCode(), finalized.body());
        return invoiceId;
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

    private HttpResponse<String> delete(String path) throws Exception {
        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create("http://127.0.0.1:" + serverPort + path))
                .timeout(Duration.ofSeconds(10))
                .DELETE()
                .build();
        return httpClient.send(request, HttpResponse.BodyHandlers.ofString());
    }

    private static String invoiceBody(UUID tenantId, UUID customerId, UUID subscriptionId,
                                      String currency, String periodStart, String periodEnd,
                                      String dueAt) throws Exception {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("tenantId", tenantId.toString());
        body.put("customerId", customerId.toString());
        if (subscriptionId != null) {
            body.put("subscriptionId", subscriptionId.toString());
        }
        body.put("currency", currency);
        body.put("periodStart", periodStart);
        body.put("periodEnd", periodEnd);
        body.put("dueAt", dueAt);
        return MAPPER.writeValueAsString(body);
    }

    private static String lineBody(String description, int quantity, long unitAmount)
            throws Exception {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("description", description);
        body.put("quantity", quantity);
        body.put("unitAmount", unitAmount);
        return MAPPER.writeValueAsString(body);
    }

    private static String paidBody(long amount) throws Exception {
        return MAPPER.writeValueAsString(Map.of("amount", amount));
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

    private static List<Map<String, Object>> dataListOf(Object value) {
        return mapListOf(value);
    }

    private static Map<String, Object> errorOf(String body) {
        Map<String, Object> root = parse(body);
        Map<String, Object> error = mapOf(root.get("error"));
        assertNotNull(error, "响应缺少 error: " + body);
        return error;
    }

    private static Map<String, Object> detailsOf(Map<String, Object> error) {
        Map<String, Object> details = mapOf(error.get("details"));
        assertNotNull(details, "错误缺少 details: " + error);
        return details;
    }

    private static Object mapValue(Map<String, Object> map, String key) {
        Object value = map.get(key);
        assertNotNull(value, "缺少字段: " + key);
        return value;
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