package com.healthcare.controller;

import com.healthcare.config.TokenService;
import com.healthcare.entity.UserAccount;
import com.healthcare.repository.UserAccountRepository;
import com.healthcare.service.AccountService;
import com.healthcare.service.AuditService;
import com.healthcare.service.AuthRateLimitService;
import com.healthcare.service.EmailVerificationService;
import com.healthcare.service.DoctorInvitationService;
import com.healthcare.service.PasswordResetService;
import com.healthcare.service.RefreshTokenService;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.net.URI;
import java.util.Locale;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseCookie;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/auth")
public class AuthController {
    private static final String REFRESH_COOKIE_NAME = "refresh_token";
    private static final String REFRESH_COOKIE_PATH = "/api/auth";
    private final UserAccountRepository users;
    private final PasswordEncoder passwords;
    private final TokenService tokens;
    private final AccountService accounts;
    private final AuditService audit;
    private final PasswordResetService passwordResets;
    private final EmailVerificationService emailVerifications;
    private final DoctorInvitationService doctorInvitations;
    private final AuthRateLimitService authRateLimits;
    private final RefreshTokenService refreshTokens;
    private final boolean refreshCookieSecure;
    private final String frontendOrigin;

    public AuthController(UserAccountRepository users, PasswordEncoder passwords, TokenService tokens,
                          AccountService accounts, AuditService audit, PasswordResetService passwordResets,
                          EmailVerificationService emailVerifications, DoctorInvitationService doctorInvitations,
                          AuthRateLimitService authRateLimits,
                          RefreshTokenService refreshTokens,
                          @Value("${app.auth.refresh-cookie-secure:true}") boolean refreshCookieSecure,
                          @Value("${app.frontend-url}") String frontendUrl) {
        this.users = users;
        this.passwords = passwords;
        this.tokens = tokens;
        this.accounts = accounts;
        this.audit = audit;
        this.passwordResets = passwordResets;
        this.emailVerifications = emailVerifications;
        this.doctorInvitations = doctorInvitations;
        this.authRateLimits = authRateLimits;
        this.refreshTokens = refreshTokens;
        this.refreshCookieSecure = refreshCookieSecure;
        this.frontendOrigin = originOf(frontendUrl);
    }

    public record Credentials(@NotBlank @Email @Size(max = 254) String email,
                              @NotBlank @Size(min = 12, max = 72) String password) {
    }

    public record PasswordChangeRequest(@NotBlank @Size(max = 72) String currentPassword,
                                        @NotBlank @Size(min = 12, max = 72) String newPassword) {
    }

    public record PasswordResetRequest(@NotBlank @Email @Size(max = 254) String email) { }

    public record PasswordResetCompletion(@NotBlank @Size(max = 128) String token,
                                          @NotBlank @Size(min = 12, max = 72) String newPassword) { }

    public record EmailVerificationRequest(@NotBlank @Email @Size(max = 254) String email) { }

    public record EmailVerificationCompletion(@NotBlank @Size(max = 128) String token) { }

    public record DoctorInvitationCompletion(@NotBlank @Size(max = 128) String token,
                                              @NotBlank @Size(min = 12, max = 72) String password) { }

    public record PasswordResetResponse(String message) { }

    public record AccountResponse(Long id, String email, String role, boolean emailVerified) {
        static AccountResponse from(UserAccount user) {
            return new AccountResponse(user.getId(), user.getEmail(), user.getRole(), user.isEmailVerified());
        }
    }

    public record TokenResponse(String accessToken, String tokenType, long expiresIn) {
    }

    @PostMapping("/register")
    @ResponseStatus(HttpStatus.CREATED)
    @Transactional
    public AccountResponse register(@Valid @RequestBody Credentials credentials, HttpServletRequest request) {
        authRateLimits.checkRegistration(request.getRemoteAddr());
        UserAccount account = accounts.create(credentials.email(), credentials.password(), UserAccount.Role.PATIENT);
        emailVerifications.request(account.getEmail());
        audit.record(account.getId(), "ACCOUNT_REGISTERED", "ACCOUNT", account.getId());
        return AccountResponse.from(account);
    }

