package com.barezen.saas.identity.auth;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

/**
 * 刷新令牌仓储。
 */
public interface RefreshTokenRepository extends JpaRepository<RefreshTokenEntity, UUID> {

    Optional<RefreshTokenEntity> findByTokenHash(String tokenHash);

    /**
     * 原子消费刷新令牌：只有未撤销且未过期的令牌能成功更新一次。
     */
    @Modifying
    @Transactional
    @Query("""
            update RefreshTokenEntity t
            set t.revokedAt = :now
            where t.tokenHash = :tokenHash
              and t.revokedAt is null
              and t.expiresAt > :now
            """)
    int consumeIfActive(@Param("tokenHash") String tokenHash, @Param("now") Instant now);
}