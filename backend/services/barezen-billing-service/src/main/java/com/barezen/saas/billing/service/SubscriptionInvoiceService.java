package com.barezen.saas.billing.service;

import com.barezen.saas.billing.client.CatalogCheckoutDetail;
import com.barezen.saas.billing.client.CatalogClient;
import com.barezen.saas.billing.invoice.InvoiceEntity;
import com.barezen.saas.billing.invoice.InvoiceRepository;
import com.barezen.saas.billing.web.AddInvoiceLineRequest;
import com.barezen.saas.billing.web.CreateInvoiceRequest;
import com.barezen.saas.billing.web.InvoiceView;
import com.barezen.saas.billing.web.MarkInvoicePaidRequest;
import com.barezen.saas.common.core.error.BareZenException;
import com.barezen.saas.common.core.error.CommonErrorCode;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 订阅周期账单生成。
 *
 * <p>价格与币种只来自目录服务；同一订阅同一周期只生成一张账单，
 * 重复事件直接返回已有账单。</p>
 */
@Service
public class SubscriptionInvoiceService {

    private static final Logger log = LoggerFactory.getLogger(SubscriptionInvoiceService.class);
    private static final Duration PAYMENT_TERM = Duration.ofDays(7);
    private static final int MAX_DESCRIPTION_LENGTH = 200;

    private final BillingService billingService;
    private final InvoiceRepository invoiceRepository;
    private final CatalogClient catalogClient;

    public SubscriptionInvoiceService(BillingService billingService,
                                      InvoiceRepository invoiceRepository,
                                      CatalogClient catalogClient) {
        this.billingService = billingService;
        this.invoiceRepository = invoiceRepository;
        this.catalogClient = catalogClient;
    }

    /**
     * 为订阅周期生成并定稿账单。目录不可用或商品停用时不生成。
     */
    @Transactional
    public Optional<InvoiceView> createForSubscription(SubscriptionInvoiceCommand command) {
        if (command == null) {
            return Optional.empty();
        }
        UUID tenantId = requireId(command.tenantId(), "tenantId", "租户 ID");
        UUID customerId = requireId(command.customerId(), "customerId", "客户 ID");
        UUID subscriptionId = requireId(command.subscriptionId(), "subscriptionId", "订阅 ID");
        UUID planId = requireId(command.planId(), "planId", "套餐 ID");
        UUID priceId = requireId(command.priceId(), "priceId", "价格 ID");
        BillingRules.requirePeriod(command.periodStart(), command.periodEnd());
        if (command.trial()) {
            log.info("试用订阅不生成账单: subscriptionId={}", subscriptionId);
            return Optional.empty();
        }

        Optional<InvoiceEntity> existing = invoiceRepository
                .findFirstBySubscriptionIdAndPeriodStart(subscriptionId, command.periodStart());
        if (existing.isPresent()) {
            return Optional.of(billingService.findInvoiceById(existing.get().getId()));
        }

        Optional<CatalogCheckoutDetail> detail = catalogClient.findCheckoutDetail(planId, priceId);
        if (detail.isEmpty()) {
            // 目录不可用属于可恢复失败，交给消息重试或死信队列保留现场
            throw new BareZenException(CommonErrorCode.SERVICE_UNAVAILABLE,
                    "目录服务暂时不可用", Map.of("service", "目录服务"));
        }
        if (!detail.get().active() && !command.archivedPriceAllowed()) {
            log.warn("商品停用，跳过账单生成: subscriptionId={}", subscriptionId);
            return Optional.empty();
        }
        if (!detail.get().active()) {
            log.info("续费沿用已归档价格: subscriptionId={}, priceId={}",
                    subscriptionId, priceId);
        }

        Instant dueAt = command.periodStart().plus(PAYMENT_TERM);
        if (dueAt.isAfter(command.periodEnd())) {
            dueAt = command.periodEnd();
        }
        InvoiceView draft = billingService.createInvoice(new CreateInvoiceRequest(
                tenantId, customerId, subscriptionId, detail.get().currency(),
                command.periodStart(), command.periodEnd(), dueAt));
        billingService.addLine(draft.id(), new AddInvoiceLineRequest(
                describe(detail.get(), command.periodStart(), command.periodEnd()),
                1, detail.get().unitAmount()));
        InvoiceView finalized = billingService.finalizeInvoice(draft.id());
        // 订阅创建与续费都以支付成功为前提，首期账单直接登记为已付款
        return Optional.of(billingService.markPaid(finalized.id(),
                new MarkInvoicePaidRequest(detail.get().unitAmount())));
    }

    /**
     * 判断订阅周期是否已有账单，供消费端区分重复事件与真实写入冲突。
     */
    @Transactional(readOnly = true)
    public boolean existsForSubscription(UUID subscriptionId, Instant periodStart) {
        if (subscriptionId == null || periodStart == null) {
            return false;
        }
        return invoiceRepository.findFirstBySubscriptionIdAndPeriodStart(subscriptionId, periodStart)
                .isPresent();
    }

    private static UUID requireId(UUID id, String field, String label) {
        if (id == null) {
            throw new BareZenException(CommonErrorCode.INVALID_ARGUMENT,
                    "请求参数不合法", Map.of(field, label + "不能为空"));
        }
        return id;
    }

    private static String describe(CatalogCheckoutDetail detail, Instant periodStart,
                                   Instant periodEnd) {
        String description = detail.planName() + " " + periodStart + " 至 " + periodEnd;
        if (description.length() <= MAX_DESCRIPTION_LENGTH) {
            return description;
        }
        return description.substring(0, MAX_DESCRIPTION_LENGTH);
    }
}