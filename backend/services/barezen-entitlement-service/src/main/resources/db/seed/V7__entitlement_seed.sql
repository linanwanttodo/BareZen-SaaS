-- 开发演示功能项与套餐绑定，生产环境不得加载本目录。
-- 套餐 ID 与 Billing 服务的开发演示套餐保持一致，这里只按值引用，不共享表。
INSERT INTO features (id, tenant_id, code, name, type, created_at)
VALUES (
    '00000000-0000-0000-0000-000000000501',
    '00000000-0000-0000-0000-0000000000f1',
    'api_calls',
    '接口调用次数',
    'QUOTA',
    now()
)
ON CONFLICT (id) DO NOTHING;

INSERT INTO plan_features (id, tenant_id, plan_id, feature_code, limit_value, created_at)
VALUES (
    '00000000-0000-0000-0000-000000000502',
    '00000000-0000-0000-0000-0000000000f1',
    '00000000-0000-0000-0000-000000000302',
    'api_calls',
    10000,
    now()
)
ON CONFLICT (id) DO NOTHING;