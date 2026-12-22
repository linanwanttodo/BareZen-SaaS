package com.barezen.saas.entitlement.service;

import com.barezen.saas.common.core.error.BareZenException;
import com.barezen.saas.common.core.error.CommonErrorCode;
import com.barezen.saas.entitlement.feature.FeatureEntity;
import com.barezen.saas.entitlement.feature.FeatureRepository;
import com.barezen.saas.entitlement.grant.CustomerEntitlementEntity;
import com.barezen.saas.entitlement.grant.CustomerEntitlementRepository;
import com.barezen.saas.entitlement.plan.PlanFeatureEntity;
import com.barezen.saas.entitlement.plan.PlanFeatureRepository;
import com.barezen.saas.entitlement.web.CheckEntitlementRequest;
import com.barezen.saas.entitlement.web.ConsumeEntitlementRequest;
import com.barezen.saas.entitlement.web.CreateFeatureRequest;
import com.barezen.saas.entitlement.web.CreatePlanFeatureRequest;
import com.barezen.saas.entitlement.web.EntitlementCheckView;
import com.barezen.saas.entitlement.web.EntitlementView;
import com.barezen.saas.entitlement.web.FeatureView;
import com.barezen.saas.entitlement.web.GrantEntitlementRequest;
import com.barezen.saas.entitlement.web.PlanFeatureView;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 权益业务：功能项维护、套餐绑定、权益授权、检查与配额扣减。
 */
@Service
public class EntitlementService {

    private static final String INVALID_ARGUMENT_MESSAGE = "请求参数不合法";

    private final FeatureRepository featureRepository;
    private final PlanFeatureRepository planFeatureRepository;
    private final CustomerEntitlementRepository customerEntitlementRepository;

    public EntitlementService(FeatureRepository featureRepository,
                              PlanFeatureRepository planFeatureRepository,
                              CustomerEntitlementRepository customerEntitlementRepository) {
        this.featureRepository = featureRepository;
        this.planFeatureRepository = planFeatureRepository;
        this.customerEntitlementRepository = customerEntitlementRepository;
    }

    /**
     * 创建功能项，编码在租户内唯一。
     */
    @Transactional
    public FeatureView createFeature(UUID tenantId, CreateFeatureRequest request) {
        UUID requiredTenantId = requireTenantId(tenantId);
        if (request == null) {
            throw invalid("request", "请求体不能为空");
        }
        String code = EntitlementRules.requireFeatureCode(request.code());
        String name = EntitlementRules.requireFeatureName(request.name());
        String type = EntitlementRules.requireFeatureType(request.type());
        if (featureRepository.existsByTenantIdAndCode(requiredTenantId, code)) {
            throw codeConflict();
        }

        FeatureEntity feature = new FeatureEntity();
        feature.setId(UUID.randomUUID());
        feature.setTenantId(requiredTenantId);
        feature.setCode(code);
        feature.setName(name);
        feature.setType(type);
        feature.setCreatedAt(Instant.now());
        try {
            featureRepository.saveAndFlush(feature);
        } catch (DataIntegrityViolationException exception) {
            throw codeConflict();
        }
        return toView(feature);
    }

    /**
     * 列出全部功能项，按编码升序。
     */
    @Transactional(readOnly = true)
    public List<FeatureView> listFeatures(UUID tenantId) {
        return featureRepository.findByTenantIdOrderByCodeAsc(requireTenantId(tenantId)).stream()
                .map(EntitlementService::toView)
                .toList();
    }

    /**
     * 按编码查询功能项。
     */
    @Transactional(readOnly = true)
    public FeatureView findFeature(UUID tenantId, String rawCode) {
        String code = EntitlementRules.requireFeatureCode(rawCode);
        return toView(requireFeature(requireTenantId(tenantId), code));
    }

