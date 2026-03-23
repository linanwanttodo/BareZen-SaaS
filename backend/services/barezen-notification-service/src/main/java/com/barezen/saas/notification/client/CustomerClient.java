package com.barezen.saas.notification.client;

import java.util.Optional;
import java.util.UUID;

/**
 * 客户联系方式查询。
 *
 * <p>通知服务不保存客户数据，发送前按客户 ID 从订阅服务读取邮箱。</p>
 */
public interface CustomerClient {

    Optional<CustomerContact> findCustomer(UUID customerId);
}