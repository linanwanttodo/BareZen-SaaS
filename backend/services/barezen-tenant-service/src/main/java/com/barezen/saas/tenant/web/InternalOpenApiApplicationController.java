package com.barezen.saas.tenant.web;

import com.barezen.saas.common.core.error.BareZenException;
import com.barezen.saas.common.core.error.CommonErrorCode;
import com.barezen.saas.common.web.api.ApiResponse;
import com.barezen.saas.tenant.tenant.TenantService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 网关校验开放 API 签名专用的内部接口。
 *
 * <p>路径刻意不放在 {@code /internal-api/v1/tenants} 下，避免被网关
 * {@code /admin-api/v1/tenants/**} 管理路由重写后对外暴露；同时不标注
 * {@code @PermittedInternal}，开启认证后必须有匹配的内部令牌才能访问。</p>
 */
@RestController
@RequestMapping("/internal-api/v1/open-api-applications")
public class InternalOpenApiApplicationController {

    private final TenantService tenantService;

    public InternalOpenApiApplicationController(TenantService tenantService) {
        this.tenantService = tenantService;
    }

    @GetMapping("/verify")
    public ApiResponse<ApplicationCredentialsView> verify(
            @RequestHeader(value = "X-Api-Key", required = false) String apiKey) {
        return ApiResponse.ok(tenantService.verifySignatureKey(apiKey)
                .orElseThrow(() -> new BareZenException(CommonErrorCode.UNAUTHORIZED,
                        "API Key 无效或已停用")));
    }
}
