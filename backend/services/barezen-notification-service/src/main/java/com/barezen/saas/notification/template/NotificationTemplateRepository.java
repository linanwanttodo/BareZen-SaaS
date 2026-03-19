package com.barezen.saas.notification.template;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

/**
 * 通知模板仓储。
 */
public interface NotificationTemplateRepository
        extends JpaRepository<NotificationTemplateEntity, UUID> {

    Optional<NotificationTemplateEntity> findByCode(String code);

    boolean existsByCode(String code);

    List<NotificationTemplateEntity> findAllByOrderByCodeAsc();
}