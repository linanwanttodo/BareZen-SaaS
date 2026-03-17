package com.barezen.saas.webhook.service;

import com.barezen.saas.webhook.web.DeliveryView;

/**
 * 投递登记结果，created 表示是否为本次新建。
 */
public record DeliveryRegistration(DeliveryView delivery, boolean created) {
}