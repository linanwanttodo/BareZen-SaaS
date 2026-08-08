package com.barezen.saas.catalog.catalog;

import com.barezen.saas.catalog.plan.BillingInterval;
import com.barezen.saas.catalog.plan.PlanEntity;
import com.barezen.saas.catalog.plan.PlanRepository;
import com.barezen.saas.catalog.plan.PlanStatus;
import com.barezen.saas.catalog.price.PriceEntity;
import com.barezen.saas.catalog.price.PriceRepository;
import com.barezen.saas.catalog.price.PriceStatus;
import com.barezen.saas.catalog.price.PriceType;
import com.barezen.saas.catalog.product.ProductEntity;
import com.barezen.saas.catalog.product.ProductRepository;
import com.barezen.saas.catalog.product.ProductStatus;
import com.barezen.saas.catalog.web.CheckoutDetailView;
import com.barezen.saas.catalog.web.CreatePlanRequest;
import com.barezen.saas.catalog.web.CreatePriceRequest;
import com.barezen.saas.catalog.web.CreateProductRequest;
import com.barezen.saas.catalog.web.PlanDetailView;
import com.barezen.saas.catalog.web.PlanView;
import com.barezen.saas.catalog.web.PriceView;
import com.barezen.saas.catalog.web.ProductDetailView;
import com.barezen.saas.catalog.web.ProductView;
import com.barezen.saas.common.core.error.BareZenException;
import com.barezen.saas.common.core.error.CommonErrorCode;
import java.time.Instant;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 产品、套餐与价格业务。
 */
@Service
public class CatalogService {

    private static final String INVALID_ARGUMENT_MESSAGE = "请求参数不合法";

    private final ProductRepository productRepository;
    private final PlanRepository planRepository;
    private final PriceRepository priceRepository;

    public CatalogService(ProductRepository productRepository,
                          PlanRepository planRepository,
                          PriceRepository priceRepository) {
        this.productRepository = productRepository;
        this.planRepository = planRepository;
        this.priceRepository = priceRepository;
    }

    /**
     * 创建产品。code 在租户内唯一，重复返回冲突。
     */
    @Transactional
    public ProductView createProduct(UUID tenantId, CreateProductRequest request) {
        UUID requiredTenantId = requireTenantId(tenantId);
        String code = CatalogRules.requireValidCode(request.code());
        String name = CatalogRules.requireName(request.name());
        String description = CatalogRules.normalizeDescription(request.description());
        if (productRepository.existsByTenantIdAndCode(requiredTenantId, code)) {
            throw productCodeConflict();
        }

        Instant now = Instant.now();
        ProductEntity product = new ProductEntity();
        product.setId(UUID.randomUUID());
        product.setTenantId(requiredTenantId);
        product.setCode(code);
        product.setName(name);
        product.setDescription(description);
        product.setStatus(ProductStatus.ACTIVE);
        product.setCreatedAt(now);
        product.setUpdatedAt(now);

        try {
            productRepository.saveAndFlush(product);
        } catch (DataIntegrityViolationException exception) {
            throw productCodeConflict();
        }
        return toView(product);
    }

    /**
     * 按 ID 查询产品。
     */
    @Transactional(readOnly = true)
    public ProductView findProductById(UUID tenantId, UUID productId) {
        return toView(requireProduct(tenantId, productId));
    }

    /**
     * 按 code 查询产品。
     */
    @Transactional(readOnly = true)
    public ProductView findProductByCode(UUID tenantId, String rawCode) {
        if (!CatalogRules.isValidCode(rawCode == null ? null : rawCode.trim())) {
            throw new BareZenException(CommonErrorCode.INVALID_ARGUMENT,
                    INVALID_ARGUMENT_MESSAGE,
                    Map.of("code", "code 需为2到49位小写字母、数字或连字符，且以字母开头"));
        }
        String code = rawCode.trim();
        return productRepository.findByTenantIdAndCode(requireTenantId(tenantId), code)
                .map(CatalogService::toView)
                .orElseThrow(() -> new BareZenException(CommonErrorCode.NOT_FOUND,
                        "产品不存在", Map.of("code", "产品不存在")));
    }

