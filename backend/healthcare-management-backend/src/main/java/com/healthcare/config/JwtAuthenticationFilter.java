package com.healthcare.config;

import com.healthcare.repository.UserAccountRepository;
import com.healthcare.service.RefreshTokenService;
import io.jsonwebtoken.JwtException;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.List;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

public class JwtAuthenticationFilter extends OncePerRequestFilter {
    private final TokenService tokens;
    private final UserAccountRepository users;
    private final RefreshTokenService refreshTokens;

    public JwtAuthenticationFilter(TokenService tokens, UserAccountRepository users,
                                   RefreshTokenService refreshTokens) {
        this.tokens = tokens;
        this.users = users;
        this.refreshTokens = refreshTokens;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return "POST".equals(request.getMethod())
                && (request.getRequestURI().endsWith("/auth/password-reset-requests")
                || request.getRequestURI().endsWith("/auth/password-resets")
                || request.getRequestURI().endsWith("/auth/email-verification-requests")
                || request.getRequestURI().endsWith("/auth/email-verifications")
                || request.getRequestURI().endsWith("/auth/doctor-invitations/accept")
                || request.getRequestURI().endsWith("/auth/refresh")
                || request.getRequestURI().endsWith("/auth/logout"));
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String authorization = request.getHeader("Authorization");
        if (authorization != null && authorization.startsWith("Bearer ")) {
            TokenService.TokenClaims claims;
            try {
                claims = tokens.claims(authorization.substring(7));
            } catch (JwtException | IllegalArgumentException ex) {
                response.sendError(HttpServletResponse.SC_UNAUTHORIZED);
                return;
            }
            users.findById(claims.userId())
                    .filter(user -> user.isAccountActive())
                    .filter(user -> user.getTokenVersion() == claims.version())
                    .filter(user -> claims.sessionId() == null
                            || refreshTokens.hasActiveFamily(claims.sessionId(), user.getId()))
                    .ifPresent(user -> {
                        var authentication = new UsernamePasswordAuthenticationToken(
                                user.getId(), null, List.of(new SimpleGrantedAuthority("ROLE_" + user.getRole())));
                        SecurityContextHolder.getContext().setAuthentication(authentication);
                    });
        }
        chain.doFilter(request, response);
    }
}
