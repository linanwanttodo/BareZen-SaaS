package com.barezen.saas.identity.user;

import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

/**
 * 用户仓储。
 */
public interface UserRepository extends JpaRepository<UserEntity, UUID> {

    Optional<UserEntity> findByEmail(String email);

    boolean existsByEmail(String email);

    org.springframework.data.domain.Page<UserEntity> findAllByOrderByCreatedAtDesc(
            org.springframework.data.domain.Pageable pageable);
}