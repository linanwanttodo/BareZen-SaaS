package com.barezen.saas.identity.auth;

import com.barezen.saas.common.core.error.BareZenException;
import com.barezen.saas.common.core.error.CommonErrorCode;
import com.barezen.saas.identity.config.JwtProperties;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Objects;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 刷新令牌签发、轮换与撤销。
 *
 * <p>令牌为 32 字节随机值，数据库只保存 SHA-256 哈希。
 * 每次刷新都会撤销旧令牌并签发新令牌，旧令牌再次使用视为未认证。</p>
 */
@Service
public class RefreshTokenService {

    private static final int TOKEN_BYTES = 32;
    private static final String HASH_ALGORITHM = "SHA-256";

    private final RefreshTokenRepository refreshTokenRepository;
    private final JwtProperties properties;
    private final SecureRandom secureRandom = new SecureRandom();

    public RefreshTokenService(RefreshTokenRepository refreshTokenRepository,
                               JwtProperties properties) {
        this.refreshTokenRepository = refreshTokenRepository;
        this.properties = properties;
    }

    /**
     * 为用户签发刷新令牌。
     */
    @Transactional
    public IssuedRefreshToken issue(UUID userId) {
        Objects.requireNonNull(userId, "userId");
        byte[] raw = new byte[TOKEN_BYTES];
        secureRandom.nextBytes(raw);
        String token = Base64.getUrlEncoder().withoutPadding().encodeToString(raw);

        Instant now = Instant.now();
        RefreshTokenEntity entity = new RefreshTokenEntity();
        entity.setId(UUID.randomUUID());
        entity.setUserId(userId);
        entity.setTokenHash(hash(token));
        entity.setExpiresAt(now.plus(properties.getRefreshTokenTtl()));
        entity.setCreatedAt(now);
        refreshTokenRepository.save(entity);
        return IssuedRefreshToken.of(token, properties.getRefreshTokenTtl());
    }

    /**
     * 校验并消费刷新令牌，返回所属用户。旧令牌立即失效。
     */
    @Transactional
    public UUID consume(String rawToken) {
        if (rawToken == null || rawToken.isBlank()) {
            throw unauthorized();
        }
        String tokenHash = hash(rawToken);
        Instant now = Instant.now();
        // 条件更新抢占令牌，并发请求只有一个能把 revoked_at 从 null 改为时间
        if (refreshTokenRepository.consumeIfActive(tokenHash, now) == 0) {
            throw unauthorized();
        }
        return refreshTokenRepository.findByTokenHash(tokenHash)
                .orElseThrow(RefreshTokenService::unauthorized)
                .getUserId();
    }

    /**
     * 撤销刷新令牌。令牌不存在或已撤销都按成功处理。
     */
    @Transactional
    public void revoke(String rawToken) {
        if (rawToken == null || rawToken.isBlank()) {
            return;
        }
        refreshTokenRepository.findByTokenHash(hash(rawToken))
                .filter(entity -> entity.getRevokedAt() == null)
                .ifPresent(entity -> {
                    entity.setRevokedAt(Instant.now());
                    refreshTokenRepository.save(entity);
                });
    }

    private RefreshTokenEntity requireUsable(String rawToken) {
        if (rawToken == null || rawToken.isBlank()) {
            throw unauthorized();
        }
        RefreshTokenEntity entity = refreshTokenRepository.findByTokenHash(hash(rawToken))
                .orElseThrow(RefreshTokenService::unauthorized);
        if (!entity.isActive(Instant.now())) {
            throw unauthorized();
        }
        return entity;
    }

    private static String hash(String token) {
        try {
            MessageDigest digest = MessageDigest.getInstance(HASH_ALGORITHM);
            byte[] hashed = digest.digest(token.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hashed);
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("当前运行时缺少 SHA-256", exception);
        }
    }

    private static BareZenException unauthorized() {
        return new BareZenException(CommonErrorCode.UNAUTHORIZED, "刷新令牌无效或已过期");
    }
}