package com.barezen.saas.billing.service;

import com.barezen.saas.billing.invoice.InvoiceEntity;
import com.barezen.saas.billing.invoice.InvoiceRepository;
import com.barezen.saas.billing.invoice.InvoiceStatus;
import java.time.Instant;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 全额退款后的账单冲正。
 *
 * <p>按客户与已付金额匹配最近一张 PAID 账单并标记为 REFUNDED；
 * 部分退款不修改账单，避免与后续补退冲突。</p>
 */
@Service
public class RefundInvoiceService {

    private static final Logger log = LoggerFactory.getLogger(RefundInvoiceService.class);

    private final InvoiceRepository invoiceRepository;

    public RefundInvoiceService(InvoiceRepository invoiceRepository) {
        this.invoiceRepository = invoiceRepository;
    }

    @Transactional
    public boolean markRefunded(UUID customerId, long paidAmount, boolean fullRefund) {
        return markRefunded(null, customerId, null, paidAmount, fullRefund);
    }

    /**
     * 退款冲正：优先按订阅匹配账单，没有订阅归属时回退客户与金额启发式匹配。
     *
     * <p>同一退款事件重复投递时幂等返回。冲正结果记录退款单号；
     * 没有退款单号的事件（历史消息）只按账单状态判断。</p>
     */
    @Transactional
    public boolean markRefunded(UUID refundId, UUID customerId, UUID subscriptionId,
                                long paidAmount, boolean fullRefund) {
        if (!fullRefund) {
            return false;
        }
        if (refundId != null && invoiceRepository.existsByRefundedRefundId(refundId)) {
            log.info("退款冲正已执行，按幂等成功处理: refundId={}", refundId);
            return true;
        }
        InvoiceEntity invoice = (subscriptionId == null
                ? invoiceRepository.findFirstByCustomerIdAndTotalAndStatusOrderByCreatedAtDesc(
                        customerId, paidAmount, InvoiceStatus.PAID)
                : invoiceRepository
                        .findFirstBySubscriptionIdAndTotalAndStatusOrderByCreatedAtDesc(
                                subscriptionId, paidAmount, InvoiceStatus.PAID))
                .orElse(null);
        if (invoice == null) {
            log.warn("全额退款未找到匹配的已付款账单: customerId={}, subscriptionId={}, amount={}",
                    customerId, subscriptionId, paidAmount);
            return false;
        }
        invoice.setStatus(InvoiceStatus.REFUNDED);
        invoice.setRefundedRefundId(refundId);
        invoice.setUpdatedAt(Instant.now());
        invoiceRepository.save(invoice);
        log.info("全额退款账单已标记为已退款: invoiceId={}, number={}, refundId={}",
                invoice.getId(), invoice.getNumber(), refundId);
        return true;
    }
}
