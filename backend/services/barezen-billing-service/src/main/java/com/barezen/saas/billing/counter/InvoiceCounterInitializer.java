package com.barezen.saas.billing.counter;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * 账单编号计数器初始化。
 *
 * <p>在独立事务中补齐期间计数器行；并发初始化时由主键约束让其中一个事务失败，
 * 调用方捕获冲突后重新加锁读取，不会污染外层账单定稿事务。</p>
 */
@Service
public class InvoiceCounterInitializer {

    private final InvoiceCounterRepository invoiceCounterRepository;

    public InvoiceCounterInitializer(InvoiceCounterRepository invoiceCounterRepository) {
        this.invoiceCounterRepository = invoiceCounterRepository;
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void ensureExists(String period) {
        if (invoiceCounterRepository.existsById(period)) {
            return;
        }
        InvoiceCounterEntity counter = new InvoiceCounterEntity();
        counter.setPeriod(period);
        counter.setNextValue(0L);
        invoiceCounterRepository.saveAndFlush(counter);
    }
}
