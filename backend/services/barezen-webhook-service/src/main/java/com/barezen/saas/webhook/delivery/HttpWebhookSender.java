package com.barezen.saas.webhook.delivery;

import java.io.IOException;
import java.net.InetAddress;
import java.net.URI;
import java.net.UnknownHostException;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.Instant;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * 基于 JDK HttpClient 的真实投递实现。
 *
 * <p>默认拒绝 localhost、回环、链路本地与私网目标，可通过
 * {@code barezen.webhook.allow-private-targets=true} 放开。失败只记录安全文案，
 * 不读取响应体，也不把目标地址或主机名写入错误信息。</p>
 */
@Component
public class HttpWebhookSender implements WebhookSender {

    private static final Duration TIMEOUT = Duration.ofSeconds(5);
    private static final String EVENT_ID_HEADER = "X-BareZen-Event-Id";
    private static final String EVENT_TYPE_HEADER = "X-BareZen-Event-Type";
    private static final String TIMESTAMP_HEADER = "X-BareZen-Timestamp";
    private static final String SIGNATURE_HEADER = "X-BareZen-Signature";

    private final HttpClient httpClient;
    private final boolean allowPrivateTargets;

    public HttpWebhookSender(
            @Value("${barezen.webhook.allow-private-targets:false}") boolean allowPrivateTargets) {
        this.allowPrivateTargets = allowPrivateTargets;
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(TIMEOUT)
                .build();
    }

    @Override
    public DeliveryResult send(EndpointTarget target) {
        if (!allowPrivateTargets && isPrivateTarget(target.url())) {
            return DeliveryResult.failure(null, "目标地址不被允许");
        }
        String timestamp = String.valueOf(Instant.now().getEpochSecond());
        String signature = WebhookSignatures.sign(target.secret(), timestamp,
                target.eventId(), target.eventType(), target.payload());
        HttpRequest request;
        try {
            request = HttpRequest.newBuilder()
                    .uri(URI.create(target.url()))
                    .timeout(TIMEOUT)
                    .header("Content-Type", "application/json")
                    .header(EVENT_ID_HEADER, target.eventId())
                    .header(EVENT_TYPE_HEADER, target.eventType())
                    .header(TIMESTAMP_HEADER, timestamp)
                    .header(SIGNATURE_HEADER, signature)
                    .POST(HttpRequest.BodyPublishers.ofString(target.payload()))
                    .build();
        } catch (IllegalArgumentException exception) {
            return DeliveryResult.failure(null, "目标地址不可用");
        }

        try {
            HttpResponse<Void> response = httpClient.send(request,
                    HttpResponse.BodyHandlers.discarding());
            if (response.statusCode() >= 200 && response.statusCode() < 300) {
                return DeliveryResult.success(response.statusCode());
            }
            return DeliveryResult.failure(response.statusCode(), "目标返回非成功状态");
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            return DeliveryResult.failure(null, "投递被中断");
        } catch (IOException exception) {
            return DeliveryResult.failure(null, "投递请求失败");
        }
    }

    private static boolean isPrivateTarget(String rawUrl) {
        URI uri;
        try {
            uri = URI.create(rawUrl);
        } catch (IllegalArgumentException exception) {
            return true;
        }
        String host = uri.getHost();
        if (host == null || host.isBlank()) {
            return true;
        }
        String normalized = host.toLowerCase();
        if ("localhost".equals(normalized) || normalized.endsWith(".localhost")) {
            return true;
        }
        try {
            for (InetAddress address : InetAddress.getAllByName(host)) {
                if (isPrivateAddress(address)) {
                    return true;
                }
            }
            return false;
        } catch (UnknownHostException exception) {
            return true;
        }
    }

    private static boolean isPrivateAddress(InetAddress address) {
        if (address.isAnyLocalAddress()
                || address.isLoopbackAddress()
                || address.isLinkLocalAddress()
                || address.isSiteLocalAddress()
                || address.isMulticastAddress()) {
            return true;
        }
        byte[] bytes = address.getAddress();
        // IPv6 唯一本地地址 fc00::/7
        return bytes.length == 16 && (bytes[0] & 0xfe) == 0xfc;
    }
}