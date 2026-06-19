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

    private static String ipAddress(HttpServletRequest request) {
        return request == null ? null : request.getRemoteAddr();
    }

    private static String userAgent(HttpServletRequest request) {
        return request == null ? null : request.getHeader(USER_AGENT_HEADER);
    }
}