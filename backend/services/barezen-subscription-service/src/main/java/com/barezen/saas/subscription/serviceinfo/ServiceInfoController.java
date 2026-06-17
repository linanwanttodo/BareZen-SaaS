package com.barezen.saas.subscription.serviceinfo;

import com.barezen.saas.common.web.api.ApiResponse;
import com.barezen.saas.contracts.api.platform.ServiceInfoResponse;
import com.barezen.saas.common.web.security.PermittedInternal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 内部服务信息接口。
 *
 * <p>只允许内网访问，不进入网关路由表。</p>
 */
@RestController
@PermittedInternal
@RequestMapping("/internal-api/v1")
public class ServiceInfoController {

    private final ServiceInfoProvider serviceInfoProvider;

    public ServiceInfoController(ServiceInfoProvider serviceInfoProvider) {
        this.serviceInfoProvider = serviceInfoProvider;
    }

    @GetMapping("/service-info")
    public ApiResponse<ServiceInfoResponse> serviceInfo() {
        return ApiResponse.ok(serviceInfoProvider.current());
    }
}
