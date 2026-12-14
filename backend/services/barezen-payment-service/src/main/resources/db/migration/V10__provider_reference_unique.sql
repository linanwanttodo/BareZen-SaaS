-- 渠道回调按 provider_reference 定位支付意图：重复引用会让回调落到错误意图。
-- 允许 NULL，非空值唯一。
CREATE UNIQUE INDEX uk_payment_intents_provider_reference
    ON payment_intents (provider_reference)
    WHERE provider_reference IS NOT NULL;
