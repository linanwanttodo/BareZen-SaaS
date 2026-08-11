package com.barezen.saas.identity.user;

import com.barezen.saas.common.core.error.BareZenException;
import com.barezen.saas.common.core.error.CommonErrorCode;
import com.barezen.saas.identity.auth.IssuedRefreshToken;
import com.barezen.saas.identity.auth.IssuedToken;
import com.barezen.saas.identity.auth.JwtService;
import com.barezen.saas.identity.auth.RefreshTokenService;
import com.barezen.saas.identity.rbac.LoginGuardService;
import com.barezen.saas.identity.rbac.RbacService;
import com.barezen.saas.identity.web.CreateRoleRequest;
import com.barezen.saas.identity.web.CreateUserRequest;
import com.barezen.saas.identity.web.RoleView;
import com.barezen.saas.identity.web.TokenResponse;
import com.barezen.saas.identity.web.UserView;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 用户与认证业务。
 */
@Service
public class UserService {

    private static final String INVALID_CREDENTIALS_MESSAGE = "邮箱或密码错误";
    private static final String DUMMY_PASSWORD_HASH =
            "$2a$10$bshsDdC9N6FTWpXF8pGQyuF3y5udNfGKBPOiODRH0En/r3.U2Cn3K";

    private final UserRepository userRepository;
    private final RoleRepository roleRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;
    private final RefreshTokenService refreshTokenService;
    private final LoginGuardService loginGuardService;
    private final RbacService rbacService;

    public UserService(UserRepository userRepository,
                       RoleRepository roleRepository,
                       PasswordEncoder passwordEncoder,
                       JwtService jwtService,
                       RefreshTokenService refreshTokenService,
                       LoginGuardService loginGuardService,
                       RbacService rbacService) {
        this.userRepository = userRepository;
        this.roleRepository = roleRepository;
        this.passwordEncoder = passwordEncoder;
        this.jwtService = jwtService;
        this.refreshTokenService = refreshTokenService;
        this.loginGuardService = loginGuardService;
        this.rbacService = rbacService;
    }

    /**
     * 创建用户。邮箱统一转为小写，重复邮箱返回冲突。
     */
    @Transactional
    public UserView createUser(CreateUserRequest request) {
        String email = normalizeEmail(request.email());
        String password = requireEncodablePassword(request.password());
        if (userRepository.existsByEmail(email)) {
            throw emailConflict();
        }

        Instant now = Instant.now();
        UserEntity user = new UserEntity();
        user.setId(UUID.randomUUID());
        user.setEmail(email);
        user.setPasswordHash(passwordEncoder.encode(password));
        user.setDisplayName(request.displayName().trim());
        user.setStatus(UserStatus.ACTIVE);
        user.setCreatedAt(now);
        user.setUpdatedAt(now);

        try {
            userRepository.saveAndFlush(user);
        } catch (DataIntegrityViolationException exception) {
            throw emailConflict();
        }
        return toView(user);
    }

    /**
     * 按 ID 查询用户。
     */
    @Transactional(readOnly = true)
    public UserView findById(UUID userId) {
        return userRepository.findById(userId)
                .map(UserService::toView)
                .orElseThrow(() -> new BareZenException(
                        CommonErrorCode.NOT_FOUND, "用户不存在", Map.of("id", "用户不存在")));
    }

    /**
     * 分页列出用户，按创建时间倒序。
     */
    @Transactional(readOnly = true)
    public org.springframework.data.domain.Page<UserView> listUsers(int page, int size) {
        int safeSize = size < 1 ? 20 : Math.min(size, 100);
        return userRepository
                .findAllByOrderByCreatedAtDesc(
                        org.springframework.data.domain.PageRequest.of(
                                Math.max(page, 0), safeSize))
                .map(UserService::toView);
    }

    /**
     * 列出全部角色，按编码升序。
     */
    @Transactional(readOnly = true)
    public List<RoleView> listRoles() {
        return roleRepository.findAllByOrderByCodeAsc().stream()
                .map(role -> new RoleView(role.getId(), role.getCode(), role.getName()))
                .toList();
    }