    /**
     * 分页查询全部产品，按创建时间倒序。
     */
    @Transactional(readOnly = true)
    public Page<ProductView> listProducts(UUID tenantId, int page, int size) {
        return productRepository
                .findByTenantIdOrderByCreatedAtDesc(requireTenantId(tenantId),
                        pageRequest(page, size))
                .map(CatalogService::toView);
    }

    /**
     * 在产品下创建套餐。同一产品内 code 唯一，重复返回冲突。
     */
    @Transactional
    public PlanView createPlan(UUID tenantId, UUID productId, CreatePlanRequest request) {
        requireProduct(tenantId, productId);
        String code = CatalogRules.requireValidCode(request.code());
        String name = CatalogRules.requireName(request.name());
        BillingInterval billingInterval = CatalogRules.parseBillingInterval(request.billingInterval());
        int intervalCount = CatalogRules.requireIntervalCount(request.intervalCount());
        if (planRepository.existsByProductIdAndCode(productId, code)) {
            throw planCodeConflict();
        }

        Instant now = Instant.now();
        PlanEntity plan = new PlanEntity();
        plan.setId(UUID.randomUUID());
        plan.setTenantId(requireTenantId(tenantId));
        plan.setProductId(productId);
        plan.setCode(code);
        plan.setName(name);
        plan.setBillingInterval(billingInterval);
        plan.setIntervalCount(intervalCount);
        plan.setStatus(PlanStatus.ACTIVE);
        plan.setCreatedAt(now);
        plan.setUpdatedAt(now);

        try {
            planRepository.saveAndFlush(plan);
        } catch (DataIntegrityViolationException exception) {
            throw planCodeConflict();
        }
        return toView(plan);
    }

    /**
     * 分页查询产品下的套餐列表。
     */
    @Transactional(readOnly = true)
    public Page<PlanView> listPlans(UUID tenantId, UUID productId, int page, int size) {
        requireProduct(tenantId, productId);
        return planRepository.findByProductIdOrderByCreatedAtAsc(productId,
                        pageRequest(page, size))
                .map(CatalogService::toView);
    }

    /**
     * 为套餐创建价格。同一套餐下货币与类型组合唯一，重复返回冲突。
     */
    @Transactional
    public PriceView createPrice(UUID tenantId, UUID planId, CreatePriceRequest request) {
        requirePlan(tenantId, planId);
        String currency = CatalogRules.requireCurrency(request.currency());
        long unitAmount = CatalogRules.requireUnitAmount(request.unitAmount());
        PriceType type = CatalogRules.parsePriceType(request.type());
        if (type != PriceType.RECURRING) {
            throw new BareZenException(CommonErrorCode.INVALID_ARGUMENT,
                    "请求参数不合法", Map.of("type", "套餐价格必须使用 RECURRING 类型"));
        }
        if (priceRepository.existsByPlanIdAndCurrencyAndTypeAndStatus(
                planId, currency, type, PriceStatus.ACTIVE)) {
            throw priceConflict();
        }

        PriceEntity price = new PriceEntity();
        price.setId(UUID.randomUUID());
        price.setTenantId(requireTenantId(tenantId));
        price.setPlanId(planId);
        price.setCurrency(currency);
        price.setUnitAmount(unitAmount);
        price.setType(type);
        price.setStatus(PriceStatus.ACTIVE);
        price.setCreatedAt(Instant.now());

        try {
            priceRepository.saveAndFlush(price);
        } catch (DataIntegrityViolationException exception) {
            throw priceConflict();
        }
        return toView(price);
    }

