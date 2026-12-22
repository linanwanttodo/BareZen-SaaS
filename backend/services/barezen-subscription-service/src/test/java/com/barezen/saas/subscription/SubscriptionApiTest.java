package com.barezen.saas.subscription;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.barezen.saas.subscription.checkout.CheckoutSessionEntity;
import com.barezen.saas.subscription.checkout.CheckoutSessionRepository;
import com.barezen.saas.subscription.subscription.SubscriptionEntity;
import com.barezen.saas.subscription.subscription.SubscriptionRepository;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.boot.test.web.server.LocalServerPort;
import com.barezen.saas.subscription.client.CatalogCheckoutDetail;
import com.barezen.saas.subscription.client.CatalogClient;
import com.barezen.saas.subscription.client.PaymentClient;
import com.barezen.saas.subscription.client.PaymentIntent;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

/**
 * Subscription 真实端口接口测试。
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
                "spring.datasource.url=jdbc:h2:mem:subscriptionapi;MODE=PostgreSQL;DB_CLOSE_DELAY=-1",
                "spring.datasource.driver-class-name=org.h2.Driver",
                "spring.datasource.username=sa",
                "spring.datasource.password=",
                "management.server.port=0",
                "barezen.security.trust-incoming-trace-parent=false",
                "barezen.subscription.events-enabled=false"
        })
class SubscriptionApiTest {

    private static final ObjectMapper MAPPER = JsonMapper.builder().build();
    private static final String BASE = "/internal-api/v1/subscriptions";

    private final HttpClient httpClient = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(5))
            .build();

    @LocalServerPort
    private int serverPort;

    @Autowired
    private CheckoutSessionRepository checkoutSessionRepository;

    @Autowired
    private SubscriptionRepository subscriptionRepository;

    @Test
    void createsCustomerAndReturnsActiveView() throws Exception {
        UUID tenantId = UUID.randomUUID();
        String email = uniqueEmail();

        HttpResponse<String> response = post(BASE + "/customers",
                customerBody(tenantId, email, "Demo Customer", "crm-1"));

        assertEquals(200, response.statusCode(), response.body());
        Map<String, Object> data = dataOf(response.body());
        assertNotNull(data.get("id"));
        assertEquals(tenantId.toString(), data.get("tenantId"));
        assertEquals(email, data.get("email"));
        assertEquals("Demo Customer", data.get("name"));
        assertEquals("crm-1", data.get("externalRef"));
        assertEquals("ACTIVE", data.get("status"));
        assertNotNull(data.get("createdAt"));
        assertNotNull(data.get("updatedAt"));
        assertFalse(response.body().contains("password"));
    }

    @Test
    void duplicateCustomerReturnsConflict() throws Exception {
        UUID tenantId = UUID.randomUUID();
        String email = uniqueEmail();
        assertEquals(200, post(BASE + "/customers",
                customerBody(tenantId, email, "First Customer", null)).statusCode());

        HttpResponse<String> second = post(BASE + "/customers",
                customerBody(tenantId, email, "Second Customer", null));

        assertEquals(409, second.statusCode(), second.body());
        Map<String, Object> error = errorOf(second.body());
        assertEquals("COMMON_CONFLICT", error.get("code"));
        assertTrue(detailsOf(error).containsKey("email"));
    }

    @Test
    void getsCustomerByIdAndEmail() throws Exception {
        UUID tenantId = UUID.randomUUID();
        String email = uniqueEmail();
        String customerId = createCustomer(tenantId, email, "Lookup Customer");

        HttpResponse<String> byId = get(BASE + "/customers/" + customerId);
        HttpResponse<String> byEmail = get(BASE + "/customers?email="
                + URLEncoder.encode(email, StandardCharsets.UTF_8)
                + "&tenantId=" + tenantId);

        assertEquals(200, byId.statusCode(), byId.body());
        assertEquals(200, byEmail.statusCode(), byEmail.body());
        assertEquals(customerId, dataOf(byId.body()).get("id"));
        assertEquals(customerId, dataOf(byEmail.body()).get("id"));
        assertEquals(email, dataOf(byEmail.body()).get("email"));
    }

    @Test
    void createsCheckoutSessionWithOpenStatus() throws Exception {
        UUID tenantId = UUID.randomUUID();
        String customerId = createCustomer(tenantId, uniqueEmail(), "Checkout Customer");
        UUID planId = UUID.randomUUID();
        UUID priceId = UUID.randomUUID();

        HttpResponse<String> response = post(BASE + "/checkout-sessions",
                checkoutBody(tenantId, customerId, planId, priceId,
                        "https://example.com/success", "https://example.com/cancel"));

        assertEquals(200, response.statusCode(), response.body());
        Map<String, Object> data = dataOf(response.body());
        assertNotNull(data.get("id"));
        assertEquals(tenantId.toString(), data.get("tenantId"));
        assertEquals(customerId, data.get("customerId"));
        assertEquals(planId.toString(), data.get("planId"));
        assertEquals(priceId.toString(), data.get("priceId"));
        assertEquals("OPEN", data.get("status"));
        assertEquals("https://example.com/success", data.get("successUrl"));
        assertEquals("https://example.com/cancel", data.get("cancelUrl"));
        assertNotNull(data.get("expiresAt"));
        assertTrue(Instant.parse((String) data.get("expiresAt"))
                .isAfter(Instant.parse((String) data.get("createdAt"))));

        HttpResponse<String> fetched = get(BASE + "/checkout-sessions/" + data.get("id"));
        assertEquals(200, fetched.statusCode(), fetched.body());
        assertEquals("OPEN", dataOf(fetched.body()).get("status"));
    }

    @Test
    void invalidUrlReturnsInvalidArgument() throws Exception {
        UUID tenantId = UUID.randomUUID();
        String customerId = createCustomer(tenantId, uniqueEmail(), "Url Customer");

        HttpResponse<String> unsafe = post(BASE + "/checkout-sessions",
                checkoutBody(tenantId, customerId, UUID.randomUUID(), UUID.randomUUID(),
                        "ftp://example.com/success", null));
        HttpResponse<String> tooLong = post(BASE + "/checkout-sessions",
                checkoutBody(tenantId, customerId, UUID.randomUUID(), UUID.randomUUID(),
                        "https://example.com/" + "a".repeat(500), null));

        assertEquals(400, unsafe.statusCode(), unsafe.body());
        assertEquals("COMMON_INVALID_ARGUMENT", errorOf(unsafe.body()).get("code"));
        assertTrue(detailsOf(errorOf(unsafe.body())).containsKey("successUrl"));

        assertEquals(400, tooLong.statusCode(), tooLong.body());
        assertEquals("COMMON_INVALID_ARGUMENT", errorOf(tooLong.body()).get("code"));
        assertTrue(detailsOf(errorOf(tooLong.body())).containsKey("successUrl"));
    }

    @Test
    void completesCheckoutSessionAndCreatesActiveSubscription() throws Exception {
        Fixture fixture = newSubscription();

        Map<String, Object> subscription = fixture.subscription();
        assertEquals("ACTIVE", subscription.get("status"));
        assertEquals(fixture.customerId(), subscription.get("customerId"));
        assertFalse((Boolean) subscription.get("cancelAtPeriodEnd"));
        assertNotNull(subscription.get("currentPeriodStart"));
        assertNotNull(subscription.get("currentPeriodEnd"));
        // 月付周期按日历加自然月，不是固定 30 天
        assertEquals(Instant.parse((String) subscription.get("currentPeriodStart"))
                        .atZone(java.time.ZoneOffset.UTC).plusMonths(1).toInstant(),
                Instant.parse((String) subscription.get("currentPeriodEnd")));

        HttpResponse<String> fetched = get(BASE + "/subscriptions/" + fixture.subscriptionId());
        assertEquals(200, fetched.statusCode(), fetched.body());
        assertEquals("ACTIVE", dataOf(fetched.body()).get("status"));
    }

    @Test
    void completingTwiceReturnsSameSubscription() throws Exception {
        Fixture fixture = newSubscription();

        HttpResponse<String> second = post(BASE + "/checkout-sessions/"
                        + fixture.sessionId() + "/complete",
                completeBody(UUID.randomUUID().toString(), "YEAR", 2));

        assertEquals(200, second.statusCode(), second.body());
        assertEquals(fixture.subscriptionId(), dataOf(second.body()).get("id"));
        assertEquals("ACTIVE", dataOf(second.body()).get("status"));
    }

    @Test
    void expiredCheckoutSessionCannotBeCompleted() throws Exception {
        UUID tenantId = UUID.randomUUID();
        String customerId = createCustomer(tenantId, uniqueEmail(), "Expired Customer");
        String sessionId = createCheckoutSession(tenantId, customerId);

        CheckoutSessionEntity session = checkoutSessionRepository
                .findById(UUID.fromString(sessionId))
                .orElseThrow();
        session.setExpiresAt(Instant.now().minusSeconds(60));
        checkoutSessionRepository.saveAndFlush(session);

        HttpResponse<String> response = post(BASE + "/checkout-sessions/" + sessionId + "/complete",
                completeBody(UUID.randomUUID().toString(), "MONTH", 1));

        assertEquals(400, response.statusCode(), response.body());
        assertEquals("COMMON_INVALID_ARGUMENT", errorOf(response.body()).get("code"));
        assertTrue(detailsOf(errorOf(response.body())).containsKey("expiresAt"));
    }

    @Test
    void listsSubscriptionsByCustomer() throws Exception {
        Fixture fixture = newSubscription();

        HttpResponse<String> response = get(BASE + "/subscriptions?customerId="
                + fixture.customerId());

        assertEquals(200, response.statusCode(), response.body());
        List<Map<String, Object>> subscriptions = dataListOf(response.body());
        assertEquals(1, subscriptions.size());
        assertEquals(fixture.subscriptionId(), subscriptions.get(0).get("id"));
    }

    @Test
    void paginatesSubscriptionsByCustomer() throws Exception {
        UUID tenantId = UUID.randomUUID();
        String customerId = createCustomer(tenantId, uniqueEmail(), "Paging Customer");
        for (int index = 0; index < 2; index++) {
            String sessionId = createCheckoutSession(tenantId, customerId);
            HttpResponse<String> completed = post(BASE + "/checkout-sessions/" + sessionId
                    + "/complete", completeBody(UUID.randomUUID().toString(), "MONTH", 1));
            assertEquals(200, completed.statusCode(), completed.body());
        }

        HttpResponse<String> response = get(BASE + "/subscriptions?customerId=" + customerId
                + "&page=0&size=1");

        assertEquals(200, response.statusCode(), response.body());
        assertEquals("2", response.headers().firstValue("X-Total-Count").orElse(null));
        assertEquals("1", response.headers().firstValue("X-Page-Size").orElse(null));
        assertEquals(1, dataListOf(response.body()).size());
    }

    @Test
    void schedulesCancellationAtPeriodEnd() throws Exception {
        Fixture fixture = newSubscription();

        HttpResponse<String> response = post(BASE + "/subscriptions/"
                + fixture.subscriptionId() + "/cancel",
                MAPPER.writeValueAsString(Map.of("atPeriodEnd", true)));

        assertEquals(200, response.statusCode(), response.body());
        Map<String, Object> data = dataOf(response.body());
        assertEquals("ACTIVE", data.get("status"));
        assertTrue((Boolean) data.get("cancelAtPeriodEnd"));

        HttpResponse<String> fetched = get(BASE + "/subscriptions/" + fixture.subscriptionId());
        assertTrue((Boolean) dataOf(fetched.body()).get("cancelAtPeriodEnd"));
    }

    @Test
    void resumesScheduledCancellation() throws Exception {
        Fixture fixture = newSubscription();
        assertEquals(200, post(BASE + "/subscriptions/" + fixture.subscriptionId() + "/cancel",
                MAPPER.writeValueAsString(Map.of("atPeriodEnd", true))).statusCode());

        HttpResponse<String> response = post(BASE + "/subscriptions/"
                + fixture.subscriptionId() + "/resume", "");

        assertEquals(200, response.statusCode(), response.body());
        Map<String, Object> data = dataOf(response.body());
        assertEquals("ACTIVE", data.get("status"));
        assertFalse((Boolean) data.get("cancelAtPeriodEnd"));
    }

    @Test
    void resumesTrialingScheduledCancellation() throws Exception {
        UUID tenantId = UUID.randomUUID();
        String customerId = createCustomer(tenantId, uniqueEmail(), "Trial Resume Customer");
        String sessionId = createCheckoutSession(tenantId, customerId);
        HttpResponse<String> completed = post(BASE + "/checkout-sessions/" + sessionId
                        + "/complete",
                MAPPER.writeValueAsString(Map.of(
                        "paymentReference", UUID.randomUUID().toString(),
                        "billingInterval", "MONTH",
                        "intervalCount", 1,
                        "trial", true)));
        assertEquals(200, completed.statusCode(), completed.body());
        String subscriptionId = (String) dataOf(completed.body()).get("id");
        assertEquals("TRIALING", dataOf(completed.body()).get("status"));
        assertEquals(200, post(BASE + "/subscriptions/" + subscriptionId + "/cancel",
                MAPPER.writeValueAsString(Map.of("atPeriodEnd", true))).statusCode());

        HttpResponse<String> resumed = post(BASE + "/subscriptions/"
                + subscriptionId + "/resume", "");

        assertEquals(200, resumed.statusCode(), resumed.body());
        Map<String, Object> data = dataOf(resumed.body());
        assertEquals("TRIALING", data.get("status"));
        assertFalse((Boolean) data.get("cancelAtPeriodEnd"));
    }

    @Test
    void pausesAndResumesSubscriptionWithPeriodShift() throws Exception {
        Fixture fixture = newSubscription();
        Map<String, Object> before = fixture.subscription();
        Instant periodEnd = Instant.parse((String) before.get("currentPeriodEnd"));

        HttpResponse<String> paused = post(BASE + "/subscriptions/"
                + fixture.subscriptionId() + "/pause", "");
        assertEquals(200, paused.statusCode(), paused.body());
        assertEquals("PAUSED", dataOf(paused.body()).get("status"));
        assertNotNull(dataOf(paused.body()).get("pausedAt"));

        HttpResponse<String> again = post(BASE + "/subscriptions/"
                + fixture.subscriptionId() + "/pause", "");
        assertEquals(200, again.statusCode(), again.body());

        HttpResponse<String> resumed = post(BASE + "/subscriptions/"
                + fixture.subscriptionId() + "/resume-pause", "");
        assertEquals(200, resumed.statusCode(), resumed.body());
        Map<String, Object> after = dataOf(resumed.body());
        assertEquals("ACTIVE", after.get("status"));
        assertNull(after.get("pausedAt"));
        assertTrue(Instant.parse((String) after.get("currentPeriodEnd"))
                .isAfter(periodEnd));

        HttpResponse<String> pausedView = get(BASE + "/subscriptions/"
                + fixture.subscriptionId());
        assertEquals("ACTIVE", dataOf(pausedView.body()).get("status"));
    }

    @Test
    void pausingTrialingSubscriptionReturnsConflict() throws Exception {
        UUID tenantId = UUID.randomUUID();
        String customerId = createCustomer(tenantId, uniqueEmail(), "Trial Customer");
        String sessionId = createCheckoutSession(tenantId, customerId);
        HttpResponse<String> completed = post(BASE + "/checkout-sessions/" + sessionId
                        + "/complete",
                MAPPER.writeValueAsString(Map.of(
                        "paymentReference", UUID.randomUUID().toString(),
                        "billingInterval", "MONTH",
                        "intervalCount", 1,
                        "trial", true)));
        assertEquals(200, completed.statusCode(), completed.body());
        assertEquals("TRIALING", dataOf(completed.body()).get("status"));
        String subscriptionId = (String) dataOf(completed.body()).get("id");

        HttpResponse<String> paused = post(BASE + "/subscriptions/"
                + subscriptionId + "/pause", "");
        assertEquals(409, paused.statusCode(), paused.body());

        HttpResponse<String> canceled = post(BASE + "/subscriptions/"
                + subscriptionId + "/cancel",
                MAPPER.writeValueAsString(Map.of("atPeriodEnd", false)));
        assertEquals(200, canceled.statusCode(), canceled.body());
    }

    @Test
    void expiringPastDueSubscriptionAfterGrace() throws Exception {
        Fixture active = newSubscription();
        SubscriptionEntity subscription = subscriptionRepository
                .findById(UUID.fromString(active.subscriptionId())).orElseThrow();
        subscription.setCurrentPeriodEnd(Instant.now().minusSeconds(60));
        subscriptionRepository.save(subscription);

        HttpResponse<String> due = post(BASE + "/subscriptions/"
                + active.subscriptionId() + "/process-due", "");
        assertEquals(200, due.statusCode(), due.body());
        assertEquals("PAST_DUE", dataOf(due.body()).get("status"));

        HttpResponse<String> expired = post(BASE + "/subscriptions/"
                + active.subscriptionId() + "/expire", "");
        assertEquals(200, expired.statusCode(), expired.body());
        assertEquals("EXPIRED", dataOf(expired.body()).get("status"));

        HttpResponse<String> secondExpire = post(BASE + "/subscriptions/"
                + active.subscriptionId() + "/expire", "");
        assertEquals("EXPIRED", dataOf(secondExpire.body()).get("status"));
    }

    @Test
    void pauseAndResumeRejectWrongStates() throws Exception {
        Fixture fixture = newSubscription();

        HttpResponse<String> resumeNotPaused = post(BASE + "/subscriptions/"
                + fixture.subscriptionId() + "/resume-pause", "");
        assertEquals(409, resumeNotPaused.statusCode(), resumeNotPaused.body());

        assertEquals(200, post(BASE + "/subscriptions/"
                + fixture.subscriptionId() + "/cancel",
                MAPPER.writeValueAsString(Map.of("atPeriodEnd", false))).statusCode());

        HttpResponse<String> pauseCanceled = post(BASE + "/subscriptions/"
                + fixture.subscriptionId() + "/pause", "");
        assertEquals(409, pauseCanceled.statusCode(), pauseCanceled.body());
    }

    @Test
    void trialingSubscriptionBecomesPastDueWhenPeriodEnds() throws Exception {
        UUID tenantId = UUID.randomUUID();
        String customerId = createCustomer(tenantId, uniqueEmail(), "Trial Due Customer");
        String sessionId = createCheckoutSession(tenantId, customerId);
        HttpResponse<String> completed = post(BASE + "/checkout-sessions/" + sessionId
                        + "/complete",
                MAPPER.writeValueAsString(Map.of(
                        "paymentReference", UUID.randomUUID().toString(),
                        "billingInterval", "MONTH",
                        "intervalCount", 1,
                        "trial", true)));
        assertEquals(200, completed.statusCode(), completed.body());
        String subscriptionId = (String) dataOf(completed.body()).get("id");

        SubscriptionEntity subscription = subscriptionRepository
                .findById(UUID.fromString(subscriptionId)).orElseThrow();
        subscription.setCurrentPeriodEnd(Instant.now().minusSeconds(60));
        subscriptionRepository.save(subscription);

        HttpResponse<String> due = post(BASE + "/subscriptions/"
                + subscriptionId + "/process-due", "");

        assertEquals(200, due.statusCode(), due.body());
        assertEquals("PAST_DUE", dataOf(due.body()).get("status"));
    }

    @Test
    void trialingSubscriptionWithScheduledCancelEndsAsCanceled() throws Exception {
        UUID tenantId = UUID.randomUUID();
        String customerId = createCustomer(tenantId, uniqueEmail(), "Trial Cancel Customer");
        String sessionId = createCheckoutSession(tenantId, customerId);
        HttpResponse<String> completed = post(BASE + "/checkout-sessions/" + sessionId
                        + "/complete",
                MAPPER.writeValueAsString(Map.of(
                        "paymentReference", UUID.randomUUID().toString(),
                        "billingInterval", "MONTH",
                        "intervalCount", 1,
                        "trial", true)));
        assertEquals(200, completed.statusCode(), completed.body());
        String subscriptionId = (String) dataOf(completed.body()).get("id");
        assertEquals(200, post(BASE + "/subscriptions/" + subscriptionId + "/cancel",
                MAPPER.writeValueAsString(Map.of("atPeriodEnd", true))).statusCode());

        SubscriptionEntity subscription = subscriptionRepository
                .findById(UUID.fromString(subscriptionId)).orElseThrow();
        subscription.setCurrentPeriodEnd(Instant.now().minusSeconds(60));
        subscriptionRepository.save(subscription);

        HttpResponse<String> due = post(BASE + "/subscriptions/"
                + subscriptionId + "/process-due", "");

        assertEquals(200, due.statusCode(), due.body());
        assertEquals("CANCELED", dataOf(due.body()).get("status"));
    }

    @Test
    void cancelsImmediately() throws Exception {
        Fixture fixture = newSubscription();

        HttpResponse<String> response = post(BASE + "/subscriptions/"
                + fixture.subscriptionId() + "/cancel",
                MAPPER.writeValueAsString(Map.of("atPeriodEnd", false)));

        assertEquals(200, response.statusCode(), response.body());
        Map<String, Object> data = dataOf(response.body());
        assertEquals("CANCELED", data.get("status"));
        assertFalse((Boolean) data.get("cancelAtPeriodEnd"));
        assertNotNull(data.get("canceledAt"));

        HttpResponse<String> repeat = post(BASE + "/subscriptions/"
                + fixture.subscriptionId() + "/cancel",
                MAPPER.writeValueAsString(Map.of("atPeriodEnd", false)));
        assertEquals(200, repeat.statusCode(), repeat.body());
        assertEquals("CANCELED", dataOf(repeat.body()).get("status"));
    }

    @Test
    void renewsActiveSubscriptionAndExtendsPeriod() throws Exception {
        Fixture fixture = newSubscription();
        Map<String, Object> before = fixture.subscription();
        Instant oldEnd = Instant.parse((String) before.get("currentPeriodEnd"));

        HttpResponse<String> response = post(BASE + "/subscriptions/"
                + fixture.subscriptionId() + "/renew",
                MAPPER.writeValueAsString(Map.of(
                        "paymentReference", UUID.randomUUID().toString())));

        assertEquals(200, response.statusCode(), response.body());
        Map<String, Object> data = dataOf(response.body());
        assertEquals("ACTIVE", data.get("status"));
        Instant newStart = Instant.parse((String) data.get("currentPeriodStart"));
        assertTrue(Math.abs(Duration.between(oldEnd, newStart).toNanos()) <= 1_000);
        // 续费按创建时落库的计费周期重新推算，仍是自然月
        assertEquals(newStart.atZone(java.time.ZoneOffset.UTC).plusMonths(1).toInstant(),
                Instant.parse((String) data.get("currentPeriodEnd")));
    }

    @Test
    void overdueRenewalRealignsBillingAnchor() throws Exception {
        Fixture fixture = newSubscription();
        com.barezen.saas.subscription.subscription.SubscriptionEntity entity =
                subscriptionRepository.findById(java.util.UUID.fromString(fixture.subscriptionId()))
                        .orElseThrow();
        Instant past = Instant.now().minus(Duration.ofDays(5));
        entity.setCurrentPeriodStart(past.minus(Duration.ofDays(30)));
        entity.setCurrentPeriodEnd(past);
        entity.setBillingAnchorDay(31);
        subscriptionRepository.saveAndFlush(entity);

        HttpResponse<String> response = post(BASE + "/subscriptions/"
                        + fixture.subscriptionId() + "/renew",
                MAPPER.writeValueAsString(Map.of(
                        "paymentReference", UUID.randomUUID().toString())));

        assertEquals(200, response.statusCode(), response.body());
        com.barezen.saas.subscription.subscription.SubscriptionEntity renewed =
                subscriptionRepository.findById(java.util.UUID.fromString(fixture.subscriptionId()))
                        .orElseThrow();
        assertEquals(java.time.LocalDate.now(java.time.ZoneOffset.UTC).getDayOfMonth(),
                renewed.getBillingAnchorDay());
    }

    @Test
    void canceledSubscriptionCannotBeRenewed() throws Exception {
        Fixture fixture = newSubscription();
        assertEquals(200, post(BASE + "/subscriptions/" + fixture.subscriptionId() + "/cancel",
                MAPPER.writeValueAsString(Map.of("atPeriodEnd", false))).statusCode());

        HttpResponse<String> response = post(BASE + "/subscriptions/"
                + fixture.subscriptionId() + "/renew",
                MAPPER.writeValueAsString(Map.of(
                        "paymentReference", UUID.randomUUID().toString())));

        assertEquals(409, response.statusCode(), response.body());
    }

    @Test
    void resumingCanceledSubscriptionReturnsConflict() throws Exception {
        Fixture fixture = newSubscription();
        assertEquals(200, post(BASE + "/subscriptions/" + fixture.subscriptionId() + "/cancel",
                MAPPER.writeValueAsString(Map.of("atPeriodEnd", false))).statusCode());

        HttpResponse<String> response = post(BASE + "/subscriptions/"
                + fixture.subscriptionId() + "/resume", "");

        assertEquals(409, response.statusCode(), response.body());
        assertEquals("COMMON_CONFLICT", errorOf(response.body()).get("code"));
    }

    @Test
    void unknownSubscriptionReturnsNotFound() throws Exception {
        String missingId = UUID.randomUUID().toString();

        HttpResponse<String> byId = get(BASE + "/subscriptions/" + missingId);
        HttpResponse<String> cancel = post(BASE + "/subscriptions/" + missingId + "/cancel",
                MAPPER.writeValueAsString(Map.of("atPeriodEnd", true)));
        HttpResponse<String> resume = post(BASE + "/subscriptions/" + missingId + "/resume", "");

        assertEquals(404, byId.statusCode(), byId.body());
        assertEquals(404, cancel.statusCode(), cancel.body());
        assertEquals(404, resume.statusCode(), resume.body());
        assertEquals("COMMON_NOT_FOUND", errorOf(byId.body()).get("code"));
        assertEquals("COMMON_NOT_FOUND", errorOf(cancel.body()).get("code"));
        assertEquals("COMMON_NOT_FOUND", errorOf(resume.body()).get("code"));
    }

    private record Fixture(UUID tenantId,
                           String customerId,
                           String sessionId,
                           String subscriptionId,
                           Map<String, Object> subscription) {
    }

    @Test
    void listsCustomersByTenantWithPagination() throws Exception {
        UUID tenantId = UUID.randomUUID();
        createCustomer(tenantId, uniqueEmail(), "客户一");
        createCustomer(tenantId, uniqueEmail(), "客户二");
        createCustomer(tenantId, uniqueEmail(), "客户三");

        HttpResponse<String> first = get(BASE + "/tenants/" + tenantId
                + "/customers?page=0&size=2");
        assertEquals(200, first.statusCode(), first.body());
        assertEquals("3", first.headers().firstValue("X-Total-Count").orElse(null));
        assertEquals(2, dataListOf(first.body()).size());

        HttpResponse<String> second = get(BASE + "/tenants/" + tenantId
                + "/customers?page=1&size=2");
        assertEquals(1, dataListOf(second.body()).size());
    }

    @Test
    void updatesCustomerProfileAndStatus() throws Exception {
        UUID tenantId = UUID.randomUUID();
        String customerId = createCustomer(tenantId, uniqueEmail(), "原名");
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("name", "新名");
        body.put("externalRef", "ext-1");
        body.put("status", "DISABLED");

        HttpResponse<String> response = put(BASE + "/customers/" + customerId,
                MAPPER.writeValueAsString(body));

        assertEquals(200, response.statusCode(), response.body());
        Map<String, Object> data = dataOf(response.body());
        assertEquals("新名", data.get("name"));
        assertEquals("ext-1", data.get("externalRef"));
        assertEquals("DISABLED", data.get("status"));

        HttpResponse<String> fetched = get(BASE + "/customers/" + customerId);
        assertEquals("新名", dataOf(fetched.body()).get("name"));
    }

    @Test
    void invalidCustomerStatusReturnsInvalidArgument() throws Exception {
        UUID tenantId = UUID.randomUUID();
        String customerId = createCustomer(tenantId, uniqueEmail(), "状态客户");

        HttpResponse<String> response = put(BASE + "/customers/" + customerId,
                MAPPER.writeValueAsString(Map.of("name", "状态客户", "status", "PAUSED")));

        assertEquals(400, response.statusCode(), response.body());
        assertTrue(detailsOf(errorOf(response.body())).containsKey("status"));
    }

    @Test
    void updateUnknownCustomerReturnsNotFound() throws Exception {
        HttpResponse<String> response = put(BASE + "/customers/" + UUID.randomUUID(),
                MAPPER.writeValueAsString(Map.of("name", "缺失客户")));

        assertEquals(404, response.statusCode(), response.body());
    }

    @Test
    void disabledCustomerCannotCreateCheckoutSession() throws Exception {
        UUID tenantId = UUID.randomUUID();
        String customerId = createCustomer(tenantId, uniqueEmail(), "停用客户");
        assertEquals(200, put(BASE + "/customers/" + customerId,
                MAPPER.writeValueAsString(Map.of("name", "停用客户", "status", "DISABLED")))
                .statusCode());

        HttpResponse<String> response = post(BASE + "/checkout-sessions",
                checkoutBody(tenantId, customerId, UUID.randomUUID(), UUID.randomUUID(),
                        "https://example.com/success", "https://example.com/cancel"));

        assertEquals(409, response.statusCode(), response.body());
        assertEquals("COMMON_CONFLICT", errorOf(response.body()).get("code"));
    }

    @Test
    void disabledCustomerCannotCompleteOpenCheckoutSession() throws Exception {
        UUID tenantId = UUID.randomUUID();
        String customerId = createCustomer(tenantId, uniqueEmail(), "停用客户");
        String sessionId = createCheckoutSession(tenantId, customerId);
        assertEquals(200, put(BASE + "/customers/" + customerId,
                MAPPER.writeValueAsString(Map.of("name", "停用客户", "status", "DISABLED")))
                .statusCode());

        HttpResponse<String> response = post(BASE + "/checkout-sessions/" + sessionId
                + "/complete", completeBody(UUID.randomUUID().toString(), "MONTH", 1));

        assertEquals(409, response.statusCode(), response.body());
        assertEquals("COMMON_CONFLICT", errorOf(response.body()).get("code"));
    }

    @Test
    void disabledCustomerCannotRenewSubscription() throws Exception {
        Fixture fixture = newSubscription();
        assertEquals(200, put(BASE + "/customers/" + fixture.customerId(),
                MAPPER.writeValueAsString(Map.of("name", "停用客户", "status", "DISABLED")))
                .statusCode());

        HttpResponse<String> response = post(BASE + "/subscriptions/"
                        + fixture.subscriptionId() + "/renew",
                MAPPER.writeValueAsString(Map.of(
                        "paymentReference", UUID.randomUUID().toString())));

        assertEquals(409, response.statusCode(), response.body());
        assertEquals("COMMON_CONFLICT", errorOf(response.body()).get("code"));
    }

    @Test
    void disabledCustomerCannotPauseOrResumeSubscription() throws Exception {
        Fixture pausedFixture = newSubscription();
        assertEquals(200, post(BASE + "/subscriptions/"
                + pausedFixture.subscriptionId() + "/pause", "").statusCode());
        assertEquals(200, put(BASE + "/customers/" + pausedFixture.customerId(),
                MAPPER.writeValueAsString(Map.of("name", "停用客户", "status", "DISABLED")))
                .statusCode());
        assertEquals(409, post(BASE + "/subscriptions/"
                + pausedFixture.subscriptionId() + "/resume-pause", "").statusCode());

        Fixture scheduledFixture = newSubscription();
        assertEquals(200, post(BASE + "/subscriptions/"
                + scheduledFixture.subscriptionId() + "/cancel",
                MAPPER.writeValueAsString(Map.of("atPeriodEnd", true))).statusCode());
        assertEquals(200, put(BASE + "/customers/" + scheduledFixture.customerId(),
                MAPPER.writeValueAsString(Map.of("name", "停用客户", "status", "DISABLED")))
                .statusCode());
        assertEquals(409, post(BASE + "/subscriptions/"
                + scheduledFixture.subscriptionId() + "/resume", "").statusCode());
        assertEquals(409, post(BASE + "/subscriptions/"
                + scheduledFixture.subscriptionId() + "/pause", "").statusCode());
    }

    @Test
    void completingWithUnpaidIntentReturnsConflict() throws Exception {
        UUID tenantId = UUID.randomUUID();
        String customerId = createCustomer(tenantId, uniqueEmail(), "未支付");
        String sessionId = createCheckoutSession(tenantId, customerId);

        HttpResponse<String> response = post(BASE + "/checkout-sessions/" + sessionId
                + "/complete", completeBody(ClientStubs.PENDING_INTENT_ID.toString(),
                "MONTH", 1));

        assertEquals(409, response.statusCode(), response.body());
        assertEquals("COMMON_CONFLICT", errorOf(response.body()).get("code"));
    }

    @Test
    void completingWithConsumedIntentReturnsConflict() throws Exception {
        UUID tenantId = UUID.randomUUID();
        String customerId = createCustomer(tenantId, uniqueEmail(), "已占用");
        String sessionId = createCheckoutSession(tenantId, customerId);

        HttpResponse<String> response = post(BASE + "/checkout-sessions/" + sessionId
                + "/complete", completeBody(ClientStubs.CONSUMED_INTENT_ID.toString(),
                "MONTH", 1));

        assertEquals(409, response.statusCode(), response.body());
        assertEquals("COMMON_CONFLICT", errorOf(response.body()).get("code"));
    }

    @Test
    void trialCheckoutRetryReturnsSameSubscription() throws Exception {
        UUID tenantId = UUID.randomUUID();
        String customerId = createCustomer(tenantId, uniqueEmail(), "Trial Retry");
        String sessionId = createCheckoutSession(tenantId, customerId);
        String body = MAPPER.writeValueAsString(Map.of(
                "paymentReference", UUID.randomUUID().toString(),
                "billingInterval", "MONTH",
                "intervalCount", 1,
                "trial", true));

        HttpResponse<String> first = post(BASE + "/checkout-sessions/" + sessionId
                + "/complete", body);
        assertEquals(200, first.statusCode(), first.body());
        String subscriptionId = (String) dataOf(first.body()).get("id");

        HttpResponse<String> second = post(BASE + "/checkout-sessions/" + sessionId
                + "/complete", body);
        assertEquals(200, second.statusCode(), second.body());
        assertEquals(subscriptionId, dataOf(second.body()).get("id"));
    }

    @Test
    void checkoutPaymentReferenceCannotBeReusedForRenewal() throws Exception {
        UUID tenantId = UUID.randomUUID();
        String customerId = createCustomer(tenantId, uniqueEmail(), "结账引用");
        String sessionId = createCheckoutSession(tenantId, customerId);
        String reference = UUID.randomUUID().toString();

        HttpResponse<String> completed = post(BASE + "/checkout-sessions/" + sessionId
                + "/complete", completeBody(reference, "MONTH", 1));
        assertEquals(200, completed.statusCode(), completed.body());
        String subscriptionId = (String) dataOf(completed.body()).get("id");
        Instant end = Instant.parse((String) dataOf(completed.body()).get("currentPeriodEnd"));

        HttpResponse<String> renewed = post(BASE + "/subscriptions/" + subscriptionId + "/renew",
                MAPPER.writeValueAsString(Map.of("paymentReference", reference)));

        assertEquals(200, renewed.statusCode(), renewed.body());
        Instant renewedEnd = Instant.parse((String) dataOf(renewed.body()).get("currentPeriodEnd"));
        assertTrue(Math.abs(Duration.between(end, renewedEnd).toNanos()) <= 1_000,
                "同一支付引用续费必须保持原周期");
    }

    @Test
    void paymentReferenceCannotBeUsedByTwoSubscriptions() throws Exception {
        UUID tenantId = UUID.randomUUID();
        String customerId = createCustomer(tenantId, uniqueEmail(), "支付唯一占用");
        String reference = UUID.randomUUID().toString();

        String firstSession = createCheckoutSession(tenantId, customerId);
        HttpResponse<String> firstCompleted = post(BASE + "/checkout-sessions/"
                + firstSession + "/complete", completeBody(reference, "MONTH", 1));
        assertEquals(200, firstCompleted.statusCode(), firstCompleted.body());
        String firstSubscriptionId = (String) dataOf(firstCompleted.body()).get("id");

        String secondSession = createCheckoutSession(tenantId, customerId);
        HttpResponse<String> reused = post(BASE + "/checkout-sessions/"
                + secondSession + "/complete", completeBody(reference, "MONTH", 1));
        assertEquals(409, reused.statusCode(), reused.body());
        assertEquals("COMMON_CONFLICT", errorOf(reused.body()).get("code"));
        assertEquals("OPEN", dataOf(get(BASE + "/checkout-sessions/" + secondSession).body())
                .get("status"), "支付引用冲突时应回滚会话状态");

        String thirdSession = createCheckoutSession(tenantId, customerId);
        String secondReference = UUID.randomUUID().toString();
        HttpResponse<String> secondCompleted = post(BASE + "/checkout-sessions/"
                + thirdSession + "/complete", completeBody(secondReference, "MONTH", 1));
        assertEquals(200, secondCompleted.statusCode(), secondCompleted.body());
        String secondSubscriptionId = (String) dataOf(secondCompleted.body()).get("id");

        HttpResponse<String> renewedOther = post(BASE + "/subscriptions/"
                        + secondSubscriptionId + "/renew",
                MAPPER.writeValueAsString(Map.of("paymentReference", reference)));
        assertEquals(409, renewedOther.statusCode(), renewedOther.body());
        assertEquals("COMMON_CONFLICT", errorOf(renewedOther.body()).get("code"));

        HttpResponse<String> renewOwn = post(BASE + "/subscriptions/"
                        + firstSubscriptionId + "/renew",
                MAPPER.writeValueAsString(Map.of("paymentReference", reference)));
        assertEquals(200, renewOwn.statusCode(), renewOwn.body());
    }

    @Test
    void renewingWithSameReferenceIsIdempotent() throws Exception {
        Fixture fixture = newSubscription();
        String reference = UUID.randomUUID().toString();

        HttpResponse<String> first = post(BASE + "/subscriptions/"
                        + fixture.subscriptionId() + "/renew",
                MAPPER.writeValueAsString(Map.of("paymentReference", reference)));
        assertEquals(200, first.statusCode(), first.body());
        Instant firstEnd = Instant.parse((String) dataOf(first.body()).get("currentPeriodEnd"));

        HttpResponse<String> second = post(BASE + "/subscriptions/"
                        + fixture.subscriptionId() + "/renew",
                MAPPER.writeValueAsString(Map.of("paymentReference", reference)));
        assertEquals(200, second.statusCode(), second.body());
        Instant secondEnd = Instant.parse((String) dataOf(second.body()).get("currentPeriodEnd"));

        assertEquals(firstEnd.truncatedTo(java.time.temporal.ChronoUnit.MICROS), secondEnd);
    }

    @Test
    void renewingWithUnpaidIntentReturnsConflict() throws Exception {
        Fixture fixture = newSubscription();

        HttpResponse<String> response = post(BASE + "/subscriptions/"
                        + fixture.subscriptionId() + "/renew",
                MAPPER.writeValueAsString(Map.of("paymentReference",
                        ClientStubs.PENDING_INTENT_ID.toString())));

        assertEquals(409, response.statusCode(), response.body());
        assertEquals("COMMON_CONFLICT", errorOf(response.body()).get("code"));
    }

    @Test
    void renewingWithAmountMismatchReturnsConflict() throws Exception {
        Fixture fixture = newSubscription();

        HttpResponse<String> response = post(BASE + "/subscriptions/"
                        + fixture.subscriptionId() + "/renew",
                MAPPER.writeValueAsString(Map.of("paymentReference",
                        ClientStubs.WRONG_AMOUNT_INTENT_ID.toString())));

        assertEquals(409, response.statusCode(), response.body());
    }

    @Test
    void renewingWithNonUuidReferenceReturnsInvalidArgument() throws Exception {
        Fixture fixture = newSubscription();

        HttpResponse<String> response = post(BASE + "/subscriptions/"
                        + fixture.subscriptionId() + "/renew",
                MAPPER.writeValueAsString(Map.of("paymentReference", "renew_not_a_uuid")));

        assertEquals(400, response.statusCode(), response.body());
        assertEquals("COMMON_INVALID_ARGUMENT", errorOf(response.body()).get("code"));
    }

    @Test
    void openApiReturnsCustomerAndSubscriptionsForTenant() throws Exception {
        Fixture fixture = newSubscription();

        HttpResponse<String> customer = getWithTenant(
                "/internal-api/v1/open/customers/" + fixture.customerId(), fixture.tenantId());
        HttpResponse<String> subscriptions = getWithTenant(
                "/internal-api/v1/open/subscriptions?customerId=" + fixture.customerId(),
                fixture.tenantId());
        HttpResponse<String> otherTenant = getWithTenant(
                "/internal-api/v1/open/customers/" + fixture.customerId(), UUID.randomUUID());

        assertEquals(200, customer.statusCode(), customer.body());
        assertEquals(fixture.customerId(), dataOf(customer.body()).get("id"));
        assertEquals(200, subscriptions.statusCode(), subscriptions.body());
        assertEquals("1", subscriptions.headers().firstValue("X-Total-Count").orElse(null));
        assertEquals("20", subscriptions.headers().firstValue("X-Page-Size").orElse(null));
        assertEquals(fixture.subscriptionId(),
                dataListOf(subscriptions.body()).get(0).get("id"));
        assertEquals(404, otherTenant.statusCode(), otherTenant.body());
    }

    @Test
    void openApiCreatesCustomerScopedToKeyTenant() throws Exception {
        UUID tenantId = UUID.randomUUID();
        String email = uniqueEmail();
        String body = MAPPER.writeValueAsString(Map.of(
                "tenantId", UUID.randomUUID().toString(),
                "email", email,
                "name", "Open API Customer",
                "externalRef", "crm-open-1"));

        HttpResponse<String> created = postWithTenant(
                "/internal-api/v1/open/customers", tenantId, body);

        assertEquals(200, created.statusCode(), created.body());
        Map<String, Object> data = dataOf(created.body());
        assertEquals(tenantId.toString(), data.get("tenantId"));
        assertEquals(email, data.get("email"));
        assertEquals("crm-open-1", data.get("externalRef"));

        HttpResponse<String> duplicate = postWithTenant(
                "/internal-api/v1/open/customers", tenantId, body);
        assertEquals(409, duplicate.statusCode(), duplicate.body());

        HttpResponse<String> otherTenant = getWithTenant(
                "/internal-api/v1/open/customers/" + data.get("id"), UUID.randomUUID());
        assertEquals(404, otherTenant.statusCode(), otherTenant.body());
    }

    @Test
    void openApiCreatesCheckoutSessionScopedToKeyTenant() throws Exception {
        UUID tenantId = UUID.randomUUID();
        UUID customerId = UUID.fromString(
                createCustomer(tenantId, uniqueEmail(), "Open Checkout Customer"));
        UUID planId = UUID.randomUUID();
        UUID priceId = UUID.randomUUID();
        String body = MAPPER.writeValueAsString(Map.of(
                "tenantId", UUID.randomUUID().toString(),
                "customerId", customerId.toString(),
                "planId", planId.toString(),
                "priceId", priceId.toString(),
                "successUrl", "https://example.com/success",
                "cancelUrl", "https://example.com/cancel"));

        HttpResponse<String> created = postWithTenant(
                "/internal-api/v1/open/checkout/sessions", tenantId, body);

        assertEquals(200, created.statusCode(), created.body());
        Map<String, Object> data = dataOf(created.body());
        assertEquals(tenantId.toString(), data.get("tenantId"));
        assertEquals(customerId.toString(), data.get("customerId"));
        assertEquals("OPEN", data.get("status"));

        HttpResponse<String> otherTenant = postWithTenant(
                "/internal-api/v1/open/checkout/sessions", UUID.randomUUID(), body);
        assertEquals(404, otherTenant.statusCode(), otherTenant.body());
    }

    @Test
    void tenantStatsReportCustomersAndSubscriptions() throws Exception {
        Fixture fixture = newSubscription();

        HttpResponse<String> response = get(
                "/internal-api/v1/subscriptions/tenants/" + fixture.tenantId() + "/stats");

        assertEquals(200, response.statusCode(), response.body());
        Map<String, Object> data = dataOf(response.body());
        assertEquals(1L, ((Number) data.get("customers")).longValue());
        assertEquals(1L, ((Number) data.get("activeCustomers")).longValue());
        assertEquals(1L, ((Number) data.get("subscriptions")).longValue());
        assertEquals(1L, ((Number) data.get("activeSubscriptions")).longValue());
    }

    private HttpResponse<String> postWithTenant(String path, UUID tenantId, String body)
            throws Exception {
        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create("http://127.0.0.1:" + serverPort + path))
                .timeout(Duration.ofSeconds(10))
                .header("Content-Type", "application/json")
                .header("X-BareZen-Tenant-Id", tenantId.toString())
                .POST(HttpRequest.BodyPublishers.ofString(body))
                .build();
        return httpClient.send(request, HttpResponse.BodyHandlers.ofString());
    }

    private HttpResponse<String> getWithTenant(String path, UUID tenantId) throws Exception {
        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create("http://127.0.0.1:" + serverPort + path))
                .header("X-BareZen-Tenant-Id", tenantId.toString())
                .GET()
                .build();
        return httpClient.send(request, HttpResponse.BodyHandlers.ofString());
    }

    private Fixture newSubscription() throws Exception {
        UUID tenantId = UUID.randomUUID();
        String customerId = createCustomer(tenantId, uniqueEmail(), "Subscription Customer");
        String sessionId = createCheckoutSession(tenantId, customerId);

        HttpResponse<String> completed = post(BASE + "/checkout-sessions/" + sessionId + "/complete",
                completeBody(UUID.randomUUID().toString(), "MONTH", 1));
        assertEquals(200, completed.statusCode(), completed.body());
        Map<String, Object> subscription = dataOf(completed.body());
        return new Fixture(tenantId, customerId, sessionId,
                (String) subscription.get("id"), subscription);
    }

    private String createCustomer(UUID tenantId, String email, String name) throws Exception {
        HttpResponse<String> response = post(BASE + "/customers",
                customerBody(tenantId, email, name, null));
        assertEquals(200, response.statusCode(), response.body());
        return (String) dataOf(response.body()).get("id");
    }

    private String createCheckoutSession(UUID tenantId, String customerId) throws Exception {
        HttpResponse<String> response = post(BASE + "/checkout-sessions",
                checkoutBody(tenantId, customerId, UUID.randomUUID(), UUID.randomUUID(),
                        "https://example.com/success", "https://example.com/cancel"));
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

    private HttpResponse<String> put(String path, String body) throws Exception {
        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create("http://127.0.0.1:" + serverPort + path))
                .timeout(Duration.ofSeconds(10))
                .header("Content-Type", "application/json")
                .PUT(HttpRequest.BodyPublishers.ofString(body))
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

    private static String uniqueEmail() {
        return "user-" + UUID.randomUUID().toString().replace("-", "").substring(0, 12)
                + "@example.com";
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

    private static String checkoutBody(UUID tenantId, String customerId, UUID planId, UUID priceId,
                                       String successUrl, String cancelUrl) throws Exception {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("tenantId", tenantId.toString());
        body.put("customerId", customerId);
        body.put("planId", planId.toString());
        body.put("priceId", priceId.toString());
        if (successUrl != null) {
            body.put("successUrl", successUrl);
        }
        if (cancelUrl != null) {
            body.put("cancelUrl", cancelUrl);
        }
        return MAPPER.writeValueAsString(body);
    }

    private static String completeBody(String paymentReference, String billingInterval,
                                       int intervalCount) throws Exception {
        return MAPPER.writeValueAsString(Map.of(
                "paymentReference", paymentReference,
                "billingInterval", billingInterval,
                "intervalCount", intervalCount));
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
        assertNotNull(details, "错误缺少 details: " + error);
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

    @TestConfiguration
    static class ClientStubs {

        static final java.util.UUID PENDING_INTENT_ID =
                java.util.UUID.fromString("00000000-0000-0000-0000-00000000a001");
        static final java.util.UUID WRONG_AMOUNT_INTENT_ID =
                java.util.UUID.fromString("00000000-0000-0000-0000-00000000a002");
        static final java.util.UUID CONSUMED_INTENT_ID =
                java.util.UUID.fromString("00000000-0000-0000-0000-00000000a003");

        @Bean
        @Primary
        PaymentClient paymentClient() {
            PaymentClient client = org.mockito.Mockito.mock(PaymentClient.class);
            org.mockito.Mockito.when(client.findById(org.mockito.ArgumentMatchers.any(
                            java.util.UUID.class)))
                    .thenAnswer(invocation -> {
                        java.util.UUID id = invocation.getArgument(0);
                        if (PENDING_INTENT_ID.equals(id)) {
                            return java.util.Optional.of(intent(id, "REQUIRES_CONFIRMATION", 9900));
                        }
                        if (WRONG_AMOUNT_INTENT_ID.equals(id)) {
                            return java.util.Optional.of(intent(id, "SUCCEEDED", 100));
                        }
                        if (CONSUMED_INTENT_ID.equals(id)) {
                            return java.util.Optional.of(intent(id, "SUCCEEDED", 9900,
                                    java.util.UUID.randomUUID()));
                        }
                        return java.util.Optional.of(intent(id, "SUCCEEDED", 9900));
                    });
            return client;
        }

        @Bean
        @Primary
        CatalogClient catalogClient() {
            return (tenantId, planId, priceId) -> new CatalogCheckoutDetail(
                    java.util.UUID.randomUUID(), "产品", planId, "套餐", "MONTH", 1,
                    priceId, 9900, "CNY", true);
        }

        private static PaymentIntent intent(java.util.UUID id, String status, long amount) {
            return intent(id, status, amount, null);
        }

        private static PaymentIntent intent(java.util.UUID id, String status, long amount,
                                            java.util.UUID subscriptionId) {
            return new PaymentIntent(id, null, null, subscriptionId, amount, "CNY", status,
                    "manual", null, null, null, null);
        }
    }
}