    /**
     * 绑定功能到套餐，套餐只按 ID 引用，同一套餐下功能编码唯一。
     */
    @Transactional
    public PlanFeatureView bindPlanFeature(UUID tenantId, UUID planId,
                                            CreatePlanFeatureRequest request) {
        UUID requiredTenantId = requireTenantId(tenantId);
        UUID requiredPlanId = EntitlementRules.requireId(planId, "planId", "套餐 ID");
        if (request == null) {
            throw invalid("request", "请求体不能为空");
        }
        String featureCode = EntitlementRules.requireFeatureCode(request.featureCode());
        Long limitValue = EntitlementRules.requireLimitValue(request.limitValue());
        requireFeature(requiredTenantId, featureCode);
        if (planFeatureRepository.existsByPlanIdAndFeatureCode(requiredPlanId, featureCode)) {
            throw planFeatureConflict();
        }

        PlanFeatureEntity planFeature = new PlanFeatureEntity();
        planFeature.setId(UUID.randomUUID());
        planFeature.setTenantId(requiredTenantId);
        planFeature.setPlanId(requiredPlanId);
        planFeature.setFeatureCode(featureCode);
        planFeature.setLimitValue(limitValue);
        planFeature.setCreatedAt(Instant.now());
        try {
            planFeatureRepository.saveAndFlush(planFeature);
        } catch (DataIntegrityViolationException exception) {
            throw planFeatureConflict();
        }
        return toView(planFeature);
    }

    /**
     * 查询套餐绑定的功能项。
     */
    @Transactional(readOnly = true)
    public List<PlanFeatureView> listPlanFeatures(UUID tenantId, UUID planId) {
        UUID requiredTenantId = requireTenantId(tenantId);
        UUID requiredPlanId = EntitlementRules.requireId(planId, "planId", "套餐 ID");
        return planFeatureRepository
                .findByTenantIdAndPlanIdOrderByFeatureCodeAsc(requiredTenantId, requiredPlanId)
                .stream()
                .map(EntitlementService::toView)
                .toList();
    }

    /**
     * 授权客户权益，同一客户、功能与周期起点唯一。
     */
    @Transactional
    public EntitlementView grant(GrantEntitlementRequest request) {
        if (request == null) {
            throw invalid("request", "请求体不能为空");
        }
        UUID tenantId = EntitlementRules.requireId(request.tenantId(), "tenantId", "租户 ID");
        UUID customerId = EntitlementRules.requireId(request.customerId(), "customerId", "客户 ID");
        String featureCode = EntitlementRules.requireFeatureCode(request.featureCode());
        Long limitValue = EntitlementRules.requireLimitValue(request.limitValue());
        EntitlementRules.requirePeriod(request.periodStart(), request.periodEnd());
        requireFeature(tenantId, featureCode);
        Instant periodStart = EntitlementRules.normalizeInstant(request.periodStart());
        Instant periodEnd = EntitlementRules.normalizeInstant(request.periodEnd());
        if (customerEntitlementRepository.existsByTenantIdAndCustomerIdAndFeatureCodeAndPeriodStart(
                tenantId, customerId, featureCode, periodStart)) {
            throw entitlementConflict();
        }

        Instant now = Instant.now();
        CustomerEntitlementEntity entitlement = new CustomerEntitlementEntity();
        entitlement.setId(UUID.randomUUID());
        entitlement.setTenantId(tenantId);
        entitlement.setCustomerId(customerId);
        entitlement.setFeatureCode(featureCode);
        entitlement.setLimitValue(limitValue);
        entitlement.setUsedValue(0L);
        entitlement.setPeriodStart(periodStart);
        entitlement.setPeriodEnd(periodEnd);
        entitlement.setStatus(EntitlementRules.statusFor(periodEnd, now));
        entitlement.setCreatedAt(now);
        entitlement.setUpdatedAt(now);
        try {
            customerEntitlementRepository.saveAndFlush(entitlement);
        } catch (DataIntegrityViolationException exception) {
            throw entitlementConflict();
        }
        return toView(entitlement);
    }

    /**
     * 按客户分页查询权益，按周期起点倒序。
     */
    @Transactional(readOnly = true)
    public Page<EntitlementView> listEntitlements(UUID tenantId, UUID customerId,
                                                  int page, int size) {
        UUID requiredTenantId = requireTenantId(tenantId);
        UUID requiredCustomerId = EntitlementRules.requireId(
                customerId, "customerId", "客户 ID");
        int safeSize = size < 1 ? 20 : Math.min(size, 100);
        return customerEntitlementRepository
                .findPageByTenantAndCustomer(requiredTenantId, requiredCustomerId,
                        PageRequest.of(Math.max(page, 0), safeSize))
                .map(EntitlementService::toView);
    }

