package com.barezen.saas.identity.rbac;

import com.barezen.saas.common.core.error.BareZenException;
import com.barezen.saas.common.core.error.CommonErrorCode;
import java.util.List;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * 登录记录与失败锁定。
 *
 * <p>每次登录尝试都落一条记录；同一邮箱在窗口内失败达到上限后锁定，
 * 锁定期间拒绝登录，窗口过后自动解除。锁定判定按邮箱而不是用户 ID，
 * 未注册邮箱同样计数，避免用户名枚举。</p>
 */
@Service
public class LoginGuardService {

    public static final String REASON_BAD_CREDENTIALS = "BAD_CREDENTIALS";
    public static final String REASON_LOCKED = "LOCKED";
    public static final String REASON_DISABLED = "DISABLED";

    private static final int DEFAULT_MAX_FAILURES = 5;
    private static final Duration DEFAULT_WINDOW = Duration.ofMinutes(10);
    private static final Duration DEFAULT_LOCK_DURATION = Duration.ofMinutes(15);

    // 与 login_records 中 ip_address varchar(64)、user_agent varchar(300) 对齐
    static final int IP_ADDRESS_MAX_LENGTH = 64;
    static final int USER_AGENT_MAX_LENGTH = 300;

    private final LoginRecordRepository loginRecordRepository;
    private final int maxFailures;
    private final Duration window;
    private final Duration lockDuration;

    public LoginGuardService(LoginRecordRepository loginRecordRepository,
                             @Value("${barezen.identity.login-guard.max-failures:5}")
                             int maxFailures,
                             @Value("${barezen.identity.login-guard.window-seconds:600}")
                             long windowSeconds,
                             @Value("${barezen.identity.login-guard.lock-seconds:900}")
                             long lockSeconds) {
        this.loginRecordRepository = loginRecordRepository;
        this.maxFailures = maxFailures <= 0 ? DEFAULT_MAX_FAILURES : maxFailures;
        this.window = windowSeconds <= 0 ? DEFAULT_WINDOW : Duration.ofSeconds(windowSeconds);
        this.lockDuration = lockSeconds <= 0
                ? DEFAULT_LOCK_DURATION : Duration.ofSeconds(lockSeconds);
    }

    /**
     * 登录前检查锁定状态。锁定中返回剩余秒数，未锁定返回空。
     */
    @Transactional(readOnly = true)
    public java.util.Optional<Long> lockedSecondsRemaining(String email) {
        Instant since = Instant.now().minus(window);
        String normalized = normalizeEmail(email);
        long failures = loginRecordRepository.countFailuresByEmailSince(normalized, since);
        if (failures < maxFailures) {
            return java.util.Optional.empty();
        }
        Instant now = Instant.now();
        Instant lockedUntil = loginRecordRepository
                .findFirstByEmailAndSuccessFalseOrderByCreatedAtDesc(normalized)
                .map(record -> record.getCreatedAt().plus(lockDuration))
                .orElse(now.plus(lockDuration));
        if (!lockedUntil.isAfter(now)) {
            return java.util.Optional.empty();
        }
        return java.util.Optional.of(Duration.between(now, lockedUntil).getSeconds() + 1);
    }

    /**
     * 记录一次登录尝试。独立事务提交，主事务回滚不影响记录。
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void record(String email, UUID userId, boolean success, String failureReason,
                       String ipAddress, String userAgent) {
        LoginRecordEntity record = new LoginRecordEntity();
        record.setId(UUID.randomUUID());
        record.setUserId(userId);
        record.setEmail(normalizeEmail(email));
        record.setSuccess(success);
        record.setFailureReason(failureReason);
        record.setIpAddress(truncate(ipAddress, IP_ADDRESS_MAX_LENGTH));
        record.setUserAgent(truncate(userAgent, USER_AGENT_MAX_LENGTH));
        record.setCreatedAt(Instant.now());
        loginRecordRepository.save(record);
    }

    /**
     * 按用户查询最近登录记录。
     */
    @Transactional(readOnly = true)
    public List<LoginRecordEntity> recentOfUser(UUID userId) {
        return loginRecordRepository.findByUserIdOrderByCreatedAtDesc(
                userId, Instant.now().minus(Duration.ofDays(30)));
    }

    /**
     * 触发锁定异常，文案不区分锁定与密码错误，避免泄露账号状态。
     */
    public static BareZenException locked() {
        return new BareZenException(CommonErrorCode.UNAUTHORIZED,
                "登录尝试过多，请稍后再试", Map.of("email", "登录尝试过多"));
    }

    private static String truncate(String value, int limit) {
        if (value == null) {
            return null;
        }
        return value.length() <= limit ? value : value.substring(0, limit);
    }

    private static String normalizeEmail(String email) {
        return email == null ? "" : email.trim().toLowerCase(java.util.Locale.ROOT);
    }
}
