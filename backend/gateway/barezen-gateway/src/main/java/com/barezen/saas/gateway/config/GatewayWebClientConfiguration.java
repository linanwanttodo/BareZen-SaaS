package com.barezen.saas.gateway.config;

import java.time.Duration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.reactive.function.client.WebClient;

/**
 * 内部探测用 WebClient。
 *
 * <p>只用于服务状态聚合的内部健康检查：短超时，单个服务失败不阻塞整体。</p>
 */
@Configuration
public class GatewayWebClientConfiguration {

    /** 内部调用的短超时：连接与读取各 2 秒。 */
    private static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(2);
    private static final Duration READ_TIMEOUT = Duration.ofSeconds(2);

    @Bean
    public WebClient.Builder statusProbeWebClientBuilder() {
        return WebClient.builder();
    }
}
