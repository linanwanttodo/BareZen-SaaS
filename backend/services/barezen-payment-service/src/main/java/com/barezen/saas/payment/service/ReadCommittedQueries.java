package com.barezen.saas.payment.service;

import com.barezen.saas.payment.intent.PaymentIntentEntity;
import com.barezen.saas.payment.intent.PaymentIntentRepository;
import java.util.UUID;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * 独立事务读取。
 *
 * <p>唯一约束冲突会中止当前 Postgres 事务，同事务内继续查询必然失败；
 * 冲突后回查先落库的记录必须在新事务中进行。</p>
 */
@Component
public class ReadCommittedQueries {

    private final PaymentIntentRepository paymentIntentRepository;

    public ReadCommittedQueries(PaymentIntentRepository paymentIntentRepository) {
        this.paymentIntentRepository = paymentIntentRepository;
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW, readOnly = true)
    public PaymentIntentEntity findRacedIntent(UUID tenantId, String idempotencyKey) {
        return paymentIntentRepository
                .findByTenantIdAndIdempotencyKey(tenantId, idempotencyKey).orElse(null);
    }
}
