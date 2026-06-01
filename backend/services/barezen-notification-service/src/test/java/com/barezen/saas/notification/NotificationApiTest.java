package com.barezen.saas.notification;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.barezen.saas.notification.delivery.DeliveryResult;
import com.barezen.saas.notification.delivery.NotificationProvider;
import com.barezen.saas.notification.delivery.NotificationRequest;
import com.barezen.saas.notification.message.NotificationMessageEntity;
import com.barezen.saas.notification.message.NotificationMessageRepository;
import com.barezen.saas.notification.service.NotificationRules;
import com.barezen.saas.notification.service.NotificationService;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

/**
 * Notification 真实端口接口测试。
 *
 * <p>使用 H2 内存库并由 JPA 建表，Flyway 在测试中关闭；发送由 FakeNotificationProvider
 * 完成，不发起外部请求。</p>
 */
@SpringBootTest(
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {
                "spring.profiles.active=dev",
                "spring.cloud.nacos.discovery.enabled=false",
                "spring.cloud.nacos.config.enabled=false",
                "spring.config.import=",
                "spring.flyway.enabled=false",
                "spring.jpa.hibernate.ddl-auto=create-drop",
                "spring.jpa.open-in-view=false",
                "spring.datasource.url=jdbc:h2:mem:notificationapi;MODE=PostgreSQL;DB_CLOSE_DELAY=-1",
                "spring.datasource.driver-class-name=org.h2.Driver",
                "spring.datasource.username=sa",
                "spring.datasource.password=",
                "spring.rabbitmq.listener.simple.auto-startup=false",
                "barezen.notification.events-enabled=false",
                "management.health.rabbit.enabled=false",
                "management.endpoint.health.group.readiness.include=readinessState,db",
                "management.server.port=0",
                "barezen.security.trust-incoming-trace-parent=false"
        })
class NotificationApiTest {

    private static final ObjectMapper MAPPER = JsonMapper.builder().build();
    private static final String BASE = "/internal-api/v1/notifications";

