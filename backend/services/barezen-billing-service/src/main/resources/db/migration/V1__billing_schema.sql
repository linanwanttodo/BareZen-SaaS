-- Billing 服务基础表：账单、账单明细与按期间自增的编号计数器。
-- 租户、客户与订阅分布在其他服务的数据库中，这里只按 ID 引用，不建立跨库外键。
-- 账单属于交易数据，不预置任何 seed。
CREATE TABLE invoices (
    id uuid PRIMARY KEY,
    tenant_id uuid NOT NULL,
    customer_id uuid NOT NULL,
    subscription_id uuid,
    number varchar(30) NOT NULL UNIQUE,
    status varchar(20) NOT NULL,
    currency char(3) NOT NULL,
    subtotal bigint NOT NULL DEFAULT 0,
    total bigint NOT NULL DEFAULT 0,
    amount_paid bigint NOT NULL DEFAULT 0,
    period_start timestamptz NOT NULL,
    period_end timestamptz NOT NULL,
    due_at timestamptz NOT NULL,
    created_at timestamptz NOT NULL,
    updated_at timestamptz NOT NULL
);

CREATE TABLE invoice_lines (
    id uuid PRIMARY KEY,
    invoice_id uuid NOT NULL REFERENCES invoices (id),
    description varchar(200) NOT NULL,
    quantity int NOT NULL,
    unit_amount bigint NOT NULL,
    amount bigint NOT NULL,
    created_at timestamptz NOT NULL
);

CREATE TABLE invoice_counters (
    period char(6) PRIMARY KEY,
    next_value bigint NOT NULL
);

CREATE INDEX idx_invoices_customer_id ON invoices (customer_id);
CREATE INDEX idx_invoices_status ON invoices (status);
CREATE INDEX idx_invoice_lines_invoice_id ON invoice_lines (invoice_id);