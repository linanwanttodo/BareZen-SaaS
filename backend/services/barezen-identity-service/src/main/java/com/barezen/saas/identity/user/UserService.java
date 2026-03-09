package com.barezen.saas.identity.user;

import com.barezen.saas.common.core.error.BareZenException;
import com.barezen.saas.common.core.error.CommonErrorCode;
import com.barezen.saas.identity.auth.IssuedToken;
import com.barezen.saas.identity.auth.JwtService;
import com.barezen.saas.identity.web.CreateUserRequest;
import com.barezen.saas.identity.web.TokenResponse;
import com.barezen.saas.identity.web.UserView;
import java.time.Instant;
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
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;

    public UserService(UserRepository userRepository,
                       PasswordEncoder passwordEncoder,
                       JwtService jwtService) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.jwtService = jwtService;
    }

    /**
     * 创建用户。邮箱统一转为小写，重复邮箱返回冲突。
     */
    @Transactional
    public UserView createUser(CreateUserRequest request) {
        String email = normalizeEmail(request.email());
        if (userRepository.existsByEmail(email)) {
            throw emailConflict();
        }

        Instant now = Instant.now();
        UserEntity user = new UserEntity();
        user.setId(UUID.randomUUID());
        user.setEmail(email);
        user.setPasswordHash(passwordEncoder.encode(request.password()));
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
     * 校验凭证并签发令牌。邮箱不存在与密码错误使用同一错误码和文案。
     */
    @Transactional(readOnly = true)
    public TokenResponse login(String email, String password) {
        UserEntity user = userRepository.findByEmail(normalizeEmail(email)).orElse(null);
        if (user == null) {
            passwordEncoder.matches(password, DUMMY_PASSWORD_HASH);
            throw invalidCredentials();
        }
        if (!passwordEncoder.matches(password, user.getPasswordHash())) {
            throw invalidCredentials();
        }
        if (user.getStatus() != UserStatus.ACTIVE) {
            throw invalidCredentials();
        }

        List<String> roles = roleCodes(user);
        IssuedToken token = jwtService.issue(user.getId(), roles);
        return new TokenResponse(token.accessToken(), TokenResponse.BEARER, token.expiresInSeconds(),
                user.getId(), user.getDisplayName(), roles);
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

    private static BareZenException emailConflict() {
        return new BareZenException(CommonErrorCode.CONFLICT, "邮箱已被注册",
                Map.of("email", "该邮箱已被注册"));
    }

    private static BareZenException invalidCredentials() {
        return new BareZenException(CommonErrorCode.UNAUTHORIZED, INVALID_CREDENTIALS_MESSAGE);
    }
}