package com.barezen.saas.tenant.web;

import com.barezen.saas.common.web.api.ApiResponse;
import com.barezen.saas.common.web.security.PermittedInternal;
import java.util.UUID;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 开放 API 身份探针。
 *
 * <p>网关校验 API Key 后写入租户与应用请求头，本接口只回显这两个标识，
 * 用于验证密钥是否有效。</p>
 */
@RestController
@PermittedInternal
@RequestMapping("/internal-api/v1/open")
public class OpenTenantController {

    @GetMapping("/me")
    public ApiResponse<OpenIdentityView> me(
            @RequestHeader("X-BareZen-Tenant-Id") String tenantId,
            @RequestHeader("X-BareZen-Application-Id") String applicationId) {
        return ApiResponse.ok(new OpenIdentityView(UUID.fromString(tenantId),
                UUID.fromString(applicationId)));
    }

    /**
     * 开放 API 调用者身份。
     */
    public record OpenIdentityView(UUID tenantId, UUID applicationId) {
    }
}
