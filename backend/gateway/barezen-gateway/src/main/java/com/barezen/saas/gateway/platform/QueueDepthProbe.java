package com.barezen.saas.gateway.platform;

import com.barezen.saas.contracts.api.platform.QueueDepthItem;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Comparator;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.reactive.function.client.WebClient;
import reactor.core.publisher.Mono;

/**
 * RabbitMQ 管理接口探测。
 *
 * <p>只读取队列名、消息数与消费者数；凭据来自服务端配置，不出现在响应里。
 * 未配置管理接口地址或管理接口不可用时返回空列表并标记不可用，
 * 不阻塞页面其他内容。</p>
 */
@Component
public class QueueDepthProbe {

    private static final Logger log = LoggerFactory.getLogger(QueueDepthProbe.class);

    private static final String BUSINESS_QUEUE_PREFIX = "barezen.";
    private static final String DEAD_LETTER_SUFFIX = ".dlq";

    private final WebClient.Builder webClientBuilder;
    private final ObjectMapper objectMapper = new ObjectMapper();
    private final String managementUrl;
    private final String vhost;
    private final String username;
    private final String password;
    private final Duration timeout;

    public QueueDepthProbe(
            WebClient.Builder webClientBuilder,
            @Value("${barezen.platform.rabbitmq-management-url:}") String managementUrl,
            @Value("${barezen.platform.rabbitmq-vhost:%2F}") String vhost,
            @Value("${barezen.platform.rabbitmq-username:}") String username,
            @Value("${barezen.platform.rabbitmq-password:}") String password) {
        this.webClientBuilder = webClientBuilder;
        this.managementUrl = managementUrl == null ? "" : managementUrl.trim();
        this.vhost = vhost == null ? "%2F" : vhost.trim();
        this.username = username == null ? "" : username.trim();
        this.password = password == null ? "" : password.trim();
        this.timeout = Duration.ofSeconds(2);
    }

    /** 管理接口是否已配置。 */
    public boolean isConfigured() {
        return !managementUrl.isBlank() && !username.isBlank();
    }

    /**
     * 拉取队列深度。按 barezen. 前缀过滤业务队列，按 .dlq 后缀标记死信。
     */
    public Mono<QueueSnapshot> probe() {
        if (!isConfigured()) {
            return Mono.just(QueueSnapshot.unavailable());
        }
        String auth = Base64.getEncoder().encodeToString(
                (username + ":" + password).getBytes(StandardCharsets.UTF_8));
        return webClientBuilder.build()
                .get()
                .uri(URI.create(managementUrl + "/api/queues/" + vhost))
                .header("Authorization", "Basic " + auth)
                .retrieve()
                .bodyToMono(String.class)
                .timeout(timeout)
                .map(this::parse)
                .onErrorResume(error -> {
                    log.warn("读取 RabbitMQ 队列深度失败", error);
                    return Mono.just(QueueSnapshot.unavailable());
                });
    }

    QueueSnapshot parse(String body) {
        JsonNode root;
        try {
            root = objectMapper.readTree(body);
        } catch (com.fasterxml.jackson.core.JsonProcessingException error) {
            throw new IllegalStateException("解析 RabbitMQ 管理接口响应失败", error);
        }
        List<QueueDepthItem> items = new ArrayList<>();
        for (JsonNode node : root) {
            QueueDepthItem item = toItem(node);
            if (item.queue().startsWith(BUSINESS_QUEUE_PREFIX)) {
                items.add(item);
            }
        }
        items.sort(Comparator.comparing(QueueDepthItem::queue));
        return QueueSnapshot.available(items);
    }

    private QueueDepthItem toItem(JsonNode node) {
        String name = node.path("name").asText("");
        long messages = node.path("messages_ready").asLong(0)
                + node.path("messages_unacknowledged").asLong(0);
        int consumers = node.path("consumers").asInt(0);
        return new QueueDepthItem(name, messages, consumers, name.endsWith(DEAD_LETTER_SUFFIX));
    }

    /**
     * 一次探测的结果。
     */
    record QueueSnapshot(List<QueueDepthItem> queues, Instant checkedAt, boolean available) {

        static QueueSnapshot available(List<QueueDepthItem> queues) {
            return new QueueSnapshot(queues, Instant.now(), true);
        }

        static QueueSnapshot unavailable() {
            return new QueueSnapshot(List.of(), Instant.now(), false);
        }
    }
}
