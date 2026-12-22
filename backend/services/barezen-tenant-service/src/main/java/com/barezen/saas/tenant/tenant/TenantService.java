package com.barezen.saas.tenant.tenant;

import com.barezen.saas.common.core.error.BareZenException;
import com.barezen.saas.common.core.error.CommonErrorCode;
import com.barezen.saas.tenant.application.ApiSecretCipher;
import com.barezen.saas.tenant.application.ApplicationStatus;
import com.barezen.saas.tenant.application.TenantApplicationEntity;
import com.barezen.saas.tenant.application.TenantApplicationRepository;
import com.barezen.saas.tenant.client.IdentityUserClient;
import com.barezen.saas.tenant.member.MemberRole;
import com.barezen.saas.tenant.member.MemberStatus;
import com.barezen.saas.tenant.member.TenantMemberEntity;
import com.barezen.saas.tenant.member.TenantMemberRepository;
import com.barezen.saas.tenant.web.AddMemberRequest;
import com.barezen.saas.tenant.web.ApplicationView;
import com.barezen.saas.tenant.web.CreateApplicationRequest;
import com.barezen.saas.tenant.web.CreateTenantRequest;
import com.barezen.saas.tenant.web.MemberView;
import com.barezen.saas.tenant.web.TenantView;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 租户、成员与开发者应用业务。
 */
@Service
public class TenantService {

    private static final String INVALID_ARGUMENT_MESSAGE = "请求参数不合法";
    private static final String SLUG_HINT = "slug 需为3到40位小写字母、数字或连字符，且首尾不能为连字符";
    private static final String NAME_HINT = "名称不能为空且长度不能超过100个字符";

    private final TenantRepository tenantRepository;
    private final TenantMemberRepository memberRepository;
    private final TenantApplicationRepository applicationRepository;
    private final com.barezen.saas.tenant.application.ApplicationAuditRepository auditRepository;
    private final IdentityUserClient identityUserClient;
    private final ApiSecretCipher secretCipher;

    public TenantService(TenantRepository tenantRepository,
                         TenantMemberRepository memberRepository,
                         TenantApplicationRepository applicationRepository,
                         com.barezen.saas.tenant.application.ApplicationAuditRepository
                                 auditRepository,
                         IdentityUserClient identityUserClient,
                         ApiSecretCipher secretCipher) {
        this.tenantRepository = tenantRepository;
        this.memberRepository = memberRepository;
        this.applicationRepository = applicationRepository;
        this.auditRepository = auditRepository;
        this.identityUserClient = identityUserClient;
        this.secretCipher = secretCipher;
    }

    /**
     * 创建租户。slug 重复返回冲突。
     */
    @Transactional
    public TenantView createTenant(CreateTenantRequest request) {
        String slug = request.slug() == null ? null : request.slug().trim();
        if (!TenantRules.isValidSlug(slug)) {
            throw new BareZenException(CommonErrorCode.INVALID_ARGUMENT,
                    INVALID_ARGUMENT_MESSAGE, Map.of("slug", SLUG_HINT));
        }
        String name = normalizeName(request.name());
        if (tenantRepository.existsBySlug(slug)) {
            throw slugConflict();
        }

        Instant now = Instant.now();
        TenantEntity tenant = new TenantEntity();
        tenant.setId(UUID.randomUUID());
        tenant.setName(name);
        tenant.setSlug(slug);
        tenant.setStatus(TenantStatus.ACTIVE);
        tenant.setCreatedAt(now);
        tenant.setUpdatedAt(now);

        try {
            tenantRepository.saveAndFlush(tenant);
        } catch (DataIntegrityViolationException exception) {
            throw slugConflict();
        }
        return toView(tenant);
    }

    /**
     * 按 ID 查询租户。
     */
    @Transactional(readOnly = true)
    public TenantView findById(UUID tenantId) {
        return toView(requireTenant(tenantId));
    }

    /**
     * 分页列出全部租户，按创建时间倒序。
     */
    @Transactional(readOnly = true)
    public Page<TenantView> listTenants(int page, int size) {
        return tenantRepository.findAllByOrderByCreatedAtDesc(pageRequest(page, size))
                .map(TenantService::toView);
    }

    /**
     * 平台统计：租户总数与启用数。
     */
    @Transactional(readOnly = true)
    public java.util.Map<String, Long> stats() {
        return java.util.Map.of(
                "total", tenantRepository.count(),
                "active", tenantRepository.countByStatus(TenantStatus.ACTIVE));
    }

