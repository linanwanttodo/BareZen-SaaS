package com.barezen.saas.identity.rbac;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

/**
 * 登录锁定窗口、锁定时长与审计字段。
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

    @Test
    void recordsIpAndUserAgentFromRequest() {
        service.record("user@example.com", null, true, null,
                "203.0.113.7", "Mozilla/5.0 (X11; Linux x86_64)");

        LoginRecordEntity saved = captureSaved();
        assertEquals("203.0.113.7", saved.getIpAddress());
        assertEquals("Mozilla/5.0 (X11; Linux x86_64)", saved.getUserAgent());
        assertTrue(saved.isSuccess());
    }

    @Test
    void recordWithoutRequestMetadataDoesNotThrow() {
        assertDoesNotThrow(() -> service.record(
                "user@example.com", null, false, LoginGuardService.REASON_BAD_CREDENTIALS,
                null, null));

        LoginRecordEntity saved = captureSaved();
        assertNull(saved.getIpAddress());
        assertNull(saved.getUserAgent());
    }

    @Test
    void truncatesOverlongIpAddressAndUserAgent() {
        String longIp = "2001:db8:" + "a".repeat(80);
        String longUserAgent = "Mozilla/5.0 " + "x".repeat(400);

        service.record("user@example.com", null, true, null, longIp, longUserAgent);

        LoginRecordEntity saved = captureSaved();
        assertEquals(LoginGuardService.IP_ADDRESS_MAX_LENGTH, saved.getIpAddress().length());
        assertEquals(longIp.substring(0, LoginGuardService.IP_ADDRESS_MAX_LENGTH),
                saved.getIpAddress());
        assertEquals(LoginGuardService.USER_AGENT_MAX_LENGTH, saved.getUserAgent().length());
        assertEquals(longUserAgent.substring(0, LoginGuardService.USER_AGENT_MAX_LENGTH),
                saved.getUserAgent());
    }

    private LoginRecordEntity captureSaved() {
        ArgumentCaptor<LoginRecordEntity> captor =
                ArgumentCaptor.forClass(LoginRecordEntity.class);
        verify(repository).save(captor.capture());
        return captor.getValue();
    }
}
