package com.barezen.saas.billing.web;

import com.barezen.saas.billing.service.BillingService;
import com.barezen.saas.common.web.security.RequiresPermission;
import com.barezen.saas.common.core.error.BareZenException;
import com.barezen.saas.common.core.error.CommonErrorCode;
import com.barezen.saas.common.web.api.ApiResponse;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 内部 Billing 接口。
 *
 * <p>只允许内网访问，不进入网关路由表。租户、客户与订阅只按 ID 引用，
 * 账单与明细存放在本服务的独立数据库。</p>
 */
@RestController
@RequestMapping("/internal-api/v1/billing")
public class InternalBillingController {

    private final BillingService billingService;
    private final org.springframework.beans.factory.ObjectProvider<
            com.barezen.saas.common.web.security.ResourceTenantGuard> tenantGuard;

    public InternalBillingController(BillingService billingService,
                                     org.springframework.beans.factory.ObjectProvider<
                                             com.barezen.saas.common.web.security.ResourceTenantGuard> tenantGuard) {
        this.billingService = billingService;
        this.tenantGuard = tenantGuard;
    }

    @GetMapping("/tenants/{tenantId}/stats")
    @RequiresPermission("BILLING.READ")
    public ApiResponse<java.util.Map<String, Long>> tenantStats(@PathVariable String tenantId) {
        return ApiResponse.ok(billingService.tenantStats(parseUuid(tenantId, "租户 ID")));
    }

    @GetMapping("/tenants/{tenantId}/trends")
    @RequiresPermission("BILLING.READ")
    public ApiResponse<List<InvoiceTrendPoint>> tenantTrends(
            @PathVariable String tenantId,
            @RequestParam(defaultValue = "14") int days) {
        return ApiResponse.ok(billingService.trends(parseUuid(tenantId, "租户 ID"), days));
    }

    @PostMapping("/invoices")
    @RequiresPermission("BILLING.WRITE")
    public ApiResponse<InvoiceView> createInvoice(
            @RequestBody(required = false) CreateInvoiceRequest request) {
        return ApiResponse.ok(billingService.createInvoice(request));
    }

    @GetMapping("/invoices/{id}")
    @RequiresPermission("BILLING.READ")
    public ApiResponse<InvoiceView> findInvoiceById(@PathVariable String id) {
        InvoiceView view = billingService.findInvoiceById(parseUuid(id, "账单 ID"));
        tenantGuard.ifAvailable(guard -> guard.requireAccess(view.tenantId()));
        return ApiResponse.ok(view);
    }

    @GetMapping(value = "/invoices", params = "customerId")
    @RequiresPermission("BILLING.READ")
    public ResponseEntity<ApiResponse<List<InvoiceView>>> listInvoicesByCustomer(
            @RequestParam String customerId,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        Page<InvoiceView> result = billingService.listInvoicesByCustomer(
                parseUuid(customerId, "客户 ID"), page, size);
        return ResponseEntity.ok()
                .header("X-Total-Count", String.valueOf(result.getTotalElements()))
                .header("X-Page", String.valueOf(result.getNumber()))
                .header("X-Page-Size", String.valueOf(result.getSize()))
                .body(ApiResponse.ok(result.getContent()));
    }

    @GetMapping(value = "/invoices", params = "number")
    @RequiresPermission("BILLING.READ")
    public ApiResponse<InvoiceView> findInvoiceByNumber(@RequestParam String number) {
        return ApiResponse.ok(billingService.findInvoiceByNumber(number));
    }

    @PostMapping("/invoices/{id}/lines")
    @RequiresPermission("BILLING.WRITE")
    public ApiResponse<InvoiceView> addLine(
            @PathVariable String id,
            @RequestBody(required = false) AddInvoiceLineRequest request) {
        return ApiResponse.ok(billingService.addLine(parseUuid(id, "账单 ID"), request));
    }

    @DeleteMapping("/invoices/{id}/lines/{lineId}")
    @RequiresPermission("BILLING.WRITE")
    public ApiResponse<Void> deleteLine(@PathVariable String id,
                                        @PathVariable String lineId) {
        billingService.deleteLine(parseUuid(id, "账单 ID"),
                parseUuid(lineId, "明细 ID"));
        return ApiResponse.ok();
    }

    @PostMapping("/invoices/{id}/finalize")
    @RequiresPermission("BILLING.WRITE")
    public ApiResponse<InvoiceView> finalizeInvoice(@PathVariable String id) {
        return ApiResponse.ok(billingService.finalizeInvoice(parseUuid(id, "账单 ID")));
    }

    @PostMapping("/invoices/{id}/mark-paid")
    @RequiresPermission("BILLING.WRITE")
    public ApiResponse<InvoiceView> markPaid(
            @PathVariable String id,
            @RequestBody(required = false) MarkInvoicePaidRequest request) {
        return ApiResponse.ok(billingService.markPaid(parseUuid(id, "账单 ID"), request));
    }

    @PostMapping("/invoices/{id}/void")
    @RequiresPermission("BILLING.WRITE")
    public ApiResponse<InvoiceView> voidInvoice(@PathVariable String id) {
        return ApiResponse.ok(billingService.voidInvoice(parseUuid(id, "账单 ID")));
    }

    private static UUID parseUuid(String rawId, String fieldLabel) {
        try {
            return UUID.fromString(rawId);
        } catch (IllegalArgumentException | NullPointerException exception) {
            throw new BareZenException(CommonErrorCode.INVALID_ARGUMENT,
                    "请求参数不合法", Map.of("id", fieldLabel + "格式不正确"));
        }
    }
}