    /**
     * 按 slug 查询租户。
     */
    @Transactional(readOnly = true)
    public TenantView findBySlug(String slug) {
        String normalized = slug == null ? null : slug.trim();
        if (normalized == null || normalized.isEmpty()) {
            throw new BareZenException(CommonErrorCode.INVALID_ARGUMENT,
                    INVALID_ARGUMENT_MESSAGE, Map.of("slug", "slug 不能为空"));
        }
        return tenantRepository.findBySlug(normalized)
                .map(TenantService::toView)
                .orElseThrow(() -> new BareZenException(CommonErrorCode.NOT_FOUND,
                        "租户不存在", Map.of("slug", "租户不存在")));
    }

    /**
     * 添加租户成员。同一租户下重复用户返回冲突。
     *
     * <p>只有平台管理员或本租户 ACTIVE 的 OWNER/ADMIN 可以添加成员；
     * 添加 OWNER 只允许平台管理员或 OWNER 操作。</p>
     */
    @Transactional
    public MemberView addMember(UUID tenantId, AddMemberRequest request, TenantCaller caller) {
        requireTenant(tenantId);
        TenantMemberEntity actor = requireMemberManager(tenantId, caller);
        if (request.userId() == null) {
            throw new BareZenException(CommonErrorCode.INVALID_ARGUMENT,
                    INVALID_ARGUMENT_MESSAGE, Map.of("userId", "用户 ID 不能为空"));
        }
        MemberRole role = TenantRules.parseRole(request.role());
        if (role == MemberRole.OWNER && !isOwnerActor(actor, caller)) {
            throw memberForbidden();
        }
        if (!identityUserClient.exists(request.userId())) {
            throw new BareZenException(CommonErrorCode.NOT_FOUND,
                    "用户不存在", Map.of("userId", "身份服务中不存在该用户"));
        }
        if (memberRepository.existsByTenantIdAndUserId(tenantId, request.userId())) {
            throw memberConflict();
        }

        TenantMemberEntity member = new TenantMemberEntity();
        member.setId(UUID.randomUUID());
        member.setTenantId(tenantId);
        member.setUserId(request.userId());
        member.setRole(role);
        member.setStatus(MemberStatus.ACTIVE);
        member.setCreatedAt(Instant.now());

        try {
            memberRepository.saveAndFlush(member);
        } catch (DataIntegrityViolationException exception) {
            throw memberConflict();
        }
        return toView(member);
    }

    /**
     * 调整成员角色。只有平台管理员或本租户 OWNER/ADMIN 可以操作；
     * 授予 OWNER 或降级现有 OWNER 只允许平台管理员或 OWNER。
     */
    @Transactional
    public MemberView changeMemberRole(UUID tenantId, UUID memberId, MemberRole role,
                                       TenantCaller caller) {
        TenantMemberEntity actor = requireMemberManager(tenantId, caller);
        TenantMemberEntity member = requireMember(tenantId, memberId);
        boolean ownerActor = isOwnerActor(actor, caller);
        if ((role == MemberRole.OWNER || member.getRole() == MemberRole.OWNER)
                && !ownerActor) {
            throw memberForbidden();
        }
        if (member.getRole() == MemberRole.OWNER && role != MemberRole.OWNER) {
            if (countOwners(tenantId) <= 1) {
                throw new BareZenException(CommonErrorCode.INVALID_ARGUMENT,
                        INVALID_ARGUMENT_MESSAGE,
                        Map.of("memberId", "租户必须保留一名 OWNER"));
            }
        }
        member.setRole(role);
        return toView(member);
    }

    /**
     * 移除成员。只有平台管理员或本租户 OWNER/ADMIN 可以操作；
     * 移除 OWNER 只允许平台管理员或 OWNER。
     */
    @Transactional
    public void removeMember(UUID tenantId, UUID memberId, TenantCaller caller) {
        TenantMemberEntity actor = requireMemberManager(tenantId, caller);
        TenantMemberEntity member = requireMember(tenantId, memberId);
        if (member.getRole() == MemberRole.OWNER && !isOwnerActor(actor, caller)) {
            throw memberForbidden();
        }
        if (member.getRole() == MemberRole.OWNER && countOwners(tenantId) <= 1) {
            throw new BareZenException(CommonErrorCode.INVALID_ARGUMENT,
                    INVALID_ARGUMENT_MESSAGE,
                    Map.of("memberId", "租户必须保留一名 OWNER"));
        }
        memberRepository.delete(member);
    }

