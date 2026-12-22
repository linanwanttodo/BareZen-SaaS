package com.barezen.saas.tenant.member;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

/**
 * 租户成员仓储。
 */
public interface TenantMemberRepository extends JpaRepository<TenantMemberEntity, UUID> {

    List<TenantMemberEntity> findByTenantIdOrderByCreatedAtAsc(UUID tenantId);

    Optional<TenantMemberEntity> findByTenantIdAndUserId(UUID tenantId, UUID userId);

    boolean existsByTenantIdAndUserId(UUID tenantId, UUID userId);

    long countByTenantIdAndRole(UUID tenantId, MemberRole role);

    List<TenantMemberEntity> findByUserIdOrderByCreatedAtDesc(UUID userId);
}