package com.barezen.saas.gateway.security;

import java.util.ArrayList;
import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 网关客户端地址解析配置。
 *
 * <p>默认只信任直连对端地址，并重写 X-Forwarded-For。部署在负载均衡之后时，
 * 把负载均衡的地址加入受信列表，网关才会采用其转发的客户端地址。</p>
 */
@ConfigurationProperties(prefix = "barezen.gateway.client-address")
public class GatewayClientAddressProperties {

    /**
     * 受信的代理地址列表，精确匹配直连对端地址；为空表示不信任任何代理。
     */
    private List<String> trustedProxies = new ArrayList<>();

    public List<String> getTrustedProxies() {
        return trustedProxies;
    }

    public void setTrustedProxies(List<String> trustedProxies) {
        this.trustedProxies = trustedProxies == null ? new ArrayList<>() : trustedProxies;
    }
}
