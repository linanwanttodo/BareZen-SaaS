package com.barezen.saas.gateway.error;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.mock.http.server.reactive.MockServerHttpRequest;
import org.springframework.mock.web.server.MockServerWebExchange;
import org.springframework.web.server.ResponseStatusException;

class GatewayErrorWebExceptionHandlerTest {

    private final GatewayErrorWebExceptionHandler handler = new GatewayErrorWebExceptionHandler();

    @Test
    void notFoundReturnsUnifiedErrorBody() {
        MockServerWebExchange exchange = MockServerWebExchange.from(
                MockServerHttpRequest.get("/missing").build());

        handler.handle(exchange, new ResponseStatusException(HttpStatus.NOT_FOUND)).block();

        assertEquals(HttpStatus.NOT_FOUND, exchange.getResponse().getStatusCode());
        String body = exchange.getResponse().getBodyAsString().block();
        assertTrue(body != null && body.contains("\"COMMON_NOT_FOUND\""));
        assertTrue(body.contains("\"data\":null"));
    }

    @Test
    void downstreamUnavailableMapsToServiceUnavailable() {
        MockServerWebExchange exchange = MockServerWebExchange.from(
                MockServerHttpRequest.get("/admin-api/v1/tenants").build());

        handler.handle(exchange,
                new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE)).block();

        assertEquals(HttpStatus.SERVICE_UNAVAILABLE, exchange.getResponse().getStatusCode());
        String body = exchange.getResponse().getBodyAsString().block();
        assertTrue(body != null && body.contains("COMMON_SERVICE_UNAVAILABLE"));
    }

    @Test
    void connectionFailureMapsToServiceUnavailable() {
        MockServerWebExchange exchange = MockServerWebExchange.from(
                MockServerHttpRequest.get("/admin-api/v1/tenants").build());

        handler.handle(exchange, new java.net.ConnectException("connection refused")).block();

        assertEquals(HttpStatus.SERVICE_UNAVAILABLE, exchange.getResponse().getStatusCode());
        String body = exchange.getResponse().getBodyAsString().block();
        assertTrue(body != null && body.contains("COMMON_SERVICE_UNAVAILABLE"));
    }

    @Test
    void unknownErrorDoesNotLeakDetails() {
        MockServerWebExchange exchange = MockServerWebExchange.from(
                MockServerHttpRequest.get("/admin-api/v1/tenants").build());

        handler.handle(exchange, new IllegalStateException("database password=secret")).block();

        assertEquals(HttpStatus.INTERNAL_SERVER_ERROR,
                exchange.getResponse().getStatusCode());
        String body = exchange.getResponse().getBodyAsString().block();
        assertTrue(body != null && body.contains("COMMON_INTERNAL_ERROR"));
        assertTrue(!body.contains("database password"));
    }
}