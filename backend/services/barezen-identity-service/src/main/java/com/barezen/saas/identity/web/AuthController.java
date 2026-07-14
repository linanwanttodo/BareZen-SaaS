package com.barezen.saas.identity.web;

import com.barezen.saas.common.web.api.ApiResponse;
import com.barezen.saas.identity.user.UserService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 公开认证接口。
 */
@RestController
@RequestMapping("/platform-api/v1/auth")
public class AuthController {

    private static final String USER_AGENT_HEADER = "User-Agent";
    private static final String FORWARDED_FOR_HEADER = "X-Forwarded-For";
    private static final int MAX_ADDRESS_LENGTH = 64;

    private final UserService userService;

    public AuthController(UserService userService) {
        this.userService = userService;
    }

    @PostMapping("/login")
    public ApiResponse<TokenResponse> login(@Valid @RequestBody CredentialsRequest request,
                                            HttpServletRequest httpRequest) {
        return ApiResponse.ok(userService.login(request.email(), request.password(),
                ipAddress(httpRequest), userAgent(httpRequest)));
    }

    @PostMapping("/refresh")
    public ApiResponse<TokenResponse> refresh(@RequestBody RefreshTokenRequest request) {
        return ApiResponse.ok(userService.refresh(request.refreshToken()));
    }

    @PostMapping("/logout")
    public ApiResponse<Void> logout(@RequestBody RefreshTokenRequest request) {
        userService.logout(request.refreshToken());
        return ApiResponse.ok(null);
    }

    /**
     * 客户端地址：网关转发时用 X-Forwarded-For 写入真实来源，直连时回退对端地址。
     * 身份服务只在容器网络内可达，该头由网关重写，不信任公网客户端提交的值。
     */
    private static String ipAddress(HttpServletRequest request) {
        if (request == null) {
            return null;
        }
        String forwarded = request.getHeader(FORWARDED_FOR_HEADER);
        if (forwarded != null && !forwarded.isBlank()) {
            int comma = forwarded.indexOf(',');
            String first = (comma >= 0 ? forwarded.substring(0, comma) : forwarded).trim();
            if (!first.isEmpty() && first.length() <= MAX_ADDRESS_LENGTH) {
                return first;
            }
        }
        return request.getRemoteAddr();
    }

    private static String userAgent(HttpServletRequest request) {
        return request == null ? null : request.getHeader(USER_AGENT_HEADER);
    }
}