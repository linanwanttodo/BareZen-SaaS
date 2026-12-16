package com.barezen.saas.webhook.delivery;

import jakarta.annotation.PreDestroy;
import java.io.IOException;
import java.net.InetAddress;
import java.net.URI;
import java.net.UnknownHostException;
import java.time.Duration;
import java.time.Instant;
import org.apache.hc.client5.http.DnsResolver;
import org.apache.hc.client5.http.classic.methods.HttpPost;
import org.apache.hc.client5.http.config.RequestConfig;
import org.apache.hc.client5.http.impl.classic.CloseableHttpClient;
import org.apache.hc.client5.http.impl.classic.CloseableHttpResponse;
import org.apache.hc.client5.http.impl.classic.HttpClients;
import org.apache.hc.client5.http.impl.io.PoolingHttpClientConnectionManagerBuilder;
import org.apache.hc.core5.http.ContentType;
import org.apache.hc.core5.http.io.entity.EntityUtils;
import org.apache.hc.core5.http.io.entity.StringEntity;
import org.apache.hc.core5.util.Timeout;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * 基于 Apache HttpClient 的真实投递实现。
 *
 * <p>默认拒绝 localhost、回环、链路本地、私网与 IPv6 唯一本地目标，可通过
 * {@code barezen.webhook.allow-private-targets=true} 放开。失败只记录安全文案，
 * 不读取响应体，也不把目标地址或主机名写入错误信息。</p>
 *
 * <p>地址校验通过客户端 DNS 解析器在**建连时**执行：解析与连接使用同一次
 * 解析结果，DNS 重绑定无法把已校验的公网地址换成内网地址。HTTPS 的 SNI 与
 * 证书主机名校验仍按原主机名进行。重定向与自动重试关闭，避免绕过校验的二次连接。</p>
 */
@Component
public class HttpWebhookSender implements WebhookSender {

    private static final Duration TIMEOUT = Duration.ofSeconds(5);
    private static final String EVENT_ID_HEADER = "X-BareZen-Event-Id";
    private static final String EVENT_TYPE_HEADER = "X-BareZen-Event-Type";
    private static final String TIMESTAMP_HEADER = "X-BareZen-Timestamp";
    private static final String SIGNATURE_HEADER = "X-BareZen-Signature";

    private final CloseableHttpClient httpClient;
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
        this.httpClient = HttpClients.custom()
                .setConnectionManager(PoolingHttpClientConnectionManagerBuilder.create()
                        .setDnsResolver(resolver(policy, allowPrivateTargets))
                        .build())
                .disableRedirectHandling()
                .disableAutomaticRetries()
                .setDefaultRequestConfig(RequestConfig.custom()
                        .setConnectTimeout(Timeout.ofMilliseconds(timeout.toMillis()))
                        .setResponseTimeout(Timeout.ofMilliseconds(timeout.toMillis()))
                        .build())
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
        if (!isHttpUri(uri)) {
            return DeliveryResult.failure(null, "目标地址不可用");
        }
        String timestamp = String.valueOf(Instant.now().getEpochSecond());
        String signature = WebhookSignatures.sign(target.secret(), timestamp,
                target.eventId(), target.eventType(), target.payload());
        HttpPost request;
        try {
            request = new HttpPost(uri);
            request.setHeader("Content-Type", "application/json");
            request.setHeader(EVENT_ID_HEADER, target.eventId());
            request.setHeader(EVENT_TYPE_HEADER, target.eventType());
            request.setHeader(TIMESTAMP_HEADER, timestamp);
            request.setHeader(SIGNATURE_HEADER, signature);
            request.setEntity(new StringEntity(target.payload(), ContentType.APPLICATION_JSON));
        } catch (IllegalArgumentException exception) {
            return DeliveryResult.failure(null, "目标地址不可用");
        }

        // 先做一次快速判定给出明确文案；真正的防线是建连时的 DNS 解析器
        if (!allowPrivateTargets && policy.hasDisallowedAddress(uri.getHost())) {
            return DeliveryResult.failure(null, "目标地址不被允许");
        }

