package com.barezen.saas.entitlement.feature;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

/**
 * 功能项仓储。
 */
public interface FeatureRepository extends JpaRepository<FeatureEntity, UUID> {

    boolean existsByCode(String code);

    Optional<FeatureEntity> findByCode(String code);

    List<FeatureEntity> findAllByOrderByCodeAsc();
}