    private TenantMemberEntity requireMemberManager(UUID tenantId, TenantCaller caller) {
        if (caller == null || caller.userId() == null) {
            throw new BareZenException(CommonErrorCode.UNAUTHORIZED,
                    "未认证或认证已失效", Map.of("userId", "缺少有效的调用者身份"));
        }
        if (caller.platformAdmin()) {
            return null;
        }
        TenantMemberEntity actor = memberRepository
                .findByTenantIdAndUserId(tenantId, caller.userId())
                .orElseThrow(TenantService::memberForbidden);
        if (actor.getStatus() != MemberStatus.ACTIVE
                || (actor.getRole() != MemberRole.OWNER
                        && actor.getRole() != MemberRole.ADMIN)) {
            throw memberForbidden();
        }
        return actor;
    }

    private static boolean isOwnerActor(TenantMemberEntity actor, TenantCaller caller) {
        return caller.platformAdmin()
                || (actor != null && actor.getRole() == MemberRole.OWNER);
    }

    private static BareZenException memberForbidden() {
        return new BareZenException(CommonErrorCode.FORBIDDEN,
                "无权管理租户成员", Map.of("role", "只有 OWNER 或 ADMIN 可以管理租户成员"));
    }

    private TenantMemberEntity requireMember(UUID tenantId, UUID memberId) {
        TenantMemberEntity member = memberRepository.findById(memberId)
                .orElseThrow(() -> new BareZenException(CommonErrorCode.NOT_FOUND,
                        "成员不存在", Map.of("memberId", "成员不存在")));
        if (!member.getTenantId().equals(tenantId)) {
            throw new BareZenException(CommonErrorCode.NOT_FOUND,
                    "成员不存在", Map.of("memberId", "成员不存在"));
        }
        return member;
    }

    private long countOwners(UUID tenantId) {
        return memberRepository.countByTenantIdAndRole(tenantId, MemberRole.OWNER);
    }

    /**
     * 按当前用户所属租户列出，供开发者门户使用。
     */
    @Transactional(readOnly = true)
    public List<TenantView> listTenantsForUser(UUID userId) {
        List<UUID> tenantIds = memberRepository.findByUserIdOrderByCreatedAtDesc(userId).stream()
                .map(TenantMemberEntity::getTenantId)
                .distinct()
                .toList();
        if (tenantIds.isEmpty()) {
            return List.of();
        }
        return tenantRepository.findAllById(tenantIds).stream()
                .sorted((left, right) -> right.getCreatedAt().compareTo(left.getCreatedAt()))
                .map(TenantService::toView)
                .toList();
    }

    /**
     * 查询用户所属租户的应用；非成员按租户不存在处理，避免枚举。
     */
    @Transactional(readOnly = true)
    public Page<ApplicationView> listApplicationsForUser(UUID tenantId, UUID userId,
                                                         int page, int size) {
        if (!memberRepository.existsByTenantIdAndUserId(tenantId, userId)) {
            throw new BareZenException(CommonErrorCode.NOT_FOUND,
                    "租户不存在", Map.of("id", "租户不存在"));
        }
        return listApplications(tenantId, page, size);
    }

    /**
     * 判断用户是否属于该租户，供租户级授权校验。
     */
    @Transactional(readOnly = true)
    public boolean isMember(UUID tenantId, UUID userId) {
        if (tenantId == null || userId == null) {
            return false;
        }
        return memberRepository.existsByTenantIdAndUserId(tenantId, userId);
    }

    /**
     * 查询租户成员列表。
     */
    @Transactional(readOnly = true)
    public List<MemberView> listMembers(UUID tenantId) {
        requireTenant(tenantId);
        return memberRepository.findByTenantIdOrderByCreatedAtAsc(tenantId).stream()
                .map(TenantService::toView)
                .toList();
    }