    @PostMapping("/login")
    @Transactional
    public ResponseEntity<TokenResponse> login(@Valid @RequestBody Credentials credentials,
                                               HttpServletRequest request) {
        authRateLimits.checkLogin(request.getRemoteAddr());
        AccountService.validatePassword(credentials.password());
        UserAccount user = users.findByEmail(AccountService.normalize(credentials.email()))
                .filter(account -> passwords.matches(credentials.password(), account.getPasswordHash()))
                .filter(UserAccount::isAccountActive)
                .filter(account -> UserAccount.Role.DOCTOR.name().equals(account.getRole()) || account.isEmailVerified())
                .orElse(null);
        if (user == null) {
            authRateLimits.recordFailedLogin(credentials.email());
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Invalid credentials");
        }
        authRateLimits.clearFailedLogin(credentials.email());
        audit.record(user.getId(), "LOGIN", "ACCOUNT", user.getId());
        refreshTokens.revoke(refreshTokenFrom(request));
        RefreshTokenService.Session session = refreshTokens.createSession(user);
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .header(HttpHeaders.SET_COOKIE, refreshCookie(session.refreshToken()).toString())
                .body(new TokenResponse(tokens.issue(user, session.familyId()), "Bearer", 900));
    }

    @PostMapping("/refresh")
    public ResponseEntity<TokenResponse> refresh(HttpServletRequest request) {
        validateOrigin(request);
        authRateLimits.checkTokenRedemption(request.getRemoteAddr());
        String refreshToken = refreshTokenFrom(request);
        if (refreshToken == null) {
            return ResponseEntity.noContent().cacheControl(CacheControl.noStore())
                    .header(HttpHeaders.SET_COOKIE, clearRefreshCookie().toString()).build();
        }
        RefreshTokenService.Session session = refreshTokens.rotate(refreshToken).orElse(null);
        if (session == null) {
            return ResponseEntity.noContent().cacheControl(CacheControl.noStore())
                    .header(HttpHeaders.SET_COOKIE, clearRefreshCookie().toString()).build();
        }
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .header(HttpHeaders.SET_COOKIE, refreshCookie(session.refreshToken()).toString())
                .body(new TokenResponse(tokens.issue(session.user(), session.familyId()), "Bearer", 900));
    }

    @PostMapping("/logout")
    public ResponseEntity<Void> logout(HttpServletRequest request) {
        validateOrigin(request);
        refreshTokens.revoke(refreshTokenFrom(request));
        return ResponseEntity.noContent().cacheControl(CacheControl.noStore())
                .header(HttpHeaders.SET_COOKIE, clearRefreshCookie().toString()).build();
    }