    /**
     * 开放 API 分页：按租户与客户查询当前有效权益，使用数据库分页。
     */
    @Transactional(readOnly = true)
    public Page<EntitlementView> pageEntitlementsForTenant(UUID customerId, UUID tenantId,
                                                           int page, int size) {
        UUID requiredCustomerId = EntitlementRules.requireId(
                customerId, "customerId", "客户 ID");
        UUID requiredTenantId = EntitlementRules.requireId(tenantId, "tenantId", "租户 ID");
        int safeSize = size < 1 ? 20 : Math.min(size, 100);
        Instant now = Instant.now();
        return customerEntitlementRepository.pageEffectiveByTenantAndCustomer(
                        requiredTenantId, requiredCustomerId,
                        EntitlementRules.STATUS_ACTIVE, now,
                        PageRequest.of(Math.max(page, 0), safeSize))
                .map(EntitlementService::toView);
    }

    /**
     * 检查客户当前是否拥有可用权益。
     */
    @Transactional(readOnly = true)
    public EntitlementCheckView check(UUID tenantId, CheckEntitlementRequest request) {
        UUID requiredTenantId = requireTenantId(tenantId);
        if (request == null) {
            throw invalid("request", "请求体不能为空");
        }
        UUID customerId = EntitlementRules.requireId(request.customerId(), "customerId", "客户 ID");
        String featureCode = EntitlementRules.requireFeatureCode(request.featureCode());
        Instant now = Instant.now();
        CustomerEntitlementEntity entitlement = customerEntitlementRepository
                .findFirstByTenantIdAndCustomerIdAndFeatureCodeAndStatusAndPeriodStartLessThanEqualAndPeriodEndGreaterThanEqualOrderByPeriodStartDesc(
                        requiredTenantId, customerId, featureCode,
                        EntitlementRules.STATUS_ACTIVE, now, now)
                .orElse(null);
        return evaluate(entitlement, now);
    }

    /**
     * 扣减配额。悲观锁读取权益行，避免并发超发。
     */
    @Transactional
    public EntitlementCheckView consume(UUID tenantId, ConsumeEntitlementRequest request) {
        UUID requiredTenantId = requireTenantId(tenantId);
        if (request == null) {
            throw invalid("request", "请求体不能为空");
        }
        UUID customerId = EntitlementRules.requireId(request.customerId(), "customerId", "客户 ID");
        String featureCode = EntitlementRules.requireFeatureCode(request.featureCode());
        long amount = EntitlementRules.requireAmount(request.amount());
        FeatureEntity feature = requireFeature(requiredTenantId, featureCode);
        if (!EntitlementRules.TYPE_QUOTA.equals(feature.getType())) {
            throw new BareZenException(CommonErrorCode.INVALID_ARGUMENT,
                    INVALID_ARGUMENT_MESSAGE,
                    Map.of("featureCode", "BOOLEAN 类型功能不支持扣减"));
        }

        Instant now = Instant.now();
        List<CustomerEntitlementEntity> candidates = request.subscriptionId() == null
                ? customerEntitlementRepository.findActiveForUpdate(requiredTenantId,
                        customerId, featureCode, EntitlementRules.STATUS_ACTIVE, now)
                : customerEntitlementRepository.findActiveBySubscriptionForUpdate(
                        requiredTenantId, customerId, featureCode, request.subscriptionId(),
                        EntitlementRules.STATUS_ACTIVE, now);
        CustomerEntitlementEntity entitlement = candidates.stream()
                .findFirst()
                .orElseThrow(EntitlementService::entitlementNotFound);
        if (!EntitlementRules.isUsable(entitlement.getStatus(), entitlement.getPeriodStart(),
                entitlement.getPeriodEnd(), now)) {
            throw new BareZenException(CommonErrorCode.CONFLICT,
                    "权益不在有效期内", Map.of("featureCode", "权益不在有效期内"));
        }
        Long limitValue = entitlement.getLimitValue();
        long usedValue = entitlement.getUsedValue();
        if (limitValue != null && amount > limitValue - usedValue) {
            throw new BareZenException(CommonErrorCode.CONFLICT,
                    "用量超出配额", Map.of("amount", "用量超出配额"));
        }
        entitlement.setUsedValue(usedValue + amount);
        entitlement.setUpdatedAt(now);
        customerEntitlementRepository.saveAndFlush(entitlement);
        return evaluate(entitlement, now);
    }

