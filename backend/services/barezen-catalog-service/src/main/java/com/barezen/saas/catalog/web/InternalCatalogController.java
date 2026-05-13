package com.barezen.saas.catalog.web;

import com.barezen.saas.catalog.catalog.CatalogService;
import com.barezen.saas.common.web.security.RequiresPermission;
import com.barezen.saas.common.core.error.BareZenException;
import com.barezen.saas.common.core.error.CommonErrorCode;
import com.barezen.saas.common.web.api.ApiResponse;
import jakarta.validation.Valid;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 内部 Catalog 接口。
 *
 * <p>只允许内网访问，不进入网关路由表。产品、套餐与价格存储在同一服务的独立数据库，
 * 套餐按 ID 引用产品，价格按 ID 引用套餐。</p>
 */
@RestController
@RequestMapping("/internal-api/v1/catalog")
public class InternalCatalogController {

    private final CatalogService catalogService;

    public InternalCatalogController(CatalogService catalogService) {
        this.catalogService = catalogService;
    }

    @PostMapping("/products")
    @RequiresPermission("CATALOG.WRITE")
    public ApiResponse<ProductView> createProduct(
            @Valid @RequestBody CreateProductRequest request) {
        return ApiResponse.ok(catalogService.createProduct(request));
    }

    @GetMapping(value = "/products", params = "code")
    @RequiresPermission("CATALOG.READ")
    public ApiResponse<ProductView> findProductByCode(@RequestParam String code) {
        return ApiResponse.ok(catalogService.findProductByCode(code));
    }

    @GetMapping("/products")
    @RequiresPermission("CATALOG.READ")
    public ResponseEntity<ApiResponse<List<ProductView>>> listProducts(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        Page<ProductView> result = catalogService.listProducts(page, size);
        return paged(result);
    }

    @GetMapping("/products/{id}")
    @RequiresPermission("CATALOG.READ")
    public ApiResponse<ProductView> findProductById(@PathVariable String id) {
        return ApiResponse.ok(catalogService.findProductById(parseUuid(id, "产品 ID")));
    }

    @GetMapping("/products/{id}/detail")
    @RequiresPermission("CATALOG.READ")
    public ApiResponse<ProductDetailView> productDetail(@PathVariable String id) {
        return ApiResponse.ok(catalogService.productDetail(parseUuid(id, "产品 ID")));
    }

    @PostMapping("/products/{productId}/plans")
    @RequiresPermission("CATALOG.WRITE")
    public ApiResponse<PlanView> createPlan(@PathVariable String productId,
                                            @Valid @RequestBody CreatePlanRequest request) {
        return ApiResponse.ok(catalogService.createPlan(parseUuid(productId, "产品 ID"), request));
    }

    @GetMapping("/products/{productId}/plans")
    @RequiresPermission("CATALOG.READ")
    public ResponseEntity<ApiResponse<List<PlanView>>> listPlans(
            @PathVariable String productId,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return paged(catalogService.listPlans(parseUuid(productId, "产品 ID"), page, size));
    }

    @PostMapping("/plans/{planId}/prices")
    @RequiresPermission("CATALOG.WRITE")
    public ApiResponse<PriceView> createPrice(@PathVariable String planId,
                                              @Valid @RequestBody CreatePriceRequest request) {
        return ApiResponse.ok(catalogService.createPrice(parseUuid(planId, "套餐 ID"), request));
    }

    @GetMapping("/plans/{planId}/prices")
    @RequiresPermission("CATALOG.READ")
    public ResponseEntity<ApiResponse<List<PriceView>>> listPrices(
            @PathVariable String planId,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return paged(catalogService.listPrices(parseUuid(planId, "套餐 ID"), page, size));
    }

    @PostMapping("/plans/{planId}/prices/{priceId}/archive")
    @RequiresPermission("CATALOG.WRITE")
    public ApiResponse<PriceView> archivePrice(@PathVariable String planId,
                                               @PathVariable String priceId) {
        return ApiResponse.ok(catalogService.archivePrice(
                parseUuid(planId, "套餐 ID"), parseUuid(priceId, "价格 ID")));
    }

    @GetMapping("/plans/{planId}/active-price")
    @RequiresPermission("CATALOG.READ")
    public ApiResponse<PriceView> findActivePrice(@PathVariable String planId,
                                                  @RequestParam String currency,
                                                  @RequestParam String type) {
        return ApiResponse.ok(catalogService.findActivePrice(
                parseUuid(planId, "套餐 ID"), currency, type));
    }

    @GetMapping("/checkout-detail")
    @RequiresPermission("CATALOG.READ")
    public ApiResponse<CheckoutDetailView> checkoutDetail(@RequestParam String planId,
                                                          @RequestParam String priceId) {
        return ApiResponse.ok(catalogService.checkoutDetail(
                parseUuid(planId, "套餐 ID"), parseUuid(priceId, "价格 ID")));
    }

    private static <T> ResponseEntity<ApiResponse<List<T>>> paged(Page<T> result) {
        return ResponseEntity.ok()
                .header("X-Total-Count", String.valueOf(result.getTotalElements()))
                .header("X-Page", String.valueOf(result.getNumber()))
                .header("X-Page-Size", String.valueOf(result.getSize()))
                .body(ApiResponse.ok(result.getContent()));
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
