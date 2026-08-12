package com.barezen.saas.identity.auth;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.barezen.saas.common.core.error.BareZenException;
import com.barezen.saas.identity.user.UserService;
import com.barezen.saas.identity.web.CreateUserRequest;
import com.barezen.saas.identity.web.UserView;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

/**
 * 刷新令牌并发消费：同一令牌被并发刷新时只能有一个请求成功轮换，
 * 其余必须按未认证拒绝，避免一份刷新令牌换出多份会话。
 */
@SpringBootTest(properties = {
        "spring.profiles.active=dev",
        "spring.cloud.nacos.discovery.enabled=false",
        "spring.cloud.nacos.config.enabled=false",
        "spring.config.import=",
        "spring.flyway.enabled=false",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.jpa.open-in-view=false",
        "spring.datasource.url=jdbc:h2:mem:identityrefresh;MODE=PostgreSQL;DB_CLOSE_DELAY=-1",
        "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "management.server.port=0",
        "barezen.security.trust-incoming-trace-parent=false",
                "barezen.identity.jwt-secret=test-identity-jwt-secret-0123456789abcdef"
})
class RefreshTokenConcurrencyTest {

    @Autowired
    private UserService userService;

    @Autowired
    private RefreshTokenService refreshTokenService;

    @Test
    void concurrentConsumeAllowsExactlyOneWinner() throws Exception {
        UserView user = userService.createUser(new CreateUserRequest(
                "refresh-race-" + UUID.randomUUID() + "@example.com",
                "Password1", "并发测试"));
        IssuedRefreshToken issued = refreshTokenService.issue(user.id());

        int contenders = 8;
        ExecutorService pool = Executors.newFixedThreadPool(contenders);
        CountDownLatch start = new CountDownLatch(1);
        CountDownLatch done = new CountDownLatch(contenders);
        AtomicInteger success = new AtomicInteger();
        AtomicInteger unauthorized = new AtomicInteger();
        List<Throwable> unexpected = new ArrayList<>();

        for (int i = 0; i < contenders; i++) {
            pool.submit(() -> {
                try {
                    start.await();
                    refreshTokenService.consume(issued.token());
                    success.incrementAndGet();
                } catch (BareZenException exception) {
                    unauthorized.incrementAndGet();
                } catch (Throwable throwable) {
                    synchronized (unexpected) {
                        unexpected.add(throwable);
                    }
                } finally {
                    done.countDown();
                }
            });
        }
        start.countDown();
        done.await(30, TimeUnit.SECONDS);
        pool.shutdownNow();

        assertEquals(List.of(), unexpected);
        assertEquals(1, success.get(), "同一刷新令牌并发消费只允许一个成功");
        assertEquals(contenders - 1, unauthorized.get());
        assertThrows(BareZenException.class,
                () -> refreshTokenService.consume(issued.token()));
    }
}