        try (CloseableHttpResponse response = httpClient.execute(request)) {
            int status = response.getCode();
            EntityUtils.consumeQuietly(response.getEntity());
            if (status >= 200 && status < 300) {
                return DeliveryResult.success(status);
            }
            return DeliveryResult.failure(status, "目标返回非成功状态");
        } catch (IOException exception) {
            if (hasUnknownHostCause(exception)) {
                return DeliveryResult.failure(null, "目标地址不被允许");
            }
            return DeliveryResult.failure(null, "投递请求失败");
        }
    }

    @PreDestroy
    public void close() throws IOException {
        httpClient.close();
    }

    private static DnsResolver resolver(TargetAddressPolicy policy, boolean allowPrivateTargets) {
        return new DnsResolver() {
            @Override
            public InetAddress[] resolve(String host) throws UnknownHostException {
                return allowPrivateTargets
                        ? InetAddress.getAllByName(host)
                        : policy.resolveAllowed(host);
            }

            @Override
            public String resolveCanonicalHostname(String host) {
                // 不做反向解析，避免额外的 DNS 查询
                return host;
            }
        };
    }

    /**
     * 只接受带主机名的 http/https 绝对地址，拒绝相对地址与其他协议。
     */
    private static boolean isHttpUri(URI uri) {
        if (!uri.isAbsolute() || uri.getHost() == null || uri.getHost().isBlank()) {
            return false;
        }
        String scheme = uri.getScheme();
        return scheme != null
                && ("http".equalsIgnoreCase(scheme) || "https".equalsIgnoreCase(scheme));
    }

    private static boolean hasUnknownHostCause(Throwable error) {
        Throwable current = error;
        while (current != null) {
            if (current instanceof UnknownHostException) {
                return true;
            }
            current = current.getCause();
        }
        return false;
    }

    /**
     * 投递目标的地址安全策略。
     *
     * <p>解析结果按"任一命中即拒绝"判定：主机名可能同时返回公网与内网地址，
     * 只看第一个结果会放过内网地址。无法解析、解析为空一律按不安全处理。</p>
     */
    /**
     * 是否属于回环、内网、链路本地或保留网段；Webhook 出站必须拒绝这些目标。
     *
     * <p>除 JDK 内置判断外，显式覆盖 0.0.0.0/8、100.64/10（含云元数据地址）、
     * 192.0.0.0/24、198.18/15 与 240/4。</p>
     */
    static boolean isPrivateAddress(InetAddress address) {
        if (address == null
                || address.isAnyLocalAddress()
                || address.isLoopbackAddress()
                || address.isLinkLocalAddress()
                || address.isSiteLocalAddress()
                || address.isMulticastAddress()) {
            return true;
        }
        byte[] bytes = address.getAddress();
        if (bytes.length == 16) {
            // IPv6 唯一本地地址 fc00::/7
            return (bytes[0] & 0xfe) == 0xfc;
        }
        int b0 = bytes[0] & 0xff;
        int b1 = bytes[1] & 0xff;
        if (b0 == 0) {
            return true;
        }
        if (b0 == 100 && (b1 & 0xc0) == 64) {
            return true;
        }
        if (b0 == 192 && b1 == 0 && (bytes[2] & 0xff) == 0) {
            return true;
        }
        if (b0 == 198 && (b1 == 18 || b1 == 19)) {
            return true;
        }
        return b0 >= 240;
    }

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
         * 建连时的地址解析：只返回全部通过校验的地址，否则抛出 UnknownHostException
         * 阻止连接。解析结果直接用于连接，重绑定无法在该窗口内替换地址。
         */
        InetAddress[] resolveAllowed(String host) throws UnknownHostException {
            String normalized = stripZone(host);
            if (normalized == null || normalized.isEmpty()) {
                throw new UnknownHostException(host);
            }
            InetAddress[] addresses = lookup.resolve(normalized);
            if (addresses.length == 0) {
                throw new UnknownHostException(host);
            }
            for (InetAddress address : addresses) {
                if (isPrivateAddress(address)) {
                    throw new UnknownHostException(host);
                }
            }
            return addresses;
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
            return HttpWebhookSender.isPrivateAddress(address);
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