    private static EntitlementCheckView evaluate(CustomerEntitlementEntity entitlement, Instant now) {
        if (entitlement == null) {
            return new EntitlementCheckView(false, null, null, null, null);
        }
        if (!EntitlementRules.isUsable(entitlement.getStatus(), entitlement.getPeriodStart(),
                entitlement.getPeriodEnd(), now)) {
            return new EntitlementCheckView(false, null, entitlement.getUsedValue(), null,
                    entitlement.getPeriodEnd());
        }
        Long limitValue = entitlement.getLimitValue();
        return new EntitlementCheckView(true, limitValue, entitlement.getUsedValue(),
                EntitlementRules.remaining(limitValue, entitlement.getUsedValue()),
                entitlement.getPeriodEnd());
    }

    private FeatureEntity requireFeature(UUID tenantId, String featureCode) {
        return featureRepository.findByTenantIdAndCode(tenantId, featureCode)
                .orElseThrow(() -> featureNotFound(featureCode));
    }

    private static UUID requireTenantId(UUID tenantId) {
        if (tenantId == null) {
            throw invalid("tenantId", "租户 ID 不能为空");
        }
        return tenantId;
    }

    private static FeatureView toView(FeatureEntity feature) {
        return new FeatureView(feature.getId(), feature.getTenantId(), feature.getCode(),
                feature.getName(), feature.getType(), feature.getCreatedAt());
    }

    private static PlanFeatureView toView(PlanFeatureEntity planFeature) {
        return new PlanFeatureView(planFeature.getId(), planFeature.getTenantId(),
                planFeature.getPlanId(), planFeature.getFeatureCode(),
                planFeature.getLimitValue(), planFeature.getCreatedAt());
    }

    private static EntitlementView toView(CustomerEntitlementEntity entitlement) {
        return new EntitlementView(entitlement.getId(), entitlement.getTenantId(),
                entitlement.getCustomerId(), entitlement.getFeatureCode(),
                entitlement.getLimitValue(), entitlement.getUsedValue(),
                entitlement.getPeriodStart(), entitlement.getPeriodEnd(),
                entitlement.getStatus(), entitlement.getCreatedAt(),
                entitlement.getUpdatedAt());
    }

    private static BareZenException featureNotFound(String featureCode) {
        return new BareZenException(CommonErrorCode.NOT_FOUND,
                "功能不存在", Map.of("featureCode", "功能不存在"));
    }

    private static BareZenException entitlementNotFound() {
        return new BareZenException(CommonErrorCode.NOT_FOUND,
                "权益不存在", Map.of("featureCode", "权益不存在"));
    }

    private static BareZenException codeConflict() {
        return new BareZenException(CommonErrorCode.CONFLICT,
                "功能编码已存在", Map.of("code", "功能编码已存在"));
    }

    private static BareZenException planFeatureConflict() {
        return new BareZenException(CommonErrorCode.CONFLICT,
                "套餐功能已绑定", Map.of("featureCode", "套餐功能已绑定"));
    }

    private static BareZenException entitlementConflict() {
        return new BareZenException(CommonErrorCode.CONFLICT,
                "权益已授权", Map.of("periodStart", "同一客户、功能与周期起点的权益已存在"));
    }

    private static BareZenException invalid(String field, String hint) {
        return new BareZenException(CommonErrorCode.INVALID_ARGUMENT,
                INVALID_ARGUMENT_MESSAGE, Map.of(field, hint));
    }
}