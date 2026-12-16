package com.barezen.saas.identity.auth;

import com.barezen.saas.common.core.error.BareZenException;
import com.barezen.saas.common.core.error.CommonErrorCode;
import com.barezen.saas.identity.user.UserEntity;
import com.barezen.saas.identity.user.UserRepository;
import com.barezen.saas.identity.user.UserStatus;
import com.barezen.saas.identity.web.RegisterRequest;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 开发者邮箱注册与验证。
 *
 * <p>注册不直接签发令牌，用户状态为 PENDING_VERIFICATION；验证令牌只保存
 * SHA-256 哈希，有效期 24 小时，一次性消费。注册响应固定，不透露邮箱是否已存在。</p>
 */
@Service
public class RegistrationService {

    private static final int TOKEN_BYTES = 32;
    private static final Duration TOKEN_TTL = Duration.ofHours(24);
    private static final String HASH_ALGORITHM = "SHA-256";

    private final UserRepository userRepository;
    private final EmailVerificationTokenRepository tokenRepository;
    private final PasswordEncoder passwordEncoder;
    private final SecureRandom secureRandom = new SecureRandom();

    public RegistrationService(UserRepository userRepository,
                               EmailVerificationTokenRepository tokenRepository,
                               PasswordEncoder passwordEncoder) {
        this.userRepository = userRepository;
        this.tokenRepository = tokenRepository;
        this.passwordEncoder = passwordEncoder;
    }

    /**
     * 注册待验证用户。邮箱已存在且已激活时不做任何事。
     *
     * @return 需要发送的验证邮件；不需要发送时为空
     */
    @Transactional
    public Optional<VerificationMail> register(RegisterRequest request) {
        String email = normalizeEmail(request.email());
        String password = requireEncodablePassword(request.password());
        String displayName = request.displayName().trim();
        Instant now = Instant.now();

        UserEntity user = userRepository.findByEmail(email).orElse(null);
        if (user == null) {
            UserEntity created = new UserEntity();
            created.setId(UUID.randomUUID());
            created.setEmail(email);
            created.setPasswordHash(passwordEncoder.encode(password));
            created.setDisplayName(displayName);
            created.setStatus(UserStatus.PENDING_VERIFICATION);
            created.setCreatedAt(now);
            created.setUpdatedAt(now);
            try {
                user = userRepository.saveAndFlush(created);
            } catch (DataIntegrityViolationException exception) {
                user = userRepository.findByEmail(email).orElse(null);
                if (user == null || user.getStatus() != UserStatus.PENDING_VERIFICATION) {
                    return Optional.empty();
                }
                refreshPendingUser(user, password, displayName, now);
            }
        } else if (user.getStatus() != UserStatus.PENDING_VERIFICATION) {
            return Optional.empty();
        } else {
            // 待验证账号以最后一次注册为准：覆盖密码与显示名，防止他人预注册后用
            // 受害者邮箱激活、再以旧密码登录
            refreshPendingUser(user, password, displayName, now);
        }

        tokenRepository.consumeAllActive(user.getId(), now);
        String rawToken = newToken();
        EmailVerificationTokenEntity token = new EmailVerificationTokenEntity();
        token.setId(UUID.randomUUID());
        token.setUserId(user.getId());
        token.setTokenHash(hash(rawToken));
        token.setExpiresAt(now.plus(TOKEN_TTL));
        token.setCreatedAt(now);
        tokenRepository.saveAndFlush(token);
        return Optional.of(new VerificationMail(email, user.getDisplayName(), rawToken));
    }

    private void refreshPendingUser(UserEntity user, String password, String displayName,
                                    Instant now) {
        user.setPasswordHash(passwordEncoder.encode(password));
        user.setDisplayName(displayName);
        user.setUpdatedAt(now);
        userRepository.saveAndFlush(user);
    }

    /**
     * 消费验证令牌并把用户置为 ACTIVE。令牌过期、已消费或用户状态不符都返回 400。
     */
    @Transactional
    public void verifyEmail(String rawToken) {
        if (rawToken == null || rawToken.isBlank()) {
            throw invalidToken();
        }
        Instant now = Instant.now();
        String tokenHash = hash(rawToken.trim());
        EmailVerificationTokenEntity token = tokenRepository.findByTokenHash(tokenHash)
                .orElseThrow(RegistrationService::invalidToken);
        if (token.getConsumedAt() != null || !token.getExpiresAt().isAfter(now)) {
            throw invalidToken();
        }
        if (tokenRepository.consume(tokenHash, now) == 0) {
            throw invalidToken();
        }
        UserEntity user = userRepository.findById(token.getUserId())
                .orElseThrow(RegistrationService::invalidToken);
        if (user.getStatus() != UserStatus.PENDING_VERIFICATION) {
            throw invalidToken();
        }
        user.setStatus(UserStatus.ACTIVE);
        user.setUpdatedAt(now);
        userRepository.save(user);
    }

    private String newToken() {
        byte[] raw = new byte[TOKEN_BYTES];
        secureRandom.nextBytes(raw);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(raw);
    }

    private static String hash(String value) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance(HASH_ALGORITHM)
                    .digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception exception) {
            throw new IllegalStateException("无法计算验证令牌哈希", exception);
        }
    }

    private static String normalizeEmail(String email) {
        return email.trim().toLowerCase(Locale.ROOT);
    }

    private static String requireEncodablePassword(String password) {
        if (password.getBytes(StandardCharsets.UTF_8).length > 72) {
            throw new BareZenException(CommonErrorCode.INVALID_ARGUMENT,
                    "请求参数不合法", Map.of("password", "密码按 UTF-8 编码后不能超过72字节"));
        }
        return password;
    }

    private static BareZenException invalidToken() {
        return new BareZenException(CommonErrorCode.INVALID_ARGUMENT,
                "验证链接无效或已过期", Map.of("token", "验证链接无效或已过期"));
    }
}