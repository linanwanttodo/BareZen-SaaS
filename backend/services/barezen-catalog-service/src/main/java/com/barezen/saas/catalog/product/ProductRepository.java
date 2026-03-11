package com.barezen.saas.catalog.product;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

/**
 * 产品仓储。
 */
public interface ProductRepository extends JpaRepository<ProductEntity, UUID> {

    Optional<ProductEntity> findByCode(String code);

    boolean existsByCode(String code);

    List<ProductEntity> findAllByOrderByCreatedAtDesc();
}