    /**
     * 分页查询套餐下的价格列表。
     */
    @Transactional(readOnly = true)
    public Page<PriceView> listPrices(UUID tenantId, UUID planId, int page, int size) {
        requirePlan(tenantId, planId);
        return priceRepository.findByPlanIdOrderByCreatedAtAsc(planId, pageRequest(page, size))
                .map(CatalogService::toView);
    }

    /**
     * 归档价格。只有 ACTIVE 价格可以归档；归档保留历史，不删除数据。
     * 同套餐同币种同类型随后可以创建新的生效价格。
     */
    @Transactional
    public PriceView archivePrice(UUID tenantId, UUID planId, UUID priceId) {
        requirePlan(tenantId, planId);
        PriceEntity price = requirePrice(tenantId, priceId);
        if (!price.getPlanId().equals(planId)) {
            throw new BareZenException(CommonErrorCode.NOT_FOUND,
                    "价格不存在", Map.of("priceId", "价格不属于该套餐"));
        }
        if (price.getStatus() != PriceStatus.ACTIVE) {
            throw new BareZenException(CommonErrorCode.CONFLICT,
                    "只有生效价格可以归档", Map.of("status", "当前价格不是 ACTIVE 状态"));
        }
        price.setStatus(PriceStatus.ARCHIVED);
        priceRepository.save(price);
        return toView(price);
    }

    /**
     * 查询当前生效价格。归档价格不参与结账。
     */
    @Transactional(readOnly = true)
    public PriceView findActivePrice(UUID tenantId, UUID planId, String currency, String type) {
        requirePlan(tenantId, planId);
        PriceType priceType = CatalogRules.parsePriceType(type);
        return priceRepository
                .findFirstByPlanIdAndCurrencyAndTypeAndStatusOrderByCreatedAtDesc(
                        planId, CatalogRules.requireCurrency(currency), priceType,
                        PriceStatus.ACTIVE)
                .map(CatalogService::toView)
                .orElseThrow(() -> new BareZenException(CommonErrorCode.NOT_FOUND,
                        "生效价格不存在", Map.of("price", "该套餐没有对应的生效价格")));
    }

    /**
     * 产品详情：一次查询套餐、一次批量查询价格后按套餐分组，避免逐套餐查询。
     */
    @Transactional(readOnly = true)
    public ProductDetailView productDetail(UUID tenantId, UUID productId) {
        ProductEntity product = requireProduct(tenantId, productId);
        List<PlanEntity> plans = planRepository.findByProductIdOrderByCreatedAtAsc(productId);
        Map<UUID, List<PriceView>> pricesByPlan = loadPricesByPlan(
                plans.stream().map(PlanEntity::getId).toList());
        List<PlanDetailView> planDetails = plans.stream()
                .map(plan -> new PlanDetailView(toView(plan),
                        pricesByPlan.getOrDefault(plan.getId(), List.of())))
                .toList();
        return new ProductDetailView(toView(product), planDetails);
    }

    /**
     * 结账展示数据。价格必须属于套餐，任一层级不存在返回 404；
     * 产品、套餐或价格非 ACTIVE 时返回 active=false，由调用方决定是否允许支付。
     */
    @Transactional(readOnly = true)
    public CheckoutDetailView checkoutDetail(UUID tenantId, UUID planId, UUID priceId) {
        PlanEntity plan = requirePlan(tenantId, planId);
        PriceEntity price = requirePrice(tenantId, priceId);
        if (!price.getPlanId().equals(planId)) {
            throw new BareZenException(CommonErrorCode.NOT_FOUND,
                    "价格不存在", Map.of("priceId", "价格不属于该套餐"));
        }
        ProductEntity product = requireProduct(tenantId, plan.getProductId());
        boolean active = product.getStatus() == ProductStatus.ACTIVE
                && plan.getStatus() == PlanStatus.ACTIVE
                && price.getStatus() == PriceStatus.ACTIVE;
        return new CheckoutDetailView(product.getId(), product.getName(), plan.getId(),
                plan.getName(), plan.getBillingInterval().name(), plan.getIntervalCount(),
                price.getId(), price.getUnitAmount(), price.getCurrency(), active);
    }

