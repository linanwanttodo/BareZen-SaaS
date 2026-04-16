package com.barezen.saas.billing.web;

import com.barezen.saas.billing.service.BillingService;
import com.barezen.saas.common.core.error.BareZenException;
import com.barezen.saas.common.core.error.CommonErrorCode;
import com.barezen.saas.common.web.api.ApiResponse;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 开放 API：账单查询。
 */
@RestController
@RequestMapping("/internal-api/v1/open/billing")
public class OpenBillingController {

    private final BillingService billingService;

    public OpenBillingController(BillingService billingService) {
        this.billingService = billingService;
    }

    @GetMapping("/invoices")
    public ApiResponse<List<InvoiceView>> list(
            @RequestHeader("X-BareZen-Tenant-Id") String tenantId,
            @RequestParam String customerId) {
        return ApiResponse.ok(billingService.listInvoicesByCustomerAndTenant(
                parseUuid(customerId), parseUuid(tenantId)));
    }

    private static UUID parseUuid(String value) {
        try {
            return UUID.fromString(value);
        } catch (RuntimeException exception) {
            throw new BareZenException(CommonErrorCode.INVALID_ARGUMENT,
                    "请求参数不合法", Map.of("id", "标识格式不正确"));
        }
    }
}