    /**
     * 创建开发者应用。同一租户下应用名称重复返回冲突。
     */
    @Transactional
    public ApplicationView createApplication(UUID tenantId, CreateApplicationRequest request,
                                             String actor) {
        requireTenant(tenantId);
        String name = normalizeName(request.name());
        if (applicationRepository.existsByTenantIdAndName(tenantId, name)) {
            throw applicationConflict();
        }

        TenantApplicationEntity application = new TenantApplicationEntity();
        application.setId(UUID.randomUUID());
        application.setTenantId(tenantId);
        application.setName(name);
        application.setClientId(TenantRules.newClientId());
        String apiKey = newApiKey();
        String apiSecret = newApiSecret();
        application.setApiKeyPrefix(apiKey.substring(0, 12));
        application.setApiKeyHash(hash(apiKey));
        application.setApiSecret(secretCipher.encrypt(apiSecret));
        application.setStatus(ApplicationStatus.ACTIVE);
        application.setCreatedAt(Instant.now());

        try {
            applicationRepository.saveAndFlush(application);
        } catch (DataIntegrityViolationException exception) {
            throw applicationConflict();
        }
        recordAudit(tenantId, application.getId(), "CREATED", actor, name);
        return toView(application, apiKey, apiSecret);
    }

    /**
     * 轮换应用 API Key，旧 Key 立即失效。
     */
    @Transactional
    public ApplicationView rotateApiKey(UUID tenantId, UUID applicationId, String actor) {
        TenantApplicationEntity application = requireApplication(tenantId, applicationId);
        if (application.getStatus() != ApplicationStatus.ACTIVE) {
            throw new BareZenException(CommonErrorCode.CONFLICT,
                    "应用已停用", Map.of("status", "停用应用不能轮换密钥"));
        }
        String apiKey = newApiKey();
        String apiSecret = newApiSecret();
        application.setApiKeyPrefix(apiKey.substring(0, 12));
        application.setApiKeyHash(hash(apiKey));
        application.setApiSecret(secretCipher.encrypt(apiSecret));
        applicationRepository.save(application);
        recordAudit(tenantId, applicationId, "KEY_ROTATED", actor, null);
        return toView(application, apiKey, apiSecret);
    }

    /**
     * 停用应用，API Key 立即失效。
     */
    @Transactional
    public ApplicationView disableApplication(UUID tenantId, UUID applicationId,
                                              String actor) {
        TenantApplicationEntity application = requireApplication(tenantId, applicationId);
        application.setStatus(ApplicationStatus.DISABLED);
        applicationRepository.save(application);
        recordAudit(tenantId, applicationId, "DISABLED", actor, null);
        return toView(application, null, null);
    }

    /**
     * 查询应用审计，按时间倒序。
     */
    @Transactional(readOnly = true)
    public java.util.List<com.barezen.saas.tenant.web.ApplicationAuditView> listAudit(
            UUID tenantId, UUID applicationId) {
        requireApplication(tenantId, applicationId);
        return auditRepository.findByApplicationIdOrderByCreatedAtDesc(applicationId).stream()
                .map(log -> new com.barezen.saas.tenant.web.ApplicationAuditView(log.getId(),
                        log.getApplicationId(), log.getAction(), log.getActor(),
                        log.getDetail(), log.getCreatedAt()))
                .toList();
    }

    private void recordAudit(UUID tenantId, UUID applicationId, String action, String actor,
                             String detail) {
        com.barezen.saas.tenant.application.ApplicationAuditEntity log =
                new com.barezen.saas.tenant.application.ApplicationAuditEntity();
        log.setId(UUID.randomUUID());
        log.setTenantId(tenantId);
        log.setApplicationId(applicationId);
        log.setAction(action);
        log.setActor(actor == null || actor.isBlank() ? "unknown" : actor.trim());
        log.setDetail(detail);
        log.setCreatedAt(Instant.now());
        auditRepository.save(log);
    }

    private TenantApplicationEntity requireApplication(UUID tenantId, UUID applicationId) {
        TenantApplicationEntity application = applicationRepository.findById(applicationId)
                .orElseThrow(() -> new BareZenException(CommonErrorCode.NOT_FOUND,
                        "应用不存在", Map.of("id", "应用不存在")));
        if (!application.getTenantId().equals(tenantId)) {
            throw new BareZenException(CommonErrorCode.NOT_FOUND,
                    "应用不存在", Map.of("id", "应用不存在"));
        }
        return application;
    }

    /**
     * 校验 API Key，返回应用信息。无效或停用时返回空。
     */
    @Transactional(readOnly = true)
    public java.util.Optional<ApplicationView> verifyApiKey(String rawKey) {
        if (rawKey == null || rawKey.isBlank()) {
            return java.util.Optional.empty();
        }
        return applicationRepository.findByApiKeyHash(hash(rawKey.trim()))
                .filter(application -> application.getStatus() == ApplicationStatus.ACTIVE)
                // verify 可能经 admin 路由暴露：绝不能返回签名密钥
                .map(application -> toView(application, null, null));
    }