    private final HttpClient httpClient = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(5))
            .build();

    @LocalServerPort
    private int serverPort;

    @Autowired
    private FakeNotificationProvider fakeProvider;

    @Autowired
    private NotificationMessageRepository messageRepository;

    @Autowired
    private NotificationService notificationService;

    @BeforeEach
    void resetProvider() {
        fakeProvider.reset();
    }

    @Test
    void createsTemplate() throws Exception {
        String code = uniqueCode("tpl");

        HttpResponse<String> response = post(BASE + "/templates",
                templateBody(code, "EMAIL", "欢迎邮件", "欢迎使用 BareZen"));

        assertEquals(200, response.statusCode(), response.body());
        Map<String, Object> data = dataOf(response.body());
        assertNotNull(data.get("id"));
        assertEquals(code, data.get("code"));
        assertEquals("EMAIL", data.get("channel"));
        assertEquals("欢迎邮件", data.get("subject"));
        assertEquals("欢迎使用 BareZen", data.get("body"));
        assertNotNull(data.get("createdAt"));
    }

    @Test
    void duplicateTemplateCodeReturnsConflict() throws Exception {
        String code = uniqueCode("dup");
        String body = templateBody(code, "EMAIL", "主题", "正文");
        assertEquals(200, post(BASE + "/templates", body).statusCode());

        HttpResponse<String> response = post(BASE + "/templates", body);

        assertEquals(409, response.statusCode(), response.body());
        assertEquals("COMMON_CONFLICT", errorOf(response.body()).get("code"));
    }

    @Test
    void invalidChannelReturnsInvalidArgument() throws Exception {
        HttpResponse<String> response = post(BASE + "/templates",
                templateBody(uniqueCode("sms"), "SMS", "主题", "正文"));

        assertEquals(400, response.statusCode(), response.body());
        Map<String, Object> error = errorOf(response.body());
        assertEquals("COMMON_INVALID_ARGUMENT", error.get("code"));
        assertTrue(detailsOf(error).containsKey("channel"));
    }

    @Test
    void queriesTemplateByCodeAndListsSorted() throws Exception {
        String first = uniqueCode("a");
        String second = uniqueCode("b");
        assertEquals(200, post(BASE + "/templates",
                templateBody(second, "EMAIL", "第二个", "正文二")).statusCode());
        assertEquals(200, post(BASE + "/templates",
                templateBody(first, "EMAIL", "第一个", "正文一")).statusCode());

        HttpResponse<String> single = get(BASE + "/templates/" + first);
        assertEquals(200, single.statusCode(), single.body());
        Map<String, Object> data = dataOf(single.body());
        assertEquals(first, data.get("code"));
        assertEquals("第一个", data.get("subject"));
        assertEquals("正文一", data.get("body"));

        HttpResponse<String> list = get(BASE + "/templates?page=0&size=100");
        assertEquals(200, list.statusCode(), list.body());
        List<Map<String, Object>> templates = dataListOf(list.body());
        List<String> codes = templates.stream()
                .map(template -> String.valueOf(template.get("code")))
                .toList();
        assertEquals(codes.stream().sorted().toList(), codes);
        assertTrue(codes.contains(first));
        assertTrue(codes.contains(second));
    }

    @Test
    void paginatesTemplates() throws Exception {
        assertEquals(200, post(BASE + "/templates",
                templateBody(uniqueCode("page-a"), "EMAIL", "分页甲", "正文甲")).statusCode());
        assertEquals(200, post(BASE + "/templates",
                templateBody(uniqueCode("page-b"), "EMAIL", "分页乙", "正文乙")).statusCode());

        HttpResponse<String> response = get(BASE + "/templates?page=0&size=1");

        assertEquals(200, response.statusCode(), response.body());
        assertEquals("1", response.headers().firstValue("X-Page-Size").orElse(null));
        assertEquals("0", response.headers().firstValue("X-Page").orElse(null));
        assertEquals(1, dataListOf(response.body()).size());
        assertTrue(Long.parseLong(response.headers().firstValue("X-Total-Count")
                .orElse("0")) >= 2);
    }

    @Test
    void createsMessageWithPendingStatus() throws Exception {
        UUID tenantId = UUID.randomUUID();
        String code = createTemplate();

        HttpResponse<String> response = post(BASE + "/messages",
                messageBody(tenantId, "user@example.com", code, "{\"name\":\"A\"}"));

        assertEquals(200, response.statusCode(), response.body());
        Map<String, Object> data = dataOf(response.body());
        assertNotNull(data.get("id"));
        assertEquals(tenantId.toString(), data.get("tenantId"));
        assertEquals("user@example.com", data.get("recipient"));
        assertEquals(code, data.get("templateCode"));
        assertEquals("{\"name\":\"A\"}", data.get("payload"));
        assertEquals("PENDING", data.get("status"));
        assertNull(data.get("lastError"));
        assertNull(data.get("sentAt"));
    }

    @Test
    void invalidRecipientReturnsInvalidArgument() throws Exception {
        String code = createTemplate();

        HttpResponse<String> response = post(BASE + "/messages",
                messageBody(UUID.randomUUID(), "not-an-email", code, null));

        assertEquals(400, response.statusCode(), response.body());
        Map<String, Object> error = errorOf(response.body());
        assertEquals("COMMON_INVALID_ARGUMENT", error.get("code"));
        assertTrue(detailsOf(error).containsKey("recipient"));
    }

    @Test
    void missingTemplateReturnsNotFound() throws Exception {
        HttpResponse<String> response = post(BASE + "/messages",
                messageBody(UUID.randomUUID(), "user@example.com", uniqueCode("missing"), null));

        assertEquals(404, response.statusCode(), response.body());
        assertEquals("COMMON_NOT_FOUND", errorOf(response.body()).get("code"));
    }

    @Test
    void sendSucceedsAndMarksSent() throws Exception {
        String code = createTemplate();
        String messageId = createMessage(UUID.randomUUID(), "user@example.com", code, null);

        HttpResponse<String> response = post(BASE + "/messages/" + messageId + "/send", "");

        assertEquals(200, response.statusCode(), response.body());
        Map<String, Object> data = dataOf(response.body());
        assertEquals("SENT", data.get("status"));
        assertNotNull(data.get("sentAt"));
        assertNull(data.get("lastError"));
        assertEquals(1, fakeProvider.sendCount());
        NotificationRequest request = fakeProvider.lastRequest();
        assertEquals(code, request.templateCode());
        assertEquals("user@example.com", request.recipient());
        assertEquals("主题", request.subject());
        assertEquals("正文", request.body());
    }

    @Test
    void sendFailureMarksFailedWithSafeError() throws Exception {
        String code = createTemplate();
        String messageId = createMessage(UUID.randomUUID(), "user@example.com", code, "secret-payload");
        fakeProvider.failNext(1);

        HttpResponse<String> response = post(BASE + "/messages/" + messageId + "/send", "");

        assertEquals(200, response.statusCode(), response.body());
        Map<String, Object> data = dataOf(response.body());
        assertEquals("FAILED", data.get("status"));
        assertNull(data.get("sentAt"));
        assertEquals("模拟发送失败", data.get("lastError"));
        assertFalse(response.body().contains("Exception"));
    }

    @Test
    void sendingSentMessageReturnsConflict() throws Exception {
        String code = createTemplate();
        String messageId = createMessage(UUID.randomUUID(), "user@example.com", code, null);
        assertEquals(200, post(BASE + "/messages/" + messageId + "/send", "").statusCode());

        HttpResponse<String> response = post(BASE + "/messages/" + messageId + "/send", "");

        assertEquals(409, response.statusCode(), response.body());
        assertEquals("COMMON_CONFLICT", errorOf(response.body()).get("code"));
        assertEquals(1, fakeProvider.sendCount());
    }

    @Test
    void failedMessageCanBeSentAgain() throws Exception {
        String code = createTemplate();
        String messageId = createMessage(UUID.randomUUID(), "user@example.com", code, null);
        fakeProvider.failNext(1);
        assertEquals("FAILED", dataOf(post(BASE + "/messages/" + messageId + "/send", "")
                .body()).get("status"));

        HttpResponse<String> response = post(BASE + "/messages/" + messageId + "/send", "");

        assertEquals(200, response.statusCode(), response.body());
        Map<String, Object> data = dataOf(response.body());
        assertEquals("SENT", data.get("status"));
        assertNotNull(data.get("sentAt"));
        assertNull(data.get("lastError"));
        assertEquals(2, fakeProvider.sendCount());
    }

    @Test
    void listsMessagesByTenantInDescendingOrder() throws Exception {
        UUID tenantId = UUID.randomUUID();
        String code = createTemplate();
        createMessage(tenantId, "first@example.com", code, null);
        Thread.sleep(5);
        String latestId = createMessage(tenantId, "second@example.com", code, null);

        HttpResponse<String> response = get(BASE + "/messages?tenantId=" + tenantId);

        assertEquals(200, response.statusCode(), response.body());
        List<Map<String, Object>> messages = dataListOf(response.body());
        assertEquals(2, messages.size());
        assertEquals(latestId, messages.get(0).get("id"));
        assertEquals("second@example.com", messages.get(0).get("recipient"));
        assertEquals("2", response.headers().firstValue("X-Total-Count").orElse(null));

        HttpResponse<String> firstPage = get(BASE + "/messages?tenantId=" + tenantId
                + "&page=0&size=1");
        HttpResponse<String> secondPage = get(BASE + "/messages?tenantId=" + tenantId
                + "&page=1&size=1");
        assertEquals(1, dataListOf(firstPage.body()).size());
        assertEquals(1, dataListOf(secondPage.body()).size());
        assertEquals("1", firstPage.headers().firstValue("X-Page-Size").orElse(null));
    }

    @Test
    void unknownMessageReturnsNotFound() throws Exception {
        HttpResponse<String> response = get(BASE + "/messages/" + UUID.randomUUID());

        assertEquals(404, response.statusCode(), response.body());
        assertEquals("COMMON_NOT_FOUND", errorOf(response.body()).get("code"));
    }

    private String createTemplate() throws Exception {
        String code = uniqueCode("tpl");
        HttpResponse<String> response = post(BASE + "/templates",
                templateBody(code, "EMAIL", "主题", "正文"));
        assertEquals(200, response.statusCode(), response.body());
        return code;
    }

    private String createMessage(UUID tenantId, String recipient, String templateCode,
                                 String payload) throws Exception {
        HttpResponse<String> response = post(BASE + "/messages",
                messageBody(tenantId, recipient, templateCode, payload));
        assertEquals(200, response.statusCode(), response.body());
        return String.valueOf(dataOf(response.body()).get("id"));
    }

    private static String uniqueCode(String prefix) {
        return prefix + "-" + UUID.randomUUID().toString().replace("-", "").substring(0, 10);
    }

    @Test
    void recoveryUsesSendingStartedAtInsteadOfCreatedAt() {
        Instant now = Instant.now();
        NotificationMessageEntity fresh = messageRepository.save(sendingMessage(
                now.minusSeconds(3600), now.minusSeconds(30)));
        NotificationMessageEntity stale = messageRepository.save(sendingMessage(
                now.minusSeconds(3600), now.minusSeconds(1200)));

        notificationService.recoverStaleSending();

        assertEquals(NotificationRules.MESSAGE_SENDING,
                messageRepository.findById(fresh.getId()).orElseThrow().getStatus());
        NotificationMessageEntity recovered = messageRepository.findById(stale.getId())
                .orElseThrow();
        assertEquals(NotificationRules.MESSAGE_FAILED, recovered.getStatus());
        assertEquals("发送超时", recovered.getLastError());
    }

    private static NotificationMessageEntity sendingMessage(Instant createdAt,
                                                            Instant sendingStartedAt) {
        NotificationMessageEntity message = new NotificationMessageEntity();
        message.setId(UUID.randomUUID());
        message.setTenantId(UUID.randomUUID());
        message.setRecipient("recover@example.com");
        message.setTemplateCode("payment-receipt");
        message.setStatus(NotificationRules.MESSAGE_SENDING);
        message.setCreatedAt(createdAt);
        message.setSendingStartedAt(sendingStartedAt);
        return message;
    }

    private HttpResponse<String> post(String path, String body) throws Exception {
        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create("http://127.0.0.1:" + serverPort + path))
                .timeout(Duration.ofSeconds(10))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(body, StandardCharsets.UTF_8))
                .build();
        return httpClient.send(request, HttpResponse.BodyHandlers.ofString());
    }

    private HttpResponse<String> get(String path) throws Exception {
        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create("http://127.0.0.1:" + serverPort + path))
                .timeout(Duration.ofSeconds(10))
                .GET()
                .build();
        return httpClient.send(request, HttpResponse.BodyHandlers.ofString());
    }

    private static String templateBody(String code, String channel, String subject, String body)
            throws Exception {
        Map<String, Object> request = new LinkedHashMap<>();
        request.put("code", code);
        request.put("channel", channel);
        request.put("subject", subject);
        request.put("body", body);
        return MAPPER.writeValueAsString(request);
    }

    private static String messageBody(UUID tenantId, String recipient, String templateCode,
                                      String payload) throws Exception {
        Map<String, Object> request = new LinkedHashMap<>();
        request.put("tenantId", tenantId.toString());
        request.put("recipient", recipient);
        request.put("templateCode", templateCode);
        if (payload != null) {
            request.put("payload", payload);
        }
        return MAPPER.writeValueAsString(request);
    }

    private static Map<String, Object> dataOf(String body) {
        Map<String, Object> root = parse(body);
        Map<String, Object> data = mapOf(root.get("data"));
        assertNotNull(data, "响应缺少 data: " + body);
        return data;
    }

    private static List<Map<String, Object>> dataListOf(String body) {
        Map<String, Object> root = parse(body);
        Object data = root.get("data");
        assertTrue(data instanceof List<?>, "期望列表: " + body);
        return mapListOf(data);
    }

    private static Map<String, Object> errorOf(String body) {
        Map<String, Object> root = parse(body);
        Map<String, Object> error = mapOf(root.get("error"));
        assertNotNull(error, "响应缺少 error: " + body);
        return error;
    }

    private static Map<String, Object> detailsOf(Map<String, Object> error) {
        Map<String, Object> details = mapOf(error.get("details"));
        assertNotNull(details, "错误缺少 details: " + error);
        return details;
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> mapOf(Object value) {
        return value instanceof Map<?, ?> ? (Map<String, Object>) value : null;
    }

    @SuppressWarnings("unchecked")
    private static List<Map<String, Object>> mapListOf(Object value) {
        assertTrue(value instanceof List<?>, "期望列表: " + value);
        return (List<Map<String, Object>>) value;
    }

    private static Map<String, Object> parse(String body) {
        return MAPPER.readValue(body, new TypeReference<Map<String, Object>>() {
        });
    }

    @TestConfiguration
    static class FakeProviderConfiguration {

        @Bean
        @Primary
        FakeNotificationProvider fakeNotificationProvider() {
            return new FakeNotificationProvider();
        }
    }

    static class FakeNotificationProvider implements NotificationProvider {

        private final AtomicInteger failuresRemaining = new AtomicInteger();
        private final List<NotificationRequest> requests = new CopyOnWriteArrayList<>();

        void failNext(int count) {
            failuresRemaining.set(count);
        }

        void reset() {
            failuresRemaining.set(0);
            requests.clear();
        }

        int sendCount() {
            return requests.size();
        }

        NotificationRequest lastRequest() {
            assertFalse(requests.isEmpty(), "没有发送记录");
            return requests.get(requests.size() - 1);
        }

        @Override
        public DeliveryResult send(NotificationRequest request) {
            requests.add(request);
            int previous = failuresRemaining.getAndUpdate(
                    current -> current > 0 ? current - 1 : 0);
            if (previous > 0) {
                return DeliveryResult.failure("模拟发送失败");
            }
            return DeliveryResult.ok();
        }
    }
}