    private static PageRequest pageRequest(int page, int size) {
        int safeSize = size < 1 ? 20 : Math.min(size, 100);
        return PageRequest.of(Math.max(page, 0), safeSize);
    }

    private Map<UUID, List<PriceView>> loadPricesByPlan(Collection<UUID> planIds) {
        if (planIds.isEmpty()) {
            return Map.of();
        }
        return priceRepository.findByPlanIdInOrderByCreatedAtAsc(planIds).stream()
                .collect(Collectors.groupingBy(PriceEntity::getPlanId,
                        LinkedHashMap::new,
                        Collectors.mapping(CatalogService::toView, Collectors.toList())));
    }

    private ProductEntity requireProduct(UUID tenantId, UUID productId) {
        UUID requiredTenantId = requireTenantId(tenantId);
        return productRepository.findById(productId)
                .filter(product -> product.getTenantId().equals(requiredTenantId))
                .orElseThrow(() -> new BareZenException(CommonErrorCode.NOT_FOUND,
                        "产品不存在", Map.of("id", "产品不存在")));
    }

    private PlanEntity requirePlan(UUID tenantId, UUID planId) {
        UUID requiredTenantId = requireTenantId(tenantId);
        return planRepository.findById(planId)
                .filter(plan -> plan.getTenantId().equals(requiredTenantId))
                .orElseThrow(() -> new BareZenException(CommonErrorCode.NOT_FOUND,
                        "套餐不存在", Map.of("id", "套餐不存在")));
    }

    private PriceEntity requirePrice(UUID tenantId, UUID priceId) {
        UUID requiredTenantId = requireTenantId(tenantId);
        return priceRepository.findById(priceId)
                .filter(price -> price.getTenantId().equals(requiredTenantId))
                .orElseThrow(() -> new BareZenException(CommonErrorCode.NOT_FOUND,
                        "价格不存在", Map.of("id", "价格不存在")));
    }

    private static UUID requireTenantId(UUID tenantId) {
        if (tenantId == null) {
            throw new BareZenException(CommonErrorCode.INVALID_ARGUMENT,
                    INVALID_ARGUMENT_MESSAGE, Map.of("tenantId", "租户 ID 不能为空"));
        }
        return tenantId;
    }

    private static ProductView toView(ProductEntity product) {
        return new ProductView(product.getId(), product.getTenantId(), product.getCode(),
                product.getName(), product.getDescription(), product.getStatus().name(),
                product.getCreatedAt(), product.getUpdatedAt());
    }

    private static PlanView toView(PlanEntity plan) {
        return new PlanView(plan.getId(), plan.getTenantId(), plan.getProductId(), plan.getCode(),
                plan.getName(), plan.getBillingInterval().name(), plan.getIntervalCount(),
                plan.getStatus().name(), plan.getCreatedAt(), plan.getUpdatedAt());
    }

    private static PriceView toView(PriceEntity price) {
        return new PriceView(price.getId(), price.getTenantId(), price.getPlanId(),
                price.getCurrency(), price.getUnitAmount(), price.getType().name(),
                price.getStatus().name(), price.getCreatedAt());
    }

    private static BareZenException productCodeConflict() {
        return new BareZenException(CommonErrorCode.CONFLICT,
                "产品 code 已被使用", Map.of("code", "该 code 已被使用"));
    }

    private static BareZenException planCodeConflict() {
        return new BareZenException(CommonErrorCode.CONFLICT,
                "套餐 code 已被使用", Map.of("code", "该产品下 code 已被使用"));
    }

    private static BareZenException priceConflict() {
        return new BareZenException(CommonErrorCode.CONFLICT,
                "价格已存在", Map.of(
                        "currency", "该套餐已存在相同货币与类型的价格",
                        "type", "该套餐已存在相同货币与类型的价格"));
    }
}
