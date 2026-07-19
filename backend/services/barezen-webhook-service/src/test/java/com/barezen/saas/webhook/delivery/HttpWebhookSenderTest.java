package com.barezen.saas.webhook.delivery;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.barezen.saas.webhook.delivery.HttpWebhookSender.TargetAddressPolicy;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.UnknownHostException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * HttpWebhookSender 单元测试。
 *
 * <p>用本地 HTTP 桩接收请求，地址解析由受控策略提供，测试过程不访问真实网络。</p>
 */
class HttpWebhookSenderTest {

    private static final String SECRET = "0123456789abcdef";
    private static final String HOST = "webhook.invalid";
    private static final String PAYLOAD = "{\"orderId\":\"A1\"}";
    private static final InetAddress PRIVATE = address("10.1.2.3");

    private HttpServer server;
    private final Stub stub = new Stub();

    @BeforeEach
    void startServer() throws Exception {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 16);
        server.createContext("/", stub::handle);
        server.setExecutor(Executors.newCachedThreadPool());
        server.start();
    }

    @AfterEach
    void stopServer() {
        server.stop(0);
    }

    @Test
    void rejectsPrivateTargetBeforeConnecting() {
        HttpWebhookSender sender = sender(false, resolvesTo(List.of(PRIVATE)));

        DeliveryResult result = sender.send(target("http://" + HOST + ":" + port() + "/hook"));

        assertFalse(result.success());
        assertNull(result.responseStatus());
        assertEquals("目标地址不被允许", result.errorMessage());
        assertEquals(0, stub.requestCount, "私网目标必须在建连前被拒绝");
    }

    @Test
    void rejectsUnresolvableTargetBeforeConnecting() {
        HttpWebhookSender sender = sender(false, unresolvable());

        DeliveryResult result = sender.send(target("http://" + HOST + "/hook"));

        assertFalse(result.success());
        assertEquals("目标地址不被允许", result.errorMessage());
        assertEquals(0, stub.requestCount);
    }

    @Test
    void attachesSignatureAndMetadataHeaders() {
        HttpWebhookSender sender = sender(true, resolvesTo(List.of()));

        DeliveryResult result = sender.send(target("http://127.0.0.1:" + port() + "/hook"));

        assertTrue(result.success(), result.errorMessage());
        assertEquals(200, result.responseStatus());
        assertEquals(PAYLOAD, stub.body);
        assertEquals("evt-0001", stub.eventId);
        assertEquals("order.created", stub.eventType);
        assertEquals("application/json", stub.contentType);
        String expected = WebhookSignatures.sign(SECRET, stub.timestamp,
                "evt-0001", "order.created", PAYLOAD);
        assertEquals(expected, stub.signature, "签名头必须覆盖时间戳、事件与 payload");
    }

    @Test
    void non2xxResponseIsRecordedAsFailure() {
        stub.responseStatus = 503;
        HttpWebhookSender sender = sender(true, resolvesTo(List.of()));

        DeliveryResult result = sender.send(target("http://127.0.0.1:" + port() + "/hook"));

        assertFalse(result.success());
        assertEquals(503, result.responseStatus());
        assertEquals("目标返回非成功状态", result.errorMessage());
    }

    @Test
    void timeoutIsRecordedAsFailure() {
        stub.responseDelayMs = 2000;
        HttpWebhookSender sender = sender(true, resolvesTo(List.of()),
                Duration.ofMillis(200));

        DeliveryResult result = sender.send(target("http://127.0.0.1:" + port() + "/slow"));

        assertFalse(result.success());
        assertNull(result.responseStatus());
        assertEquals("投递请求失败", result.errorMessage());
        assertEquals(1, stub.requestCount, "请求确实发出后被超时中止");
    }

    @Test
    void invalidUrlFailsWithoutThrowing() {
        HttpWebhookSender sender = sender(true, resolvesTo(List.of()));

        DeliveryResult result = sender.send(target("not-a-url"));

        assertFalse(result.success());
        assertNull(result.responseStatus());
        assertEquals("目标地址不可用", result.errorMessage());
        assertEquals(0, stub.requestCount);
    }

    @Test
    void unreachableTargetFailsWithoutThrowing() {
        HttpWebhookSender sender = sender(true, resolvesTo(List.of()));

        DeliveryResult result = sender.send(target("http://127.0.0.1:9/hook"));

        assertFalse(result.success());
        assertNull(result.responseStatus());
        assertEquals("投递请求失败", result.errorMessage());
    }

    @Test
    void revalidatesAddressAtConnectTime() {
        // 预检解析到公网地址，建连时解析到内网地址：必须按内网拒绝，不能建连
        java.util.concurrent.atomic.AtomicInteger calls =
                new java.util.concurrent.atomic.AtomicInteger();
        TargetAddressPolicy.AddressLookup rebinding = host -> {
            if (calls.getAndIncrement() == 0) {
                return new InetAddress[]{address("203.0.113.9")};
            }
            return new InetAddress[]{PRIVATE};
        };
        HttpWebhookSender sender = sender(false, rebinding);

        DeliveryResult result = sender.send(target("http://" + HOST + ":" + port() + "/hook"));

        assertFalse(result.success());
        assertNull(result.responseStatus());
        assertEquals("目标地址不被允许", result.errorMessage());
        assertEquals(0, stub.requestCount, "重绑定后的内网地址不得建立连接");
    }

    private HttpWebhookSender sender(boolean allowPrivateTargets,
                                      TargetAddressPolicy.AddressLookup lookup) {
        return sender(allowPrivateTargets, lookup, Duration.ofSeconds(2));
    }

    private HttpWebhookSender sender(boolean allowPrivateTargets,
                                      TargetAddressPolicy.AddressLookup lookup,
                                      Duration timeout) {
        return new HttpWebhookSender(allowPrivateTargets, TargetAddressPolicy.of(lookup),
                timeout);
    }

    private static TargetAddressPolicy.AddressLookup resolvesTo(List<InetAddress> addresses) {
        InetAddress[] resolved = addresses.toArray(new InetAddress[0]);
        return host -> resolved;
    }

    private static TargetAddressPolicy.AddressLookup unresolvable() {
        return new TargetAddressPolicy.AddressLookup() {
            @Override
            public InetAddress[] resolve(String host) throws UnknownHostException {
                throw new UnknownHostException(host);
            }
        };
    }

    private int port() {
        return server.getAddress().getPort();
    }

    private static InetAddress address(String literal) {
        try {
            return InetAddress.getByName(literal);
        } catch (UnknownHostException exception) {
            throw new IllegalStateException("地址字面量不可解析: " + literal, exception);
        }
    }

    private static EndpointTarget target(String url) {
        return new EndpointTarget(url, SECRET, "evt-0001", "order.created", PAYLOAD);
    }

    /**
     * 记录收到的请求，并按用例配置返回状态码与响应延迟。
     */
    private static final class Stub {

        int responseStatus = 200;
        long responseDelayMs;
        int requestCount;
        String signature;
        String timestamp;
        String eventId;
        String eventType;
        String contentType;
        String body;

        void handle(HttpExchange exchange) throws IOException {
            requestCount++;
            signature = exchange.getRequestHeaders().getFirst("X-BareZen-Signature");
            timestamp = exchange.getRequestHeaders().getFirst("X-BareZen-Timestamp");
            eventId = exchange.getRequestHeaders().getFirst("X-BareZen-Event-Id");
            eventType = exchange.getRequestHeaders().getFirst("X-BareZen-Event-Type");
            contentType = exchange.getRequestHeaders().getFirst("Content-Type");
            body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            if (responseDelayMs > 0) {
                try {
                    TimeUnit.MILLISECONDS.sleep(responseDelayMs);
                } catch (InterruptedException exception) {
                    Thread.currentThread().interrupt();
                }
            }
            exchange.sendResponseHeaders(responseStatus, -1);
            exchange.close();
        }
    }
}