package com.barezen.saas.billing.counter;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/**
 * 按期间自增的账单编号计数器。
 *
 * <p>期间格式为 yyyyMM，主键保证同一期间只有一行，定稿时用悲观锁分配序号。</p>
 */
@Entity
@Table(name = "invoice_counters")
public class InvoiceCounterEntity {

    @Id
    @Column(name = "period", nullable = false, updatable = false, length = 6)
    private String period;

    @Column(name = "next_value", nullable = false)
    private long nextValue;

    public String getPeriod() {
        return period;
    }

    public void setPeriod(String period) {
        this.period = period;
    }

    public long getNextValue() {
        return nextValue;
    }

    public void setNextValue(long nextValue) {
        this.nextValue = nextValue;
    }
}