-- Catalog 服务基础表：产品、套餐与价格。
CREATE TABLE products (
    id uuid PRIMARY KEY,
    code varchar(50) NOT NULL UNIQUE,
    name varchar(100) NOT NULL,
    description varchar(500),
    status varchar(20) NOT NULL,
    created_at timestamptz NOT NULL,
    updated_at timestamptz NOT NULL
);

CREATE TABLE plans (
    id uuid PRIMARY KEY,
    product_id uuid NOT NULL REFERENCES products (id),
    code varchar(50) NOT NULL,
    name varchar(100) NOT NULL,
    billing_interval varchar(20) NOT NULL,
    interval_count int NOT NULL,
    status varchar(20) NOT NULL,
    created_at timestamptz NOT NULL,
    updated_at timestamptz NOT NULL,
    UNIQUE (product_id, code)
);

CREATE TABLE prices (
    id uuid PRIMARY KEY,
    plan_id uuid NOT NULL REFERENCES plans (id),
    currency char(3) NOT NULL,
    unit_amount bigint NOT NULL,
    type varchar(20) NOT NULL,
    status varchar(20) NOT NULL,
    created_at timestamptz NOT NULL,
    UNIQUE (plan_id, currency, type)
);
