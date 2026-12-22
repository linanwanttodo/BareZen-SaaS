package com.barezen.saas.billing;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.barezen.saas.billing.service.BillingService;
import com.barezen.saas.billing.web.AddInvoiceLineRequest;
import com.barezen.saas.billing.web.CreateInvoiceRequest;
import com.barezen.saas.billing.web.InvoiceView;
import com.barezen.saas.common.core.error.BareZenException;
import com.barezen.saas.common.core.error.CommonErrorCode;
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
 * 账单定稿与编号分配在真实 PostgreSQL 上的并发约束。
 *
 * <p>H2 下的并发测试不能代表 PostgreSQL 的行锁与唯一约束行为；这里用容器数据库
 * 执行完整 Flyway 迁移，验证已预置期间的计数器行锁、未预置期间的
 * REQUIRES_NEW 初始化冲突，以及同一账单并发定稿只成功一次。无 Docker 自动跳过。</p>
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
                "management.server.port=0",
                "barezen.billing.events-enabled=false",
                "barezen.security.trust-incoming-trace-parent=false"
        })
class BillingFinalizeConcurrencyIT {

    @Container
    static final PostgreSQLContainer POSTGRES =
            new PostgreSQLContainer(DockerImageName.parse("postgres:16-alpine"))
                    .withDatabaseName("barezen_billing_concurrency")
                    .withUsername("barezen")
                    .withPassword(UUID.randomUUID().toString());

    @DynamicPropertySource
    static void datasource(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
    }

    @Autowired
    private BillingService billingService;

    private record Outcome(boolean success, String number, String errorCode) {
    }

    @Test
    void concurrentFinalizeOnSeededPeriodAllocatesUniqueNumbers() throws Exception {
        List<UUID> invoiceIds = createDraftInvoices("2037-07-01T00:00:00Z",
                "2037-08-01T00:00:00Z", "2037-07-15T00:00:00Z", 5);

        List<Outcome> outcomes = runConcurrently(invoiceIds, invoiceId -> {
            try {
                InvoiceView invoice = billingService.finalizeInvoice(invoiceId);
                return new Outcome(true, invoice.number(), null);
            } catch (BareZenException exception) {
                return new Outcome(false, null, exception.errorCode().code());
            }
        });

        assertTrue(outcomes.stream().allMatch(Outcome::success), "并发定稿都应成功");
        assertUniqueContiguousNumbers(outcomes, "203707", 5);
    }

    @Test
    void concurrentFinalizeOnNewPeriodCreatesCounterOnce() throws Exception {
        List<UUID> invoiceIds = createDraftInvoices("2041-03-01T00:00:00Z",
                "2041-04-01T00:00:00Z", "2041-03-15T00:00:00Z", 5);

        List<Outcome> outcomes = runConcurrently(invoiceIds, invoiceId -> {
            try {
                InvoiceView invoice = billingService.finalizeInvoice(invoiceId);
                return new Outcome(true, invoice.number(), null);
            } catch (BareZenException exception) {
                return new Outcome(false, null, exception.errorCode().code());
            }
        });

        assertTrue(outcomes.stream().allMatch(Outcome::success),
                "未预置期间的并发定稿都应成功，计数器初始化冲突应被吸收");
        assertUniqueContiguousNumbers(outcomes, "204103", 5);
    }

    @Test
    void concurrentFinalizeSameInvoiceOnlyOneSucceeds() throws Exception {
        List<UUID> invoiceIds = createDraftInvoices("2038-05-01T00:00:00Z",
                "2038-06-01T00:00:00Z", "2038-05-15T00:00:00Z", 1);
        UUID invoiceId = invoiceIds.get(0);
        List<UUID> targets = List.of(invoiceId, invoiceId);

        List<Outcome> outcomes = runConcurrently(targets, target -> {
            try {
                InvoiceView invoice = billingService.finalizeInvoice(target);
                return new Outcome(true, invoice.number(), null);
            } catch (BareZenException exception) {
                return new Outcome(false, null, exception.errorCode().code());
            }
        });

        long successes = outcomes.stream().filter(Outcome::success).count();
        long conflicts = outcomes.stream()
                .filter(outcome -> CommonErrorCode.CONFLICT.code().equals(outcome.errorCode()))
                .count();
        assertEquals(1, successes, "同一账单并发定稿只能成功一次");
        assertEquals(1, conflicts, "后到的定稿请求应返回状态冲突");

        InvoiceView finalized = billingService.findInvoiceById(invoiceId);
        assertEquals("OPEN", finalized.status());
        assertTrue(finalized.number().matches("^INV-203805-\\d{6}$"),
                "定稿后的账单编号格式不正确: " + finalized.number());
    }

    private List<UUID> createDraftInvoices(String periodStart, String periodEnd, String dueAt,
                                           int count) {
        List<UUID> invoiceIds = new ArrayList<>();
        for (int index = 0; index < count; index++) {
            InvoiceView created = billingService.createInvoice(new CreateInvoiceRequest(
                    UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), "CNY",
                    Instant.parse(periodStart), Instant.parse(periodEnd), Instant.parse(dueAt)));
            billingService.addLine(created.id(),
                    new AddInvoiceLineRequest("并发定稿", 1, 1000L));
            invoiceIds.add(created.id());
        }
        return invoiceIds;
    }

    private static void assertUniqueContiguousNumbers(List<Outcome> outcomes, String period,
                                                      int expectedCount) {
        List<String> numbers = outcomes.stream().map(Outcome::number).sorted().toList();
        assertEquals(expectedCount, numbers.stream().distinct().count(),
                "并发定稿必须生成互不重复的账单编号");
        for (String number : numbers) {
            assertTrue(number.matches("^INV-" + period + "-\\d{6}$"),
                    "账单编号格式不正确: " + number);
        }
        long first = Long.parseLong(numbers.get(0).substring(numbers.get(0).lastIndexOf('-') + 1));
        long last = Long.parseLong(numbers.get(numbers.size() - 1)
                .substring(numbers.get(numbers.size() - 1).lastIndexOf('-') + 1));
        assertEquals(expectedCount - 1L, last - first, "编号序号应连续且无跳号: " + numbers);
    }

    private interface TaskFactory {
        Outcome run(UUID invoiceId) throws Exception;
    }

    private List<Outcome> runConcurrently(List<UUID> targets, TaskFactory factory)
            throws Exception {
        int threads = targets.size();
        ExecutorService executor = Executors.newFixedThreadPool(threads);
        CountDownLatch ready = new CountDownLatch(threads);
        CountDownLatch start = new CountDownLatch(1);
        try {
            List<Future<Outcome>> futures = new ArrayList<>();
            for (UUID target : targets) {
                Callable<Outcome> task = () -> {
                    ready.countDown();
                    start.await(10, TimeUnit.SECONDS);
                    return factory.run(target);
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
