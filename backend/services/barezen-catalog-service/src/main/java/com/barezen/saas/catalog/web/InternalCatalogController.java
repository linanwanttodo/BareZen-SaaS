package com.barezen.saas.catalog.web;

import com.barezen.saas.catalog.catalog.CatalogService;
import com.barezen.saas.common.core.error.BareZenException;
import com.barezen.saas.common.core.error.CommonErrorCode;
import com.barezen.saas.common.web.api.ApiResponse;
import jakarta.validation.Valid;
import java.util.List;
import java.util.Map;
import java.util.UUID;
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
    public ApiResponse<ProductView> createProduct(
            @Valid @RequestBody CreateProductRequest request) {
        return ApiResponse.ok(catalogService.createProduct(request));
    }

    @GetMapping(value = "/products", params = "code")
    public ApiResponse<ProductView> findProductByCode(@RequestParam String code) {
        return ApiResponse.ok(catalogService.findProductByCode(code));
    }

    @GetMapping("/products")
    public ApiResponse<List<ProductView>> listProducts() {
        return ApiResponse.ok(catalogService.listProducts());
    }

    @GetMapping("/products/{id}")
    public ApiResponse<ProductView> findProductById(@PathVariable String id) {
        return ApiResponse.ok(catalogService.findProductById(parseUuid(id, "产品 ID")));
    }

    @GetMapping("/products/{id}/detail")
    public ApiResponse<ProductDetailView> productDetail(@PathVariable String id) {
        return ApiResponse.ok(catalogService.productDetail(parseUuid(id, "产品 ID")));
    }

    @PostMapping("/products/{productId}/plans")
    public ApiResponse<PlanView> createPlan(@PathVariable String productId,
                                            @Valid @RequestBody CreatePlanRequest request) {
        return ApiResponse.ok(catalogService.createPlan(parseUuid(productId, "产品 ID"), request));
    }

    @GetMapping("/products/{productId}/plans")
    public ApiResponse<List<PlanView>> listPlans(@PathVariable String productId) {
        return ApiResponse.ok(catalogService.listPlans(parseUuid(productId, "产品 ID")));
    }

    @PostMapping("/plans/{planId}/prices")
    public ApiResponse<PriceView> createPrice(@PathVariable String planId,
                                              @Valid @RequestBody CreatePriceRequest request) {
        return ApiResponse.ok(catalogService.createPrice(parseUuid(planId, "套餐 ID"), request));
    }

    @GetMapping("/plans/{planId}/prices")
    public ApiResponse<List<PriceView>> listPrices(@PathVariable String planId) {
        return ApiResponse.ok(catalogService.listPrices(parseUuid(planId, "套餐 ID")));
    }

    @GetMapping("/checkout-detail")
    public ApiResponse<CheckoutDetailView> checkoutDetail(@RequestParam String planId,
                                                          @RequestParam String priceId) {
        return ApiResponse.ok(catalogService.checkoutDetail(
                parseUuid(planId, "套餐 ID"), parseUuid(priceId, "价格 ID")));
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