    /**
     * 网关验签专用：按 API Key 返回应用标识与签名密钥原文。
     *
     * <p>只供未挂管理路由的内部接口调用，不能复用到管理端查询。</p>
     */
    @Transactional(readOnly = true)
    public java.util.Optional<com.barezen.saas.tenant.web.ApplicationCredentialsView>
            verifySignatureKey(String rawKey) {
        if (rawKey == null || rawKey.isBlank()) {
            return java.util.Optional.empty();
        }
        return applicationRepository.findByApiKeyHash(hash(rawKey.trim()))
                .filter(application -> application.getStatus() == ApplicationStatus.ACTIVE)
                .map(application -> new com.barezen.saas.tenant.web.ApplicationCredentialsView(
                        application.getId(), application.getTenantId(),
                        secretCipher.decrypt(application.getApiSecret())));
    }

    /**
     * 分页查询租户应用列表。
     */
    @Transactional(readOnly = true)
    public Page<ApplicationView> listApplications(UUID tenantId, int page, int size) {
        requireTenant(tenantId);
        return applicationRepository.findByTenantIdOrderByCreatedAtAsc(tenantId,
                        pageRequest(page, size))
                .map(application -> toView(application, null, null));
    }

    private static PageRequest pageRequest(int page, int size) {
        int safeSize = size < 1 ? 20 : Math.min(size, 100);
        return PageRequest.of(Math.max(page, 0), safeSize);
    }

    private TenantEntity requireTenant(UUID tenantId) {
        return tenantRepository.findById(tenantId)
                .orElseThrow(() -> new BareZenException(CommonErrorCode.NOT_FOUND,
                        "租户不存在", Map.of("id", "租户不存在")));
    }

    private static String normalizeName(String rawName) {
        String name = rawName == null ? "" : rawName.trim();
        if (name.isEmpty() || name.length() > 100) {
            throw new BareZenException(CommonErrorCode.INVALID_ARGUMENT,
                    INVALID_ARGUMENT_MESSAGE, Map.of("name", NAME_HINT));
        }
        return name;
    }

    private static TenantView toView(TenantEntity tenant) {
        return new TenantView(tenant.getId(), tenant.getName(), tenant.getSlug(),
                tenant.getStatus().name(), tenant.getCreatedAt(), tenant.getUpdatedAt());
    }

    private static MemberView toView(TenantMemberEntity member) {
        return new MemberView(member.getId(), member.getTenantId(), member.getUserId(),
                member.getRole().name(), member.getStatus().name(), member.getCreatedAt());
    }

    private static ApplicationView toView(TenantApplicationEntity application, String apiKey,
                                          String apiSecret) {
        return new ApplicationView(application.getId(), application.getTenantId(),
                application.getName(), application.getClientId(), application.getApiKeyPrefix(),
                apiKey, apiSecret, application.getStatus().name(), application.getCreatedAt());
    }

    private static String newApiKey() {
        byte[] raw = new byte[24];
        new SecureRandom().nextBytes(raw);
        return "bz_live_" + Base64.getUrlEncoder().withoutPadding().encodeToString(raw);
    }

    /**
     * 生成开放 API 请求签名密钥，32 字节随机值。
     */
    private static String newApiSecret() {
        byte[] raw = new byte[32];
        new SecureRandom().nextBytes(raw);
        return "bz_sk_" + Base64.getUrlEncoder().withoutPadding().encodeToString(raw);
    }

    private static String hash(String value) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception exception) {
            throw new IllegalStateException("无法计算 API Key 哈希", exception);
        }
    }

    private static BareZenException slugConflict() {
        return new BareZenException(CommonErrorCode.CONFLICT,
                "slug 已被使用", Map.of("slug", "该 slug 已被使用"));
    }

    private static BareZenException memberConflict() {
        return new BareZenException(CommonErrorCode.CONFLICT,
                "用户已是租户成员", Map.of("userId", "该用户已是租户成员"));
    }

    private static BareZenException applicationConflict() {
        return new BareZenException(CommonErrorCode.CONFLICT,
                "应用名称已被使用", Map.of("name", "该应用名称已被使用"));
    }
}