    /**
     * 按邮箱查询用户。
     */
    @Transactional(readOnly = true)
    public UserView findByEmail(String email) {
        return userRepository.findByEmail(normalizeEmail(email))
                .map(UserService::toView)
                .orElseThrow(() -> new BareZenException(
                        CommonErrorCode.NOT_FOUND, "用户不存在", Map.of("email", "用户不存在")));
    }

    /**
     * 创建角色。编码统一大写，重复编码返回冲突。
     */
    @Transactional
    public RoleView createRole(CreateRoleRequest request) {
        String code = request.code().trim().toUpperCase(Locale.ROOT);
        String name = request.name().trim();
        if (roleRepository.findByCode(code).isPresent()) {
            throw new BareZenException(CommonErrorCode.CONFLICT,
                    "角色编码已存在", Map.of("code", "角色编码已存在"));
        }
        RoleEntity role = new RoleEntity();
        role.setId(UUID.randomUUID());
        role.setCode(code);
        role.setName(name);
        try {
            roleRepository.saveAndFlush(role);
        } catch (DataIntegrityViolationException exception) {
            throw new BareZenException(CommonErrorCode.CONFLICT,
                    "角色编码已存在", Map.of("code", "角色编码已存在"));
        }
        return new RoleView(role.getId(), role.getCode(), role.getName());
    }

    /**
     * 替换用户角色。角色编码必须已存在，未知编码返回参数错误。
     */
    @Transactional
    public UserView assignRoles(UUID userId, List<String> roleCodes) {
        UserEntity user = userRepository.findById(requireId(userId, "userId"))
                .orElseThrow(UserService::userNotFound);
        List<String> requested = roleCodes == null ? List.of() : roleCodes.stream()
                .map(code -> code == null ? "" : code.trim().toUpperCase(Locale.ROOT))
                .filter(code -> !code.isEmpty())
                .distinct()
                .toList();
        if (requested.isEmpty()) {
            throw new BareZenException(CommonErrorCode.INVALID_ARGUMENT,
                    "请求参数不合法", Map.of("roles", "角色列表不能为空"));
        }
        List<RoleEntity> roles = roleRepository.findByCodeIn(requested);
        if (roles.size() != requested.size()) {
            throw new BareZenException(CommonErrorCode.INVALID_ARGUMENT,
                    "请求参数不合法", Map.of("roles", "存在未定义的角色编码"));
        }
        user.setRoles(new LinkedHashSet<>(roles));
        user.setUpdatedAt(Instant.now());
        userRepository.save(user);
        return toView(user);
    }

    /**
     * 校验凭证并签发访问令牌与刷新令牌。邮箱不存在与密码错误使用同一错误码和文案。
     * 登录尝试记录独立事务落库；同一邮箱窗口内失败达到上限后锁定。
     *
     * <p>本方法不开启事务：登录路径只有读查询与令牌签发，审计记录自身用
     * REQUIRES_NEW 写库。若外层事务持有连接，池（5 连接）会在并发登录时耗尽，
     * REQUIRES_NEW 拿不到第二个连接而挂起。</p>
     *
     * <p>ipAddress 与 userAgent 由调用方（Web 控制器）从当前请求取值后显式传入，
     * 记录时优雅降级为 null。</p>
     */
    public TokenResponse login(String email, String password, String ipAddress, String userAgent) {
        loginGuardService.lockedSecondsRemaining(email)
                .ifPresent(ignored -> {
                    loginGuardService.record(email, null, false,
                            LoginGuardService.REASON_LOCKED, ipAddress, userAgent);
                    throw LoginGuardService.locked();
                });

        UserEntity user = userRepository.findByEmail(normalizeEmail(email)).orElse(null);
        if (user == null) {
            passwordEncoder.matches(password, DUMMY_PASSWORD_HASH);
            loginGuardService.record(email, null, false,
                    LoginGuardService.REASON_BAD_CREDENTIALS, ipAddress, userAgent);
            throw invalidCredentials();
        }
        if (!passwordEncoder.matches(password, user.getPasswordHash())) {
            loginGuardService.record(email, user.getId(), false,
                    LoginGuardService.REASON_BAD_CREDENTIALS, ipAddress, userAgent);
            throw invalidCredentials();
        }
        if (user.getStatus() != UserStatus.ACTIVE) {
            loginGuardService.record(email, user.getId(), false,
                    LoginGuardService.REASON_DISABLED, ipAddress, userAgent);
            throw invalidCredentials();
        }

        loginGuardService.record(email, user.getId(), true, null, ipAddress, userAgent);
        return issueTokens(user);
    }

