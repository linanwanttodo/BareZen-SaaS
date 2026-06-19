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
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * 基于 JDK HttpClient 的真实投递实现。
 *
 * <p>默认拒绝 localhost、回环、链路本地、私网与 IPv6 唯一本地目标，可通过
 * {@code barezen.webhook.allow-private-targets=true} 放开。失败只记录安全文案，
 * 不读取响应体，也不把目标地址或主机名写入错误信息。</p>
 *
 * <p>地址安全校验放在请求构造完成之后、发起连接之前（见
 * {@link TargetAddressPolicy}），以缩短"校验"与"建连"之间的时间窗。
 * 该 JDK 的 HttpClient 没有可注入的地址解析器（不存在 {@code InetAddressResolver}
 * 与 {@code HttpClient.Builder.resolver()}），客户端建连时会自行再做一次 DNS 解析，
 * 因此无法把校验通过的那个 IP 固定为实际建连地址，DNS 重绑定窗口无法完全消除。
 * 固定 IP 建连在现有客户端抽象下不可行：改写 URI 主机为 IP 字面量会丢失原始主机名，
 * HTTP 的 Host 头是受限头无法自行设置，HTTPS 的 SNI 与证书主机名校验也会随之失效，
 * 会直接破坏 HTTPS 投递；进程内 SOCKS 代理虽能兼顾 SNI，但会让所有投递经过自建代理，
 * 可用性问题大于该窗口本身的风险。故此处保持连接前校验并显式记录该局限。</p>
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
    private final TargetAddressPolicy policy;
    private final Duration timeout;

    @Autowired
    public HttpWebhookSender(
            @Value("${barezen.webhook.allow-private-targets:false}") boolean allowPrivateTargets) {
        this(allowPrivateTargets, TargetAddressPolicy.system(), TIMEOUT);
    }

    HttpWebhookSender(boolean allowPrivateTargets, TargetAddressPolicy policy, Duration timeout) {
        this.allowPrivateTargets = allowPrivateTargets;
        this.policy = policy;
        this.timeout = timeout;
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(timeout)
                .build();
    }

    @Override
    public DeliveryResult send(EndpointTarget target) {
        URI uri;
        try {
            uri = URI.create(target.url());
        } catch (IllegalArgumentException exception) {
            return DeliveryResult.failure(null, "目标地址不可用");
        }
        String timestamp = String.valueOf(Instant.now().getEpochSecond());
        String signature = WebhookSignatures.sign(target.secret(), timestamp,
                target.eventId(), target.eventType(), target.payload());
        HttpRequest request;
        try {
            request = HttpRequest.newBuilder()
                    .uri(uri)
                    .timeout(timeout)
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

        // 校验紧贴建连执行：此前不做任何耗时工作，避免拉长 DNS 重绑定窗口
        if (!allowPrivateTargets && policy.hasDisallowedAddress(uri.getHost())) {
            return DeliveryResult.failure(null, "目标地址不被允许");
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

    /**
     * 投递目标的地址安全策略。
     *
     * <p>解析结果按"任一命中即拒绝"判定：主机名可能同时返回公网与内网地址，
     * 只看第一个结果会放过内网地址。无法解析、解析为空一律按不安全处理。</p>
     */
    public static final class TargetAddressPolicy {

        private final AddressLookup lookup;

        private TargetAddressPolicy(AddressLookup lookup) {
            this.lookup = lookup;
        }

        static TargetAddressPolicy system() {
            return new TargetAddressPolicy(host -> InetAddress.getAllByName(host));
        }

        static TargetAddressPolicy of(AddressLookup lookup) {
            return new TargetAddressPolicy(lookup);
        }

        /**
         * 主机名为空、无法解析或任一解析结果受限均返回 true。
         */
        public boolean hasDisallowedAddress(String host) {
            String normalized = stripZone(host);
            if (normalized == null || normalized.isEmpty()) {
                return true;
            }
            if ("localhost".equals(normalized) || normalized.endsWith(".localhost")) {
                return true;
            }
            InetAddress[] addresses;
            try {
                addresses = lookup.resolve(normalized);
            } catch (UnknownHostException exception) {
                return true;
            }
            if (addresses.length == 0) {
                return true;
            }
            for (InetAddress address : addresses) {
                if (isPrivateAddress(address)) {
                    return true;
                }
            }
            return false;
        }

        /**
         * URI 的 host 可能带 IPv6 方括号与 zone 后缀，去掉后再做地址判定。
         */
        private static String stripZone(String host) {
            if (host == null) {
                return null;
            }
            String normalized = host.trim().toLowerCase();
            if (normalized.startsWith("[") && normalized.endsWith("]")) {
                normalized = normalized.substring(1, normalized.length() - 1);
            }
            int zone = normalized.indexOf('%');
            return zone >= 0 ? normalized.substring(0, zone) : normalized;
        }

        private static boolean isPrivateAddress(InetAddress address) {
            if (address == null
                    || address.isAnyLocalAddress()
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

        /**
         * 地址解析来源。生产实现走系统 DNS，测试可替换为受控结果。
         */
        @FunctionalInterface
        interface AddressLookup {

            InetAddress[] resolve(String host) throws UnknownHostException;
        }
    }
}