    @PostMapping("/change-password")
    @Transactional
    public ResponseEntity<Void> changePassword(@Valid @RequestBody PasswordChangeRequest request,
                                              Authentication authentication) {
        AccountService.validatePassword(request.newPassword());
        UserAccount user = users.findById((Long) authentication.getPrincipal())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED));
        if (!passwords.matches(request.currentPassword(), user.getPasswordHash())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Current password is incorrect");
        }
        if (users.changePassword(user.getId(), passwords.encode(request.newPassword())) != 1) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED);
        }
        passwordResets.invalidateForUser(user.getId());
        refreshTokens.revokeAllForUser(user.getId());
        audit.record(user.getId(), "PASSWORD_CHANGED", "ACCOUNT", user.getId());
        return ResponseEntity.noContent().cacheControl(CacheControl.noStore())
                .header(HttpHeaders.SET_COOKIE, clearRefreshCookie().toString()).build();
    }

    @PostMapping("/password-reset-requests")
    public ResponseEntity<PasswordResetResponse> requestPasswordReset(
            @Valid @RequestBody PasswordResetRequest resetRequest, HttpServletRequest request) {
        authRateLimits.checkPasswordResetRequest(request.getRemoteAddr());
        passwordResets.request(resetRequest.email());
        return ResponseEntity.accepted().cacheControl(CacheControl.noStore()).body(
                new PasswordResetResponse("If an account exists for that email, reset instructions will be sent."));
    }

    @PostMapping("/password-resets")
    public ResponseEntity<Void> resetPassword(@Valid @RequestBody PasswordResetCompletion resetRequest,
                                              HttpServletRequest request) {
        authRateLimits.checkTokenRedemption(request.getRemoteAddr());
        passwordResets.reset(resetRequest.token(), resetRequest.newPassword());
        return ResponseEntity.noContent().cacheControl(CacheControl.noStore())
                .header(HttpHeaders.SET_COOKIE, clearRefreshCookie().toString()).build();
    }

    @PostMapping("/email-verification-requests")
    public ResponseEntity<PasswordResetResponse> requestEmailVerification(
            @Valid @RequestBody EmailVerificationRequest verificationRequest, HttpServletRequest request) {
        authRateLimits.checkEmailVerificationRequest(request.getRemoteAddr());
        emailVerifications.request(verificationRequest.email());
        return ResponseEntity.accepted().cacheControl(CacheControl.noStore()).body(
                new PasswordResetResponse("If an account exists for that email, verification instructions will be sent."));
    }

    @PostMapping("/email-verifications")
    public ResponseEntity<Void> verifyEmail(@Valid @RequestBody EmailVerificationCompletion verificationRequest,
                                            HttpServletRequest request) {
        authRateLimits.checkTokenRedemption(request.getRemoteAddr());
        emailVerifications.verify(verificationRequest.token());
        return ResponseEntity.noContent().cacheControl(CacheControl.noStore()).build();
    }

    @PostMapping("/doctor-invitations/accept")
    public ResponseEntity<Void> acceptDoctorInvitation(@Valid @RequestBody DoctorInvitationCompletion invitation,
                                                        HttpServletRequest request) {
        authRateLimits.checkTokenRedemption(request.getRemoteAddr());
        doctorInvitations.accept(invitation.token(), invitation.password());
        return ResponseEntity.noContent().cacheControl(CacheControl.noStore()).build();
    }

    @GetMapping("/me")
    public AccountResponse me(Authentication authentication) {
        return users.findById((Long) authentication.getPrincipal())
                .map(AccountResponse::from)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED));
    }

    private String refreshTokenFrom(HttpServletRequest request) {
        Cookie[] cookies = request.getCookies();
        if (cookies == null) {
            return null;
        }
        for (Cookie cookie : cookies) {
            if (REFRESH_COOKIE_NAME.equals(cookie.getName())) {
                return cookie.getValue();
            }
        }
        return null;
    }

    private ResponseCookie refreshCookie(String value) {
        return ResponseCookie.from(REFRESH_COOKIE_NAME, value)
                .httpOnly(true)
                .secure(refreshCookieSecure)
                .sameSite("Strict")
                .path(REFRESH_COOKIE_PATH)
                .maxAge(RefreshTokenService.TOKEN_LIFETIME)
                .build();
    }

    private ResponseCookie clearRefreshCookie() {
        return ResponseCookie.from(REFRESH_COOKIE_NAME, "")
                .httpOnly(true)
                .secure(refreshCookieSecure)
                .sameSite("Strict")
                .path(REFRESH_COOKIE_PATH)
                .maxAge(0)
                .build();
    }

    private void validateOrigin(HttpServletRequest request) {
        String origin = request.getHeader(HttpHeaders.ORIGIN);
        if (origin == null || !frontendOrigin.equals(origin.toLowerCase(Locale.ROOT))) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Invalid request origin");
        }
    }

    private static String originOf(String url) {
        URI uri = URI.create(url);
        if (uri.getScheme() == null || uri.getRawAuthority() == null) {
            throw new IllegalArgumentException("Frontend URL must be absolute");
        }
        return (uri.getScheme() + "://" + uri.getRawAuthority()).toLowerCase(Locale.ROOT);
    }
}
