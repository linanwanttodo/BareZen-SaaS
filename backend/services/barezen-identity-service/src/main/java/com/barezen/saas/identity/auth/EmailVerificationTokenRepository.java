package com.barezen.saas.identity.auth;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/**
 * 邮箱验证令牌仓储。
 */
public interface EmailVerificationTokenRepository
        extends JpaRepository<EmailVerificationTokenEntity, UUID> {

    Optional<EmailVerificationTokenEntity> findByTokenHash(String tokenHash);

    /**
     * 原子消费令牌：并发验证只有一次能把 consumed_at 从 null 改为时间。
     */
    @Modifying
    @Query("""
            update EmailVerificationTokenEntity t
            set t.consumedAt = :now
            where t.tokenHash = :tokenHash
              and t.consumedAt is null
              and t.expiresAt > :now
            """)
    int consume(@Param("tokenHash") String tokenHash, @Param("now") Instant now);

    /**
     * 重新发送验证邮件时作废该用户尚未使用的令牌。
     */
    @Modifying
    @Query("""
            update EmailVerificationTokenEntity t
            set t.consumedAt = :now
            where t.userId = :userId
              and t.consumedAt is null
            """)
    int consumeAllActive(@Param("userId") UUID userId, @Param("now") Instant now);
}