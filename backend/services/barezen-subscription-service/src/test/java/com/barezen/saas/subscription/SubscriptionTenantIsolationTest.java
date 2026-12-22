package com.barezen.saas.subscription;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.barezen.saas.common.web.security.TenantMembershipResolver;
import com.barezen.saas.subscription.billing.BillingInterval;
import com.barezen.saas.subscription.checkout.CheckoutSessionEntity;
import com.barezen.saas.subscription.checkout.CheckoutSessionRepository;
import com.barezen.saas.subscription.checkout.CheckoutSessionStatus;
import com.barezen.saas.subscription.client.CatalogCheckoutDetail;
import com.barezen.saas.subscription.client.CatalogClient;
import com.barezen.saas.subscription.client.PaymentClient;
import com.barezen.saas.subscription.customer.CustomerEntity;
import com.barezen.saas.subscription.customer.CustomerRepository;
import com.barezen.saas.subscription.customer.CustomerStatus;
import com.barezen.saas.subscription.subscription.SubscriptionEntity;
import com.barezen.saas.subscription.subscription.SubscriptionRepository;
import com.barezen.saas.subscription.subscription.SubscriptionStatus;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

/**
 * 订阅资源租户归属校验：非成员不能读取或操作其他租户的客户、结账会话与订阅，
 * 列表按调用者可访问的租户过滤，管理员放行。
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
                "spring.datasource.url=jdbc:h2:mem:subscriptiontenant;MODE=PostgreSQL;DB_CLOSE_DELAY=-1",
                "spring.datasource.driver-class-name=org.h2.Driver",
                "spring.datasource.username=sa",
                "spring.datasource.password=",
                "management.server.port=0",
                "barezen.security.trust-incoming-trace-parent=false",
                "barezen.subscription.events-enabled=false",
                "barezen.tenant-scope.enforcement-enabled=true"
        })
class SubscriptionTenantIsolationTest {

    private static final ObjectMapper MAPPER = JsonMapper.builder().build();
    private static final String BASE = "/internal-api/v1/subscriptions";
    private static final Map<String, Set<String>> MEMBERSHIPS = new ConcurrentHashMap<>();

    private final HttpClient httpClient = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(5))
            .build();

    @LocalServerPort
    private int serverPort;

    @Autowired
    private CustomerRepository customerRepository;

    @Autowired
    private CheckoutSessionRepository checkoutSessionRepository;

    @Autowired
    private SubscriptionRepository subscriptionRepository;

    @TestConfiguration
    static class Stubs {
        @Bean
        @Primary
        TenantMembershipResolver tenantMembershipResolver() {
            return (tenantId, userId) -> MEMBERSHIPS
                    .getOrDefault(tenantId.toString(), Set.of())
                    .contains(userId.toString());
        }

        @Bean
        @Primary
        PaymentClient paymentClient() {
            return Mockito.mock(PaymentClient.class);
        }

        @Bean
        @Primary
        CatalogClient catalogClient() {
            return (tenantId, planId, priceId) -> new CatalogCheckoutDetail(
                    UUID.randomUUID(), "产品", planId, "套餐", "MONTH", 1,
                    priceId, 9900, "CNY", true);
        }
    }

    @BeforeEach
    void resetMemberships() {
        MEMBERSHIPS.clear();
    }

    @Test
    void nonMemberCannotCreateCustomerOrCheckoutSessionForOtherTenant() throws Exception {
        UUID tenantId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();

        HttpResponse<String> customer = postJson(BASE + "/customers",
                customerBody(tenantId, uniqueEmail(), "越权客户", null), userId.toString());
        assertEquals(404, customer.statusCode(), customer.body());
        assertEquals(0, customerRepository.countByTenantId(tenantId));

        UUID customerId = seedCustomer(tenantId, UUID.randomUUID()).getId();
        HttpResponse<String> session = postJson(BASE + "/checkout-sessions",
                checkoutBody(tenantId, customerId), userId.toString());
        assertEquals(404, session.statusCode(), session.body());
        assertEquals(0, checkoutSessionRepository.findAll().stream()
                .filter(item -> customerId.equals(item.getCustomerId()))
                .count(), "被拒绝的请求不应创建结账会话");
    }

    @Test
    void nonMemberCannotReadOrUpdateOtherTenantCustomer() throws Exception {
        UUID tenantId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        CustomerEntity customer = seedCustomer(tenantId, UUID.randomUUID());

        assertEquals(404, get(BASE + "/customers/" + customer.getId(),
                userId.toString()).statusCode());
        assertEquals(404, get(BASE + "/customers?email="
                        + URLEncoder.encode(customer.getEmail(), StandardCharsets.UTF_8)
                        + "&tenantId=" + tenantId, userId.toString()).statusCode());

        HttpResponse<String> update = putJson(BASE + "/customers/" + customer.getId(),
                MAPPER.writeValueAsString(Map.of("name", "越权改名", "status", "DISABLED")),
                userId.toString());
        assertEquals(404, update.statusCode(), update.body());
        CustomerEntity unchanged = customerRepository.findById(customer.getId()).orElseThrow();
        assertEquals("测试客户", unchanged.getName());
        assertEquals(CustomerStatus.ACTIVE, unchanged.getStatus());
    }

    @Test
    void nonMemberCannotReadOrMutateOtherTenantSubscription() throws Exception {
        UUID tenantId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        UUID customerId = UUID.randomUUID();
        SubscriptionEntity subscription = seedSubscription(tenantId, customerId,
                SubscriptionStatus.ACTIVE);

        assertEquals(404, get(BASE + "/subscriptions/" + subscription.getId(),
                userId.toString()).statusCode());

        List<HttpResponse<String>> responses = List.of(
                postJson(BASE + "/subscriptions/" + subscription.getId() + "/cancel",
                        MAPPER.writeValueAsString(Map.of("atPeriodEnd", false)), userId.toString()),
                postJson(BASE + "/subscriptions/" + subscription.getId() + "/renew",
                        MAPPER.writeValueAsString(Map.of("paymentReference",
                                UUID.randomUUID().toString())), userId.toString()),
                postJson(BASE + "/subscriptions/" + subscription.getId() + "/resume",
                        "", userId.toString()),
                postJson(BASE + "/subscriptions/" + subscription.getId() + "/pause",
                        "", userId.toString()),
                postJson(BASE + "/subscriptions/" + subscription.getId() + "/resume-pause",
                        "", userId.toString()),
                postJson(BASE + "/subscriptions/" + subscription.getId() + "/process-due",
                        "", userId.toString()),
                postJson(BASE + "/subscriptions/" + subscription.getId() + "/expire",
                        "", userId.toString()));
        for (HttpResponse<String> response : responses) {
            assertEquals(404, response.statusCode(), response.body());
        }
        SubscriptionEntity unchanged = subscriptionRepository.findById(subscription.getId())
                .orElseThrow();
        assertEquals(SubscriptionStatus.ACTIVE, unchanged.getStatus());
        assertTrue(!unchanged.isCancelAtPeriodEnd(), "被拒绝的请求不应修改取消标记");
    }

    @Test
    void nonMemberCannotReadOrCompleteOtherTenantCheckoutSession() throws Exception {
        UUID tenantId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        CustomerEntity customer = seedCustomer(tenantId, UUID.randomUUID());
        CheckoutSessionEntity session = seedCheckoutSession(tenantId, customer.getId());

        assertEquals(404, get(BASE + "/checkout-sessions/" + session.getId(),
                userId.toString()).statusCode());

        HttpResponse<String> complete = postJson(BASE + "/checkout-sessions/"
                        + session.getId() + "/complete",
                MAPPER.writeValueAsString(Map.of(
                        "paymentReference", UUID.randomUUID().toString(),
                        "billingInterval", "MONTH",
                        "intervalCount", 1)), userId.toString());
        assertEquals(404, complete.statusCode(), complete.body());
        assertEquals(CheckoutSessionStatus.OPEN,
                checkoutSessionRepository.findById(session.getId()).orElseThrow().getStatus());
        assertEquals(0, subscriptionRepository.findAll().stream()
                .filter(item -> customer.getId().equals(item.getCustomerId()))
                .count(), "被拒绝的完成请求不应创建订阅");
    }

    @Test
    void memberCanReadAndUpdateOwnTenantResources() throws Exception {
        UUID tenantId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        MEMBERSHIPS.put(tenantId.toString(), Set.of(userId.toString()));
        CustomerEntity customer = seedCustomer(tenantId, UUID.randomUUID());
        SubscriptionEntity subscription = seedSubscription(tenantId, customer.getId(),
                SubscriptionStatus.ACTIVE);
        CheckoutSessionEntity session = seedCheckoutSession(tenantId, customer.getId());

        assertEquals(200, get(BASE + "/customers/" + customer.getId(),
                userId.toString()).statusCode());
        assertEquals(200, get(BASE + "/checkout-sessions/" + session.getId(),
                userId.toString()).statusCode());
        assertEquals(200, get(BASE + "/subscriptions/" + subscription.getId(),
                userId.toString()).statusCode());

        HttpResponse<String> update = putJson(BASE + "/customers/" + customer.getId(),
                MAPPER.writeValueAsString(Map.of("name", "成员改名", "status", "ACTIVE")),
                userId.toString());
        assertEquals(200, update.statusCode(), update.body());
        assertEquals("成员改名", customerRepository.findById(customer.getId())
                .orElseThrow().getName());

        HttpResponse<String> cancel = postJson(BASE + "/subscriptions/" + subscription.getId()
                        + "/cancel",
                MAPPER.writeValueAsString(Map.of("atPeriodEnd", true)), userId.toString());
        assertEquals(200, cancel.statusCode(), cancel.body());
    }

    @Test
    void listSubscriptionsByCustomerFiltersOutOtherTenantRecords() throws Exception {
        UUID allowedTenant = UUID.randomUUID();
        UUID otherTenant = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        UUID customerId = UUID.randomUUID();
        MEMBERSHIPS.put(allowedTenant.toString(), Set.of(userId.toString()));
        SubscriptionEntity visible = seedSubscription(allowedTenant, customerId,
                SubscriptionStatus.ACTIVE);
        SubscriptionEntity hidden = seedSubscription(otherTenant, customerId,
                SubscriptionStatus.ACTIVE);

        HttpResponse<String> response = get(BASE + "/subscriptions?customerId=" + customerId,
                userId.toString());

        assertEquals(404, get(BASE + "/subscriptions/" + hidden.getId(),
                userId.toString()).statusCode());
        assertEquals(200, response.statusCode(), response.body());
        List<Map<String, Object>> items = dataListOf(response.body());
        assertEquals(1, items.size(), "列表只能包含调用者可访问租户的记录");
        assertEquals(visible.getId().toString(), items.get(0).get("id"));
        assertEquals("1", response.headers().firstValue("X-Total-Count").orElse(null));
    }

    @Test
    void platformAdminCanAccessOtherTenantSubscription() throws Exception {
        UUID tenantId = UUID.randomUUID();
        UUID customerId = UUID.randomUUID();
        SubscriptionEntity subscription = seedSubscription(tenantId, customerId,
                SubscriptionStatus.ACTIVE);
        UUID adminId = UUID.randomUUID();

        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create("http://127.0.0.1:" + serverPort + BASE
                        + "/subscriptions/" + subscription.getId()))
                .timeout(Duration.ofSeconds(10))
                .header("X-BareZen-User-Id", adminId.toString())
                .header("X-BareZen-Roles", "PLATFORM_ADMIN")
                .GET()
                .build();
        HttpResponse<String> response = httpClient.send(request,
                HttpResponse.BodyHandlers.ofString());

        assertEquals(200, response.statusCode(), response.body());
    }

    private CustomerEntity seedCustomer(UUID tenantId, UUID customerId) {
        Instant now = Instant.now();
        CustomerEntity customer = new CustomerEntity();
        customer.setId(customerId);
        customer.setTenantId(tenantId);
        customer.setEmail(uniqueEmail());
        customer.setName("测试客户");
        customer.setStatus(CustomerStatus.ACTIVE);
        customer.setCreatedAt(now);
        customer.setUpdatedAt(now);
        return customerRepository.saveAndFlush(customer);
    }

    private SubscriptionEntity seedSubscription(UUID tenantId, UUID customerId,
                                                SubscriptionStatus status) {
        Instant now = Instant.now();
        SubscriptionEntity subscription = new SubscriptionEntity();
        subscription.setId(UUID.randomUUID());
        subscription.setTenantId(tenantId);
        subscription.setCustomerId(customerId);
        subscription.setPlanId(UUID.randomUUID());
        subscription.setPriceId(UUID.randomUUID());
        subscription.setStatus(status);
        subscription.setCurrentPeriodStart(now);
        subscription.setCurrentPeriodEnd(now.plus(Duration.ofDays(30)));
        subscription.setCancelAtPeriodEnd(false);
        subscription.setCreatedAt(now);
        subscription.setUpdatedAt(now);
        subscription.setBillingInterval(BillingInterval.MONTH);
        subscription.setIntervalCount(1);
        subscription.setBillingAnchorDay(1);
        return subscriptionRepository.saveAndFlush(subscription);
    }

    private CheckoutSessionEntity seedCheckoutSession(UUID tenantId, UUID customerId) {
        Instant now = Instant.now();
        CheckoutSessionEntity session = new CheckoutSessionEntity();
        session.setId(UUID.randomUUID());
        session.setTenantId(tenantId);
        session.setCustomerId(customerId);
        session.setPlanId(UUID.randomUUID());
        session.setPriceId(UUID.randomUUID());
        session.setStatus(CheckoutSessionStatus.OPEN);
        session.setSuccessUrl("https://example.com/success");
        session.setCancelUrl("https://example.com/cancel");
        session.setExpiresAt(now.plus(Duration.ofMinutes(30)));
        session.setCreatedAt(now);
        return checkoutSessionRepository.saveAndFlush(session);
    }

    private static String customerBody(UUID tenantId, String email, String name,
                                       String externalRef) throws Exception {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("tenantId", tenantId.toString());
        body.put("email", email);
        body.put("name", name);
        if (externalRef != null) {
            body.put("externalRef", externalRef);
        }
        return MAPPER.writeValueAsString(body);
    }

    private static String checkoutBody(UUID tenantId, UUID customerId) throws Exception {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("tenantId", tenantId.toString());
        body.put("customerId", customerId.toString());
        body.put("planId", UUID.randomUUID().toString());
        body.put("priceId", UUID.randomUUID().toString());
        body.put("successUrl", "https://example.com/success");
        body.put("cancelUrl", "https://example.com/cancel");
        return MAPPER.writeValueAsString(body);
    }

    private HttpResponse<String> get(String path, String userId) throws Exception {
        return send("GET", path, null, userId);
    }

    private HttpResponse<String> postJson(String path, String body, String userId)
            throws Exception {
        return send("POST", path, body, userId);
    }

    private HttpResponse<String> putJson(String path, String body, String userId)
            throws Exception {
        return send("PUT", path, body, userId);
    }

    private HttpResponse<String> send(String method, String path, String body, String userId)
            throws Exception {
        HttpRequest.Builder builder = HttpRequest.newBuilder()
                .uri(URI.create("http://127.0.0.1:" + serverPort + path))
                .timeout(Duration.ofSeconds(10))
                .header("Content-Type", "application/json");
        if (userId != null) {
            builder.header("X-BareZen-User-Id", userId);
        }
        if ("GET".equals(method)) {
            builder.GET();
        } else {
            builder.method(method, HttpRequest.BodyPublishers.ofString(
                    body == null ? "" : body));
        }
        return httpClient.send(builder.build(), HttpResponse.BodyHandlers.ofString());
    }

    private static Map<String, Object> dataOf(String body) {
        Map<String, Object> root = MAPPER.readValue(body,
                MAPPER.getTypeFactory().constructMapType(LinkedHashMap.class,
                        String.class, Object.class));
        return mapValue(root, "data");
    }

    private static List<Map<String, Object>> dataListOf(String body) {
        Map<String, Object> root = MAPPER.readValue(body,
                MAPPER.getTypeFactory().constructMapType(LinkedHashMap.class,
                        String.class, Object.class));
        Object data = root.get("data");
        return data instanceof List<?> ? mapListValue(data) : List.of();
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> mapValue(Map<String, Object> map, String key) {
        Object value = map.get(key);
        return value instanceof Map<?, ?> ? (Map<String, Object>) value : Map.of();
    }

    @SuppressWarnings("unchecked")
    private static List<Map<String, Object>> mapListValue(Object value) {
        return (List<Map<String, Object>>) value;
    }

    private static String uniqueEmail() {
        return "user-" + UUID.randomUUID().toString().replace("-", "").substring(0, 12)
                + "@example.com";
    }
}
