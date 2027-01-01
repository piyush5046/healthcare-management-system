package com.healthcare.controller;

import com.healthcare.config.TokenService;
import com.healthcare.entity.UserAccount;
import com.healthcare.repository.UserAccountRepository;
import com.healthcare.service.AccountService;
import com.healthcare.service.AuditService;
import com.healthcare.service.AuthRateLimitService;
import com.healthcare.service.EmailVerificationService;
import com.healthcare.service.PasswordResetService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.http.CacheControl;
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
    private final UserAccountRepository users;
    private final PasswordEncoder passwords;
    private final TokenService tokens;
    private final AccountService accounts;
    private final AuditService audit;
    private final PasswordResetService passwordResets;
    private final EmailVerificationService emailVerifications;
    private final AuthRateLimitService authRateLimits;

    public AuthController(UserAccountRepository users, PasswordEncoder passwords, TokenService tokens,
                          AccountService accounts, AuditService audit, PasswordResetService passwordResets,
                          EmailVerificationService emailVerifications, AuthRateLimitService authRateLimits) {
        this.users = users;
        this.passwords = passwords;
        this.tokens = tokens;
        this.accounts = accounts;
        this.audit = audit;
        this.passwordResets = passwordResets;
        this.emailVerifications = emailVerifications;
        this.authRateLimits = authRateLimits;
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

    public record PasswordResetResponse(String message) { }

    public record AccountResponse(Long id, String email, String role) {
        static AccountResponse from(UserAccount user) {
            return new AccountResponse(user.getId(), user.getEmail(), user.getRole());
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
                .filter(UserAccount::isEmailVerified)
                .orElse(null);
        if (user == null) {
            authRateLimits.recordFailedLogin(credentials.email());
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Invalid credentials");
        }
        authRateLimits.clearFailedLogin(credentials.email());
        audit.record(user.getId(), "LOGIN", "ACCOUNT", user.getId());
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(new TokenResponse(tokens.issue(user), "Bearer", 900));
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
        audit.record(user.getId(), "PASSWORD_CHANGED", "ACCOUNT", user.getId());
        return ResponseEntity.noContent().cacheControl(CacheControl.noStore()).build();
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
        return ResponseEntity.noContent().cacheControl(CacheControl.noStore()).build();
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

    @GetMapping("/me")
    public AccountResponse me(Authentication authentication) {
        return users.findById((Long) authentication.getPrincipal())
                .map(AccountResponse::from)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED));
    }

}
