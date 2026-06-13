package com.barezen.saas.identity.rbac;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/**
 * 登录锁定窗口与锁定时长。
 */
class LoginGuardServiceTest {

    private final LoginRecordRepository repository = mock(LoginRecordRepository.class);
    private final LoginGuardService service = new LoginGuardService(repository, 5, 600, 900);

    @Test
    void allowsWhenFailuresBelowThreshold() {
        when(repository.countFailuresByEmailSince(eq("user@example.com"), any()))
                .thenReturn(4L);

        assertTrue(service.lockedSecondsRemaining("user@example.com").isEmpty());
    }

    @Test
    void locksForConfiguredDurationFromLastFailure() {
        Instant lastFailure = Instant.now().minusSeconds(300);
        LoginRecordEntity record = new LoginRecordEntity();
        record.setCreatedAt(lastFailure);
        when(repository.countFailuresByEmailSince(eq("user@example.com"), any()))
                .thenReturn(5L);
        when(repository.findFirstByEmailAndSuccessFalseOrderByCreatedAtDesc("user@example.com"))
                .thenReturn(Optional.of(record));

        Optional<Long> remaining = service.lockedSecondsRemaining("user@example.com");

        assertTrue(remaining.isPresent());
        assertTrue(remaining.get() > 500 && remaining.get() <= 601,
                "剩余锁定秒数应接近 600，实际 " + remaining.get());
    }

    @Test
    void allowsAfterLockDurationExpired() {
        LoginRecordEntity record = new LoginRecordEntity();
        record.setCreatedAt(Instant.now().minusSeconds(1200));
        when(repository.countFailuresByEmailSince(eq("user@example.com"), any()))
                .thenReturn(5L);
        when(repository.findFirstByEmailAndSuccessFalseOrderByCreatedAtDesc("user@example.com"))
                .thenReturn(Optional.of(record));

        assertTrue(service.lockedSecondsRemaining("user@example.com").isEmpty());
    }
}
