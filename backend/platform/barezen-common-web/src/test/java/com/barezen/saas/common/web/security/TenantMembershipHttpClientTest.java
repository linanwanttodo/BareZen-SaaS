package com.barezen.saas.common.web.security;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.barezen.saas.common.web.MdcKeys;
import com.sun.net.httpserver.Headers;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;

/**
 * 租户成员校验客户端透传 trace 上下文。
 */
class TenantMembershipHttpClientTest {

    private HttpServer server;
    private final AtomicReference<Headers> capturedHeaders = new AtomicReference<>();

    @BeforeEach
    void startServer() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            capturedHeaders.set(exchange.getRequestHeaders());
            exchange.sendResponseHeaders(200, -1);
            exchange.close();
        });
        server.start();
    }

    @AfterEach
    void stopServer() {
        MDC.clear();
        if (server != null) {
            server.stop(0);
        }
    }

    @Test
    void propagatesTraceContextOnMembershipCheck() {
        MDC.put(MdcKeys.TRACE_ID, "4bf92f3577b34da6a3ce929d0e0e4736");
        MDC.put(MdcKeys.SPAN_ID, "00f067aa0ba902b7");
        MDC.put(MdcKeys.REQUEST_ID, "req-membership-1");
        TenantMembershipHttpClient client = new TenantMembershipHttpClient(
                "http://127.0.0.1:" + server.getAddress().getPort(), "internal-token");

        assertTrue(client.isMember(UUID.randomUUID(), UUID.randomUUID()));

        assertEquals("00-4bf92f3577b34da6a3ce929d0e0e4736-00f067aa0ba902b7-01",
                capturedHeaders.get().getFirst("traceparent"));
        assertEquals("req-membership-1", capturedHeaders.get().getFirst("X-Request-Id"));
    }
}
