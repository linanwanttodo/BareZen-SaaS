package com.barezen.saas.subscription.client;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 订阅服务调用的内部依赖地址。
 */
@ConfigurationProperties(prefix = "barezen.clients")
public class CheckoutClientProperties {

    private Endpoint catalog = new Endpoint();
    private Endpoint payment = new Endpoint();
    private String internalToken;

    public Endpoint getCatalog() {
        return catalog;
    }

    public void setCatalog(Endpoint catalog) {
        this.catalog = catalog;
    }

    public Endpoint getPayment() {
        return payment;
    }

    public void setPayment(Endpoint payment) {
        this.payment = payment;
    }

    public String getInternalToken() {
        return internalToken;
    }

    public void setInternalToken(String internalToken) {
        this.internalToken = internalToken;
    }

    /**
     * 单个依赖的地址配置。
     */
    public static class Endpoint {

        private String baseUrl;

        public String getBaseUrl() {
            return baseUrl;
        }

        public void setBaseUrl(String baseUrl) {
            this.baseUrl = baseUrl;
        }
    }
}