package com.barezen.saas.payment;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.barezen.saas.common.core.error.BareZenException;
import com.barezen.saas.common.core.error.CommonErrorCode;
import com.barezen.saas.payment.intent.PaymentIntentEntity;
import com.barezen.saas.payment.intent.PaymentIntentRepository;
import com.barezen.saas.payment.intent.PaymentIntentStatus;
import com.barezen.saas.payment.refund.RefundRepository;
import com.barezen.saas.payment.refund.RefundStatus;
import com.barezen.saas.payment.service.RefundStateService;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

/**
 * 退款额度预占在真实 PostgreSQL 上的并发约束。
 *
 * <p>多个请求同时针对同一笔支付发起退款时，依靠支付意图行锁串行化预占，
 * 累计金额不能超过支付金额；相同幂等键并发预占只能生成一条退款记录。
 * 无 Docker 环境自动跳过。</p>
 */
@Testcontainers(disabledWithoutDocker = true)
@SpringBootTest(
        webEnvironment = SpringBootTest.WebEnvironment.NONE,
        properties = {
                "spring.profiles.active=dev",
                "spring.cloud.nacos.discovery.enabled=false",
                "spring.cloud.nacos.config.enabled=false",
                "spring.config.import=",
                "spring.flyway.enabled=true",
                "spring.flyway.locations=classpath:db/migration",
                "spring.jpa.hibernate.ddl-auto=none",
                "spring.jpa.open-in-view=false",
                "spring.datasource.driver-class-name=org.postgresql.Driver",
                "spring.datasource.hikari.maximum-pool-size=10",
                "spring.rabbitmq.listener.simple.auto-startup=false",
                "management.health.rabbit.enabled=false",
                "management.endpoint.health.group.readiness.include=readinessState,db",
                "barezen.payment.events-enabled=false",
                "barezen.security.trust-incoming-trace-parent=false",
                "barezen.payments.stripe.webhook-secret=whsec_test_local"
        })
class RefundReservationConcurrencyIT {

    @Container
    static final PostgreSQLContainer POSTGRES =
            new PostgreSQLContainer(DockerImageName.parse("postgres:16-alpine"))
                    .withDatabaseName("barezen_payment_concurrency")
                    .withUsername("barezen")
                    .withPassword(UUID.randomUUID().toString());

    @DynamicPropertySource
    static void datasource(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
    }

    @Autowired
    private RefundStateService refundStateService;

    @Autowired
    private PaymentIntentRepository intentRepository;

    @Autowired
    private RefundRepository refundRepository;

    private record Outcome(boolean success, UUID refundId, boolean replayed, String errorCode) {
    }

    @Test
    void concurrentReservationsCannotExceedPaidAmount() throws Exception {
        PaymentIntentEntity intent = saveSucceededIntent(1000);

        List<Outcome> outcomes = runConcurrently(5, index -> {
            try {
                RefundStateService.Reservation reservation = refundStateService.reserve(
                        intent.getId(), 400, "并发退款", "refund-" + index);
                return new Outcome(true, reservation.refund().getId(),
                        reservation.replayed(), null);
            } catch (BareZenException exception) {
                return new Outcome(false, null, false, exception.errorCode().code());
            }
        });

        long successes = outcomes.stream().filter(Outcome::success).count();
        long rejections = outcomes.stream()
                .filter(outcome -> !outcome.success())
                .filter(outcome -> CommonErrorCode.INVALID_ARGUMENT.code().equals(outcome.errorCode()))
                .count();
        assertEquals(2, successes, "1000 元支付最多只能同时预占两笔 400 元退款");
        assertEquals(3, rejections, "超出可退金额的请求应返回参数错误");

        long reserved = refundRepository.sumAmountByPaymentIntentIdAndStatusIn(
                intent.getId(), List.of(RefundStatus.SUCCEEDED, RefundStatus.PENDING,
                        RefundStatus.UNKNOWN));
        assertEquals(800, reserved, "预占总额不得超过支付金额");
        assertEquals(2, refundRepository.findAll().stream()
                .filter(refund -> intent.getId().equals(refund.getPaymentIntentId()))
                .count(), "只能落库两笔退款记录");
    }

    @Test
    void concurrentReservationsWithSameIdempotencyKeyCreateOneRefund() throws Exception {
        PaymentIntentEntity intent = saveSucceededIntent(1000);

        List<Outcome> outcomes = runConcurrently(5, index -> {
            try {
                RefundStateService.Reservation reservation = refundStateService.reserve(
                        intent.getId(), 400, "幂等并发退款", "same-key");
                return new Outcome(true, reservation.refund().getId(),
                        reservation.replayed(), null);
            } catch (BareZenException exception) {
                return new Outcome(false, null, false, exception.errorCode().code());
            }
        });

        assertTrue(outcomes.stream().allMatch(Outcome::success), "相同幂等键的并发请求都应成功");
        assertEquals(1, outcomes.stream().map(Outcome::refundId).distinct().count(),
                "相同幂等键只能对应一条退款记录");
        long firstHandled = outcomes.stream().filter(outcome -> !outcome.replayed()).count();
        assertEquals(1, firstHandled, "只有一个请求是首次预占，其余为重放");
        assertEquals(1, refundRepository.findAll().stream()
                .filter(refund -> intent.getId().equals(refund.getPaymentIntentId()))
                .count(), "相同幂等键只能落库一条记录");
    }

    private PaymentIntentEntity saveSucceededIntent(long amount) {
        Instant now = Instant.now();
        PaymentIntentEntity intent = new PaymentIntentEntity();
        intent.setId(UUID.randomUUID());
        intent.setTenantId(UUID.randomUUID());
        intent.setCustomerId(UUID.randomUUID());
        intent.setAmount(amount);
        intent.setCurrency("CNY");
        intent.setStatus(PaymentIntentStatus.SUCCEEDED);
        intent.setProvider("manual");
        intent.setIdempotencyKey("intent-" + UUID.randomUUID());
        intent.setCreatedAt(now);
        intent.setUpdatedAt(now);
        return intentRepository.saveAndFlush(intent);
    }

    private interface TaskFactory {
        Outcome run(int index) throws Exception;
    }

    private List<Outcome> runConcurrently(int threads, TaskFactory factory) throws Exception {
        ExecutorService executor = Executors.newFixedThreadPool(threads);
        CountDownLatch ready = new CountDownLatch(threads);
        CountDownLatch start = new CountDownLatch(1);
        try {
            List<Future<Outcome>> futures = new ArrayList<>();
            for (int index = 0; index < threads; index++) {
                int current = index;
                Callable<Outcome> task = () -> {
                    ready.countDown();
                    start.await(10, TimeUnit.SECONDS);
                    return factory.run(current);
                };
                futures.add(executor.submit(task));
            }
            assertTrue(ready.await(10, TimeUnit.SECONDS), "并发线程未就绪");
            start.countDown();
            List<Outcome> outcomes = new ArrayList<>();
            for (Future<Outcome> future : futures) {
                outcomes.add(future.get(30, TimeUnit.SECONDS));
            }
            return outcomes;
        } finally {
            executor.shutdownNow();
        }
    }
}