    /**
     * 用刷新令牌换取新的访问令牌与刷新令牌。旧刷新令牌立即失效。
     */
    @Transactional
    public TokenResponse refresh(String refreshToken) {
        UUID userId = refreshTokenService.consume(refreshToken);
        UserEntity user = userRepository.findById(userId)
                .filter(candidate -> candidate.getStatus() == UserStatus.ACTIVE)
                .orElseThrow(UserService::invalidRefreshToken);
        return issueTokens(user);
    }

    /**
     * 撤销刷新令牌。幂等，令牌不存在或已失效同样返回成功。
     */
    @Transactional
    public void logout(String refreshToken) {
        refreshTokenService.revoke(refreshToken);
    }

    /**
     * 查询用户最近 30 天登录记录。
     */
    @Transactional(readOnly = true)
    public List<com.barezen.saas.identity.rbac.LoginRecordEntity> recentLoginRecords(
            UUID userId) {
        requireId(userId, "userId");
        if (userRepository.findById(userId).isEmpty()) {
            throw userNotFound();
        }
        return loginGuardService.recentOfUser(userId);
    }

    private TokenResponse issueTokens(UserEntity user) {
        List<String> roles = roleCodes(user);
        List<String> permissions = rbacService.permissionsOfRoles(roles)
                .stream().sorted().toList();
        IssuedToken accessToken = jwtService.issue(user.getId(), roles, permissions);
        IssuedRefreshToken refreshToken = refreshTokenService.issue(user.getId());
        return new TokenResponse(accessToken.accessToken(), refreshToken.token(),
                TokenResponse.BEARER, accessToken.expiresInSeconds(),
                refreshToken.expiresInSeconds(), user.getId(), user.getDisplayName(), roles);
    }

    private static UUID requireId(UUID id, String field) {
        if (id == null) {
            throw new BareZenException(CommonErrorCode.INVALID_ARGUMENT,
                    "请求参数不合法", Map.of(field, field + " 不能为空"));
        }
        return id;
    }

    private static BareZenException userNotFound() {
        return new BareZenException(CommonErrorCode.NOT_FOUND,
                "用户不存在", Map.of("id", "用户不存在"));
    }

    private static UserView toView(UserEntity user) {
        return new UserView(user.getId(), user.getEmail(), user.getDisplayName(),
                user.getStatus().name(), roleCodes(user), user.getCreatedAt());
    }

    private static List<String> roleCodes(UserEntity user) {
        return user.getRoles().stream()
                .map(RoleEntity::getCode)
                .sorted()
                .toList();
    }

    private static String normalizeEmail(String email) {
        return email.trim().toLowerCase(Locale.ROOT);
    }

    /**
     * BCrypt 只处理前 72 字节，超长输入会被编码器拒绝，这里提前按 UTF-8 字节数校验。
     */
    private static String requireEncodablePassword(String password) {
        if (password.getBytes(StandardCharsets.UTF_8).length > 72) {
            throw new BareZenException(CommonErrorCode.INVALID_ARGUMENT,
                    "请求参数不合法", Map.of("password", "密码按 UTF-8 编码后不能超过72字节"));
        }
        return password;
    }

    private static BareZenException emailConflict() {
        return new BareZenException(CommonErrorCode.CONFLICT, "邮箱已被注册",
                Map.of("email", "该邮箱已被注册"));
    }

    private static BareZenException invalidCredentials() {
        return new BareZenException(CommonErrorCode.UNAUTHORIZED, INVALID_CREDENTIALS_MESSAGE);
    }

    private static BareZenException invalidRefreshToken() {
        return new BareZenException(CommonErrorCode.UNAUTHORIZED, "刷新令牌无效或已过期");
    }
}