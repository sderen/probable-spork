package com.selcukgulderen.ticketing.auth;

import com.selcukgulderen.ticketing.audit.AuditAction;
import com.selcukgulderen.ticketing.audit.AuditService;
import com.selcukgulderen.ticketing.shared.Hashing;
import com.selcukgulderen.ticketing.shared.error.BusinessException;
import com.selcukgulderen.ticketing.shared.error.ErrorCode;
import com.selcukgulderen.ticketing.shared.security.JwtProperties;
import com.selcukgulderen.ticketing.shared.security.Role;
import com.selcukgulderen.ticketing.user.User;
import com.selcukgulderen.ticketing.user.UserRepository;
import com.selcukgulderen.ticketing.user.UserResponse;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Instant;
import java.util.Base64;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
class AuthService {

    private static final int REFRESH_TOKEN_BYTES = 32;
    private static final int BCRYPT_MAX_BYTES = 72;

    private final UserRepository users;
    private final RefreshTokenRepository refreshTokens;
    private final PasswordEncoder passwords;
    private final AccessTokenIssuer accessTokens;
    private final JwtProperties properties;
    private final AuditService audit;
    private final Clock clock;
    private final SecureRandom random = new SecureRandom();
    private final String unknownUserHash;

    AuthService(UserRepository users, RefreshTokenRepository refreshTokens, PasswordEncoder passwords,
                AccessTokenIssuer accessTokens, JwtProperties properties, AuditService audit, Clock clock) {
        this.users = users;
        this.refreshTokens = refreshTokens;
        this.passwords = passwords;
        this.accessTokens = accessTokens;
        this.properties = properties;
        this.audit = audit;
        this.clock = clock;
        this.unknownUserHash = passwords.encode("no user has this password");
    }

    /** Everyone starts as a customer. Only an admin can grant other roles. */
    @Transactional
    UserResponse register(String email, String password) {
        String normalized = User.normalizeEmail(email);
        if (users.existsByEmail(normalized)) {
            throw emailAlreadyUsed();
        }
        User user = new User(normalized, passwords.encode(password), Set.of(Role.CUSTOMER), clock.instant());
        try {
            users.saveAndFlush(user);
        } catch (DataIntegrityViolationException e) {
            throw emailAlreadyUsed();   // someone registered it between the check and the insert
        }
        audit.record(user.getId(), AuditAction.USER_REGISTERED, "User", user.getId());
        return UserResponse.from(user);
    }

    /** Failures are thrown without rolling back, so that the audit row for a failed login is kept. */
    @Transactional(noRollbackFor = BusinessException.class)
    TokenResponse login(String email, String password) {
        Optional<User> found = users.findByEmail(User.normalizeEmail(email));
        // Unknown emails also cost one BCrypt check, so response time does not reveal who has an account.
        String hash = found.map(User::getPasswordHash).orElse(unknownUserHash);
        boolean matches = password.getBytes(StandardCharsets.UTF_8).length <= BCRYPT_MAX_BYTES
                && passwords.matches(password, hash);
        if (found.isEmpty() || !matches) {
            UUID userId = found.map(User::getId).orElse(null);
            audit.record(null, AuditAction.LOGIN_FAILED, "User", userId);
            throw new BusinessException(ErrorCode.INVALID_CREDENTIALS, "Email or password is wrong.");
        }
        User user = found.get();
        user.loggedInAt(clock.instant());
        audit.record(user.getId(), AuditAction.LOGIN_SUCCEEDED, "User", user.getId());
        return issueTokens(user, UUID.randomUUID());
    }

    /**
     * Swaps a refresh token for a new pair. If a token comes back a second time, either the user or a
     * thief holds an old copy. We cannot tell which, so the whole family ends and the user logs in again.
     */
    @Transactional(noRollbackFor = BusinessException.class)
    TokenResponse refresh(String refreshToken) {
        Instant now = clock.instant();
        RefreshToken token = refreshTokens.findForUpdate(Hashing.sha256(refreshToken))
                .orElseThrow(AuthService::invalidRefreshToken);
        if (token.wasUsed()) {
            refreshTokens.revokeFamily(token.getFamilyId(), now);
            audit.record(token.getUserId(), AuditAction.REFRESH_TOKEN_REUSED, "User", token.getUserId());
            throw invalidRefreshToken();
        }
        if (!token.isUsable(now)) {
            throw invalidRefreshToken();
        }
        token.markUsed(now);
        User user = users.findById(token.getUserId()).orElseThrow(AuthService::invalidRefreshToken);
        return issueTokens(user, token.getFamilyId());
    }

    @Scheduled(fixedDelayString = "${app.cleanup-interval}")
    @Transactional
    void deleteExpiredRefreshTokens() {
        refreshTokens.deleteExpired(clock.instant());
    }

    private TokenResponse issueTokens(User user, UUID familyId) {
        byte[] bytes = new byte[REFRESH_TOKEN_BYTES];
        random.nextBytes(bytes);
        String refreshToken = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        Instant now = clock.instant();
        refreshTokens.save(new RefreshToken(user.getId(), familyId, Hashing.sha256(refreshToken),
                now, now.plus(properties.refreshTokenTtl())));
        return new TokenResponse(accessTokens.issueFor(user), refreshToken, "Bearer",
                properties.accessTokenTtl().toSeconds());
    }

    private static BusinessException emailAlreadyUsed() {
        return new BusinessException(ErrorCode.EMAIL_ALREADY_USED, "An account with this email already exists.");
    }

    private static BusinessException invalidRefreshToken() {
        return new BusinessException(ErrorCode.INVALID_REFRESH_TOKEN, "The refresh token is not valid. Log in again.");
    }
}
