package com.barezen.saas.identity.rbac;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/**
 * 登录记录仓储。
 */
public interface LoginRecordRepository extends JpaRepository<LoginRecordEntity, UUID> {

    List<LoginRecordEntity> findByUserIdOrderByCreatedAtDesc(UUID userId, Instant since);

    Optional<LoginRecordEntity> findFirstByEmailAndSuccessFalseOrderByCreatedAtDesc(String email);

    /**
     * 统计邮箱在时间窗口内的失败次数。
     */
    @Query("""
            select count(r) from LoginRecordEntity r
            where r.email = :email
              and r.success = false
              and r.createdAt >= :since
            """)
    long countFailuresByEmailSince(@Param("email") String email,
                                   @Param("since") Instant since);
}
