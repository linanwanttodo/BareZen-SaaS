package com.barezen.saas.identity;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.barezen.saas.identity.auth.JwtClaims;
import com.barezen.saas.identity.auth.JwtService;
import com.barezen.saas.identity.auth.VerificationMail;
import com.barezen.saas.identity.auth.VerificationNotifier;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

/**
 * Identity 真实端口接口测试。
 *
 * <p>使用 H2 内存库并由 JPA 建表，Flyway 在测试中关闭，不依赖外部 PostgreSQL。</p>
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
                "spring.datasource.url=jdbc:h2:mem:identityapi;MODE=PostgreSQL;DB_CLOSE_DELAY=-1",
                "spring.datasource.driver-class-name=org.h2.Driver",
                "spring.datasource.username=sa",
                "spring.datasource.password=",
                "management.server.port=0",
                "barezen.security.trust-incoming-trace-parent=false",
                "barezen.identity.jwt-secret=test-identity-jwt-secret-0123456789abcdef"
        })
@Import(IdentityApiTest.RecordingNotifierConfig.class)
class IdentityApiTest {

    private static final ObjectMapper MAPPER = JsonMapper.builder().build();

    private final HttpClient httpClient = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(5))
            .build();

    @LocalServerPort
    private int serverPort;

    @Autowired
    private JwtService jwtService;

    @Autowired
    private RecordingVerificationNotifier verificationNotifier;

    @Test
    void createsUserAndReturnsSafeView() throws Exception {
        String email = uniqueEmail("create");

        HttpResponse<String> response = post("/internal-api/v1/identity/users",
                createUserBody(email, "Passw0rd1"));

        assertEquals(200, response.statusCode(), response.body());
        Map<String, Object> data = dataOf(response.body());
        assertEquals(email, data.get("email"));
        assertEquals("Active User", data.get("displayName"));
        assertEquals("ACTIVE", data.get("status"));
        assertNotNull(data.get("id"));
        assertTrue(data.get("roles") instanceof List<?>);
        assertFalse(response.body().contains("password"));
        assertFalse(response.body().contains("$2a$"));
    }

    @Test
    void duplicateEmailReturnsConflict() throws Exception {
        String email = uniqueEmail("duplicate");
        assertEquals(200, post("/internal-api/v1/identity/users",
                createUserBody(email, "Passw0rd1")).statusCode());

        HttpResponse<String> second = post("/internal-api/v1/identity/users",
                createUserBody(email.toUpperCase(), "Passw0rd1"));

        assertEquals(409, second.statusCode(), second.body());
        Map<String, Object> error = errorOf(second.body());
        assertEquals("COMMON_CONFLICT", error.get("code"));
        assertFalse(second.body().contains("$2a$"));
    }

    @Test
    void weakPasswordReturnsInvalidArgument() throws Exception {
        HttpResponse<String> response = post("/internal-api/v1/identity/users",
                createUserBody(uniqueEmail("weak"), "abc123"));

        assertEquals(400, response.statusCode(), response.body());
        Map<String, Object> error = errorOf(response.body());
        assertEquals("COMMON_INVALID_ARGUMENT", error.get("code"));
        @SuppressWarnings("unchecked")
        Map<String, Object> details = (Map<String, Object>) error.get("details");
        assertTrue(details.containsKey("password"));
        assertFalse(response.body().contains("$2a$"));
    }

    @Test
    void loginReturnsParseableToken() throws Exception {
        String email = uniqueEmail("login");
        String password = "Password1";
        Map<String, Object> created = dataOf(post("/internal-api/v1/identity/users",
                createUserBody(email, password)).body());
        String userId = (String) created.get("id");

        HttpResponse<String> login = post("/platform-api/v1/auth/login", credentialsBody(email, password));

        assertEquals(200, login.statusCode(), login.body());
        Map<String, Object> data = dataOf(login.body());
        String accessToken = (String) data.get("accessToken");
        assertNotNull(accessToken);
        String refreshToken = (String) data.get("refreshToken");
        assertNotNull(refreshToken);
        assertEquals("Bearer", data.get("tokenType"));
        assertEquals(900, ((Number) data.get("expiresIn")).intValue());
        assertEquals(2592000, ((Number) data.get("refreshExpiresIn")).intValue());
        assertEquals(userId, data.get("userId"));
        assertEquals("Active User", data.get("displayName"));
        assertTrue(data.get("roles") instanceof List<?>);
        assertFalse(login.body().contains("password"));
        assertFalse(login.body().contains("$2a$"));

        JwtClaims claims = jwtService.parse(accessToken);
        assertEquals(userId, claims.subject());
        assertEquals("barezen-identity", claims.issuer());
        assertEquals("barezen-api", claims.audience());
    }

    @Test
    void refreshRotatesTokensAndRejectsReuse() throws Exception {
        String email = uniqueEmail("refresh");
        String password = "Password1";
        assertEquals(200, post("/internal-api/v1/identity/users",
                createUserBody(email, password)).statusCode());
        Map<String, Object> login = dataOf(
                post("/platform-api/v1/auth/login", credentialsBody(email, password)).body());
        String firstRefresh = (String) login.get("refreshToken");

        HttpResponse<String> refreshed = post("/platform-api/v1/auth/refresh",
                MAPPER.writeValueAsString(Map.of("refreshToken", firstRefresh)));

        assertEquals(200, refreshed.statusCode(), refreshed.body());
        Map<String, Object> rotated = dataOf(refreshed.body());
        String newAccessToken = (String) rotated.get("accessToken");
        String secondRefresh = (String) rotated.get("refreshToken");
        assertNotNull(newAccessToken);
        assertNotNull(secondRefresh);
        assertFalse(firstRefresh.equals(secondRefresh));
        assertEquals((String) login.get("userId"), jwtService.parse(newAccessToken).subject());

        HttpResponse<String> reuse = post("/platform-api/v1/auth/refresh",
                MAPPER.writeValueAsString(Map.of("refreshToken", firstRefresh)));
        assertEquals(401, reuse.statusCode(), reuse.body());
        assertEquals("COMMON_UNAUTHORIZED", errorOf(reuse.body()).get("code"));

        HttpResponse<String> secondUse = post("/platform-api/v1/auth/refresh",
                MAPPER.writeValueAsString(Map.of("refreshToken", secondRefresh)));
        assertEquals(200, secondUse.statusCode(), secondUse.body());
    }

    @Test
    void logoutRevokesRefreshToken() throws Exception {
        String email = uniqueEmail("logout");
        String password = "Password1";
        assertEquals(200, post("/internal-api/v1/identity/users",
                createUserBody(email, password)).statusCode());
        String refreshToken = (String) dataOf(
                post("/platform-api/v1/auth/login", credentialsBody(email, password)).body())
                .get("refreshToken");
        String body = MAPPER.writeValueAsString(Map.of("refreshToken", refreshToken));

        HttpResponse<String> logout = post("/platform-api/v1/auth/logout", body);
        assertEquals(200, logout.statusCode(), logout.body());

        HttpResponse<String> afterLogout = post("/platform-api/v1/auth/refresh", body);
        assertEquals(401, afterLogout.statusCode(), afterLogout.body());
        assertEquals(200, post("/platform-api/v1/auth/logout", body).statusCode());
    }

    @Test
    void unknownOrBlankRefreshTokenReturnsUnauthorized() throws Exception {
        HttpResponse<String> unknown = post("/platform-api/v1/auth/refresh",
                MAPPER.writeValueAsString(Map.of("refreshToken", "unknown-token")));
        HttpResponse<String> blank = post("/platform-api/v1/auth/refresh",
                MAPPER.writeValueAsString(Map.of("refreshToken", "")));

        assertEquals(401, unknown.statusCode(), unknown.body());
        assertEquals(401, blank.statusCode(), blank.body());
        assertEquals("COMMON_UNAUTHORIZED", errorOf(unknown.body()).get("code"));
        assertEquals("COMMON_UNAUTHORIZED", errorOf(blank.body()).get("code"));
    }

    @Test
    void createsRoleAndAssignsItToUser() throws Exception {
        String email = uniqueEmail("roles");
        String password = "Password1";
        String userId = (String) dataOf(post("/internal-api/v1/identity/users",
                createUserBody(email, password)).body()).get("id");

        HttpResponse<String> role = post("/internal-api/v1/identity/roles",
                MAPPER.writeValueAsString(Map.of("code", "OPS", "name", "运维")));
        assertEquals(200, role.statusCode(), role.body());
        assertEquals("OPS", dataOf(role.body()).get("code"));

        HttpResponse<String> assigned = post(
                "/internal-api/v1/identity/users/" + userId + "/roles",
                MAPPER.writeValueAsString(Map.of("roles", List.of("ops"))));
        assertEquals(200, assigned.statusCode(), assigned.body());
        assertEquals(List.of("OPS"), dataOf(assigned.body()).get("roles"));

        Map<String, Object> login = dataOf(
                post("/platform-api/v1/auth/login", credentialsBody(email, password)).body());
        assertEquals(List.of("OPS"), login.get("roles"));

        HttpResponse<String> unknown = post(
                "/internal-api/v1/identity/users/" + userId + "/roles",
                MAPPER.writeValueAsString(Map.of("roles", List.of("MISSING"))));
        assertEquals(400, unknown.statusCode(), unknown.body());
    }

    @Test
    void createsPermissionAndAssignsItToRole() throws Exception {
        HttpResponse<String> role = post("/internal-api/v1/identity/roles",
                MAPPER.writeValueAsString(Map.of("code", "SUPPORT", "name", "客服")));
        assertEquals(200, role.statusCode(), role.body());

        String code = "TEST.PERM." + UUID.randomUUID().toString().substring(0, 8)
                .toUpperCase(java.util.Locale.ROOT);
        HttpResponse<String> created = post("/internal-api/v1/identity/permissions",
                MAPPER.writeValueAsString(Map.of("code", code, "name", "测试权限")));
        assertEquals(200, created.statusCode(), created.body());
        assertEquals(code, dataOf(created.body()).get("code"));

        HttpResponse<String> duplicate = post("/internal-api/v1/identity/permissions",
                MAPPER.writeValueAsString(Map.of("code", code, "name", "重复权限")));
        assertEquals(409, duplicate.statusCode(), duplicate.body());

        HttpResponse<String> assigned = post(
                "/internal-api/v1/identity/roles/SUPPORT/permissions",
                MAPPER.writeValueAsString(Map.of("permissions", List.of(code))));
        assertEquals(200, assigned.statusCode(), assigned.body());
        assertTrue(((List<?>) dataOf(assigned.body()).get("permissions")).contains(code));

        HttpResponse<String> queried = get("/internal-api/v1/identity/roles/SUPPORT/permissions");
        assertEquals(200, queried.statusCode(), queried.body());
        assertTrue(((List<?>) dataOf(queried.body()).get("permissions")).contains(code));

        HttpResponse<String> unknown = post(
                "/internal-api/v1/identity/roles/SUPPORT/permissions",
                MAPPER.writeValueAsString(Map.of("permissions", List.of("NO.SUCH.PERM"))));
        assertEquals(400, unknown.statusCode(), unknown.body());

        HttpResponse<String> missingRole = get(
                "/internal-api/v1/identity/roles/NO_SUCH_ROLE/permissions");
        assertEquals(404, missingRole.statusCode(), missingRole.body());
    }

    @Test
    void recordsLoginAttemptsAndLocksAfterRepeatedFailures() throws Exception {
        String email = uniqueEmail("lock");
        assertEquals(200, post("/internal-api/v1/identity/users",
                createUserBody(email, "Passw0rd1")).statusCode());

        HttpResponse<String> ok = post("/platform-api/v1/auth/login",
                credentialsBody(email, "Passw0rd1"));
        assertEquals(200, ok.statusCode(), ok.body());
        String userId = (String) dataOf(ok.body()).get("userId");

        HttpResponse<String> records = get(
                "/internal-api/v1/identity/users/" + userId + "/login-records");
        assertEquals(200, records.statusCode(), records.body());
        List<?> list = (List<?>) parse(records.body()).get("data");
        assertEquals(1, list.size(), records.body());

        for (int i = 0; i < 5; i++) {
            HttpResponse<String> failed = post("/platform-api/v1/auth/login",
                    credentialsBody(email, "wrong-" + i));
            assertEquals(401, failed.statusCode(), failed.body());
        }

        HttpResponse<String> locked = post("/platform-api/v1/auth/login",
                credentialsBody(email, "Passw0rd1"));
        assertEquals(401, locked.statusCode(), locked.body());
        assertEquals("登录尝试过多，请稍后再试", errorOf(locked.body()).get("message"));

        HttpResponse<String> afterLock = get(
                "/internal-api/v1/identity/users/" + userId + "/login-records");
        List<?> afterList = (List<?>) parse(afterLock.body()).get("data");
        // 成功 1 次 + 失败 5 次；锁定尝试按邮箱记录，userId 为空，不计入用户列表
        assertEquals(6, afterList.size(), afterLock.body());
    }

    @Test
    void wrongPasswordAndUnknownEmailReturnSameUnauthorized() throws Exception {
        String email = uniqueEmail("wrong");
        String password = "Password1";
        assertEquals(200, post("/internal-api/v1/identity/users",
                createUserBody(email, password)).statusCode());

        HttpResponse<String> wrongPassword = post("/platform-api/v1/auth/login",
                credentialsBody(email, "WrongPass1"));
        HttpResponse<String> unknownEmail = post("/platform-api/v1/auth/login",
                credentialsBody(uniqueEmail("unknown"), password));

        assertEquals(401, wrongPassword.statusCode(), wrongPassword.body());
        assertEquals(401, unknownEmail.statusCode(), unknownEmail.body());
        String wrongPasswordCode = (String) errorOf(wrongPassword.body()).get("code");
        String unknownEmailCode = (String) errorOf(unknownEmail.body()).get("code");
        assertEquals("COMMON_UNAUTHORIZED", wrongPasswordCode);
        assertEquals(wrongPasswordCode, unknownEmailCode);
    }

    @Test
    void internalAuthenticateEndpointIsRemoved() throws Exception {
        HttpResponse<String> response = post("/internal-api/v1/identity/authenticate",
                credentialsBody(uniqueEmail("internal"), "Password1"));

        assertEquals(404, response.statusCode(), response.body());
    }

    @Test
    void publicLoginReturnsToken() throws Exception {
        String email = uniqueEmail("public");
        String password = "Password1";
        assertEquals(200, post("/internal-api/v1/identity/users",
                createUserBody(email, password)).statusCode());

        HttpResponse<String> response = post("/platform-api/v1/auth/login",
                credentialsBody(email, password));

        assertEquals(200, response.statusCode(), response.body());
        Map<String, Object> data = dataOf(response.body());
        assertNotNull(data.get("accessToken"));
        assertEquals("Bearer", data.get("tokenType"));
        assertFalse(response.body().contains("password"));
    }

    @Test
    void getsUserByIdAndEmailWithoutPassword() throws Exception {
        String email = uniqueEmail("get");
        Map<String, Object> created = dataOf(post("/internal-api/v1/identity/users",
                createUserBody(email, "Passw0rd1")).body());
        String userId = (String) created.get("id");

        HttpResponse<String> byId = get("/internal-api/v1/identity/users/" + userId);
        HttpResponse<String> byEmail = get("/internal-api/v1/identity/users?email=" + email);

        assertEquals(200, byId.statusCode(), byId.body());
        assertEquals(200, byEmail.statusCode(), byEmail.body());
        assertEquals(userId, dataOf(byId.body()).get("id"));
        assertEquals(userId, dataOf(byEmail.body()).get("id"));
        assertFalse(byId.body().contains("password"));
        assertFalse(byEmail.body().contains("password"));
    }

    @Test
    void loginRecordStoresClientIpAndUserAgent() throws Exception {
        String email = uniqueEmail("audit");
        String password = "Password1";
        assertEquals(200, post("/internal-api/v1/identity/users",
                createUserBody(email, password)).statusCode());
        String userAgent = "Mozilla/5.0 " + "a".repeat(400);
        String forwardedFor = "203.0.113.9";

        HttpResponse<String> login = postWithUserAgentAndForwardedFor(
                "/platform-api/v1/auth/login", credentialsBody(email, password),
                userAgent, forwardedFor);

        assertEquals(200, login.statusCode(), login.body());
        String userId = (String) dataOf(login.body()).get("userId");
        HttpResponse<String> records = get(
                "/internal-api/v1/identity/users/" + userId + "/login-records");
        assertEquals(200, records.statusCode(), records.body());
        List<?> list = (List<?>) parse(records.body()).get("data");
        assertEquals(1, list.size(), records.body());
        @SuppressWarnings("unchecked")
        Map<String, Object> record = (Map<String, Object>) list.get(0);
        assertEquals(forwardedFor, record.get("ipAddress"), records.body());
        assertEquals(userAgent.substring(0, 300), record.get("userAgent"), records.body());
    }

    @Test
    void registersPendingUserAndVerifiesEmail() throws Exception {
        String email = uniqueEmail("register");
        HttpResponse<String> register = post("/platform-api/v1/auth/register",
                registerBody(email, "Passw0rd1", "New Developer"));

        assertEquals(200, register.statusCode(), register.body());
        assertEquals("如果邮箱可用，验证邮件已发送",
                dataOf(register.body()).get("message"));
        String token = verificationNotifier.tokenFor(email);
        assertNotNull(token, "注册应生成验证令牌");

        assertEquals(401, post("/platform-api/v1/auth/login",
                credentialsBody(email, "Passw0rd1")).statusCode());

        HttpResponse<String> verify = post("/platform-api/v1/auth/verify-email",
                MAPPER.writeValueAsString(Map.of("token", token)));
        assertEquals(200, verify.statusCode(), verify.body());

        assertEquals(200, post("/platform-api/v1/auth/login",
                credentialsBody(email, "Passw0rd1")).statusCode());

        HttpResponse<String> replay = post("/platform-api/v1/auth/verify-email",
                MAPPER.writeValueAsString(Map.of("token", token)));
        assertEquals(400, replay.statusCode(), replay.body());
        assertEquals("COMMON_INVALID_ARGUMENT", errorOf(replay.body()).get("code"));
    }

    @Test
    void pendingReregistrationReplacesPasswordAndName() throws Exception {
        String email = uniqueEmail("hijack");
        assertEquals(200, post("/platform-api/v1/auth/register",
                registerBody(email, "OldPass123x", "Old Name")).statusCode());

        // 第二个注册者持有邮箱：以最后一次注册为准
        assertEquals(200, post("/platform-api/v1/auth/register",
                registerBody(email, "NewPass456x", "New Name")).statusCode());
        String token = verificationNotifier.tokenFor(email);
        assertNotNull(token);
        assertEquals(200, post("/platform-api/v1/auth/verify-email",
                MAPPER.writeValueAsString(Map.of("token", token))).statusCode());

        assertEquals(401, post("/platform-api/v1/auth/login",
                credentialsBody(email, "OldPass123x")).statusCode());
        assertEquals(200, post("/platform-api/v1/auth/login",
                credentialsBody(email, "NewPass456x")).statusCode());
    }

    @Test
    void registerExistingActiveEmailKeepsAccountAndSendsNoMail() throws Exception {
        String email = uniqueEmail("active");
        assertEquals(200, post("/internal-api/v1/identity/users",
                createUserBody(email, "Passw0rd1")).statusCode());

        HttpResponse<String> register = post("/platform-api/v1/auth/register",
                registerBody(email, "Passw0rd1", "Existing User"));

        assertEquals(200, register.statusCode(), register.body());
        assertFalse(verificationNotifier.seen(email));
        assertEquals(200, post("/platform-api/v1/auth/login",
                credentialsBody(email, "Passw0rd1")).statusCode());
    }

    @Test
    void registeringPendingEmailAgainInvalidatesOldToken() throws Exception {
        String email = uniqueEmail("resend");
        post("/platform-api/v1/auth/register", registerBody(email, "Passw0rd1", "Resend"));
        String firstToken = verificationNotifier.tokenFor(email);
        post("/platform-api/v1/auth/register", registerBody(email, "Passw0rd1", "Resend"));
        String secondToken = verificationNotifier.tokenFor(email);

        assertNotNull(firstToken);
        assertNotNull(secondToken);
        assertFalse(firstToken.equals(secondToken));
        assertEquals(400, post("/platform-api/v1/auth/verify-email",
                MAPPER.writeValueAsString(Map.of("token", firstToken))).statusCode());
        assertEquals(200, post("/platform-api/v1/auth/verify-email",
                MAPPER.writeValueAsString(Map.of("token", secondToken))).statusCode());
    }

    @Test
    void invalidVerificationTokenReturnsInvalidArgument() throws Exception {
        HttpResponse<String> response = post("/platform-api/v1/auth/verify-email",
                MAPPER.writeValueAsString(Map.of("token", "not-a-token")));

        assertEquals(400, response.statusCode(), response.body());
        assertEquals("COMMON_INVALID_ARGUMENT", errorOf(response.body()).get("code"));
    }

    private HttpResponse<String> post(String path, String body) throws Exception {
        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create("http://127.0.0.1:" + serverPort + path))
                .timeout(Duration.ofSeconds(10))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(body))
                .build();
        return httpClient.send(request, HttpResponse.BodyHandlers.ofString());
    }

    private HttpResponse<String> postWithUserAgent(String path, String body, String userAgent)
            throws Exception {
        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create("http://127.0.0.1:" + serverPort + path))
                .timeout(Duration.ofSeconds(10))
                .header("Content-Type", "application/json")
                .header("User-Agent", userAgent)
                .POST(HttpRequest.BodyPublishers.ofString(body))
                .build();
        return httpClient.send(request, HttpResponse.BodyHandlers.ofString());
    }

    private HttpResponse<String> postWithUserAgentAndForwardedFor(String path, String body,
                                                                 String userAgent,
                                                                 String forwardedFor)
            throws Exception {
        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create("http://127.0.0.1:" + serverPort + path))
                .timeout(Duration.ofSeconds(10))
                .header("Content-Type", "application/json")
                .header("User-Agent", userAgent)
                .header("X-Forwarded-For", forwardedFor)
                .POST(HttpRequest.BodyPublishers.ofString(body))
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

    private static String uniqueEmail(String prefix) {
        return prefix + "-" + UUID.randomUUID() + "@example.com";
    }

    private static String createUserBody(String email, String password) {
        return MAPPER.writeValueAsString(Map.of(
                "email", email,
                "password", password,
                "displayName", "Active User"));
    }

    private static String credentialsBody(String email, String password) {
        return MAPPER.writeValueAsString(Map.of(
                "email", email,
                "password", password));
    }

    private static String registerBody(String email, String password, String displayName) {
        return MAPPER.writeValueAsString(Map.of(
                "email", email,
                "password", password,
                "displayName", displayName));
    }

    private static Map<String, Object> dataOf(String body) {
        Map<String, Object> root = parse(body);
        @SuppressWarnings("unchecked")
        Map<String, Object> data = (Map<String, Object>) root.get("data");
        assertNotNull(data, "响应缺少 data: " + body);
        return data;
    }

    private static Map<String, Object> errorOf(String body) {
        Map<String, Object> root = parse(body);
        @SuppressWarnings("unchecked")
        Map<String, Object> error = (Map<String, Object>) root.get("error");
        assertNotNull(error, "响应缺少 error: " + body);
        return error;
    }

    private static Map<String, Object> parse(String body) {
        return MAPPER.readValue(body, new TypeReference<Map<String, Object>>() {
        });
    }

    @TestConfiguration
    static class RecordingNotifierConfig {

        @Bean
        @Primary
        RecordingVerificationNotifier recordingVerificationNotifier() {
            return new RecordingVerificationNotifier();
        }
    }

    static class RecordingVerificationNotifier implements VerificationNotifier {

        private final Map<String, String> tokens = new ConcurrentHashMap<>();

        @Override
        public void send(VerificationMail mail) {
            tokens.put(mail.email(), mail.token());
        }

        String tokenFor(String email) {
            return tokens.get(email);
        }

        boolean seen(String email) {
            return tokens.containsKey(email);
        }
    }
}