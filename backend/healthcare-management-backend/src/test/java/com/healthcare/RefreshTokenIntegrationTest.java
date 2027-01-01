package com.healthcare;

import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.healthcare.entity.PasswordResetToken;
import com.healthcare.entity.UserAccount;
import com.healthcare.repository.PasswordResetTokenRepository;
import com.healthcare.repository.RefreshTokenRepository;
import com.healthcare.repository.UserAccountRepository;
import jakarta.servlet.http.Cookie;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.HexFormat;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.MediaType;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

@SpringBootTest
@AutoConfigureMockMvc
@TestPropertySource(properties = {
        "spring.datasource.url=jdbc:h2:mem:refresh_token_test;DB_CLOSE_DELAY=-1",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "app.jwt-secret=AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA="
})
class RefreshTokenIntegrationTest extends DatabaseTestSupport {
    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired UserAccountRepository users;
    @Autowired RefreshTokenRepository refreshTokens;
    @Autowired PasswordResetTokenRepository resetTokens;
    @Autowired PasswordEncoder passwords;
    @MockBean JavaMailSender mailSender;

    @BeforeEach
    void clearAccountsAndSessions() {
        resetTokens.deleteAll();
        refreshTokens.deleteAll();
        users.deleteAll();
    }

    @Test
    void rotatesRefreshTokensAndRevokesTheFamilyWhenAnOldTokenIsReused() throws Exception {
        UserAccount account = createVerifiedPatient();
        Session initial = login(account.getEmail(), "example-password-123");

        String loginCookie = initial.result().getResponse().getHeader("Set-Cookie");
        assertNotNull(loginCookie);
        assertTrue(loginCookie.contains("HttpOnly"));
        assertTrue(loginCookie.contains("Secure"));
        assertTrue(loginCookie.contains("SameSite=Strict"));
        assertTrue(loginCookie.contains("Path=/api/auth"));
        assertFalse(refreshTokens.existsById(initial.refreshToken()));

        MvcResult rotated = mvc.perform(refreshRequest(initial.refreshToken()))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.tokenType").value("Bearer"))
                .andReturn();
        String currentRefreshToken = rotated.getResponse().getCookie("refresh_token").getValue();
        String accessToken = json.readTree(rotated.getResponse().getContentAsString())
                .get("accessToken").asText();
        assertNotEquals(initial.refreshToken(), currentRefreshToken);
        mvc.perform(get("/auth/me").header("Authorization", "Bearer " + accessToken))
                .andExpect(status().isOk());

        mvc.perform(refreshRequest(initial.refreshToken()))
                .andExpect(status().isNoContent())
                .andExpect(header().string("Set-Cookie",
                        org.hamcrest.Matchers.containsString("Max-Age=0")));
        mvc.perform(get("/auth/me").header("Authorization", "Bearer " + accessToken))
                .andExpect(status().isUnauthorized());
        mvc.perform(refreshRequest(currentRefreshToken))
                .andExpect(status().isNoContent());
    }

    @Test
    void logoutRevokesRefreshAndAccessTokensForTheCurrentSession() throws Exception {
        UserAccount account = createVerifiedPatient();
        Session session = login(account.getEmail(), "example-password-123");
        String accessToken = json.readTree(session.result().getResponse().getContentAsString())
                .get("accessToken").asText();

        mvc.perform(logoutRequest(session.refreshToken()))
                .andExpect(status().isNoContent())
                .andExpect(header().string("Set-Cookie",
                        org.hamcrest.Matchers.containsString("Max-Age=0")));
        mvc.perform(get("/auth/me").header("Authorization", "Bearer " + accessToken))
                .andExpect(status().isUnauthorized());
        mvc.perform(refreshRequest(session.refreshToken()))
                .andExpect(status().isNoContent());
    }

    @Test
    void passwordChangesAndResetsRevokeRefreshSessions() throws Exception {
        UserAccount account = createVerifiedPatient();
        Session changedPasswordSession = login(account.getEmail(), "example-password-123");
        String changeAccessToken = accessToken(changedPasswordSession);

        mvc.perform(post("/auth/change-password")
                        .header("Authorization", "Bearer " + changeAccessToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of(
                                "currentPassword", "example-password-123",
                                "newPassword", "replacement-password-456"))))
                .andExpect(status().isNoContent())
                .andExpect(header().string("Set-Cookie",
                        org.hamcrest.Matchers.containsString("Max-Age=0")));
        mvc.perform(refreshRequest(changedPasswordSession.refreshToken()))
                .andExpect(status().isNoContent());

        Session resetPasswordSession = login(account.getEmail(), "replacement-password-456");
        String resetToken = "reset-token-for-session-revocation";
        Instant now = Instant.now();
        resetTokens.save(new PasswordResetToken(hash(resetToken), account, now, now.plusSeconds(1800)));
        mvc.perform(post("/auth/password-resets")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of(
                                "token", resetToken,
                                "newPassword", "recovered-password-789"))))
                .andExpect(status().isNoContent())
                .andExpect(header().string("Set-Cookie",
                        org.hamcrest.Matchers.containsString("Max-Age=0")));
        mvc.perform(get("/auth/me").header("Authorization", "Bearer " + accessToken(resetPasswordSession)))
                .andExpect(status().isUnauthorized());
        mvc.perform(refreshRequest(resetPasswordSession.refreshToken()))
                .andExpect(status().isNoContent());
    }

    @Test
    void refreshRejectsCrossOriginRequestsWithoutConsumingTheToken() throws Exception {
        UserAccount account = createVerifiedPatient();
        Session session = login(account.getEmail(), "example-password-123");

        mvc.perform(post("/auth/refresh")
                        .header("Origin", "https://attacker.example")
                        .cookie(new Cookie("refresh_token", session.refreshToken())))
                .andExpect(status().isForbidden());

        mvc.perform(refreshRequest(session.refreshToken()))
                .andExpect(status().isOk());
    }

    private UserAccount createVerifiedPatient() {
        UserAccount account = users.save(new UserAccount("refresh@example.com",
                passwords.encode("example-password-123"), UserAccount.Role.PATIENT));
        users.markEmailVerified(account.getId());
        return users.findById(account.getId()).orElseThrow();
    }

    private Session login(String email, String password) throws Exception {
        MvcResult result = mvc.perform(post("/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of("email", email, "password", password))))
                .andExpect(status().isOk())
                .andReturn();
        Cookie cookie = result.getResponse().getCookie("refresh_token");
        assertNotNull(cookie);
        return new Session(result, cookie.getValue());
    }

    private MockHttpServletRequestBuilder refreshRequest(String refreshToken) {
        return post("/auth/refresh")
                .header("Origin", "http://localhost:4200")
                .cookie(new Cookie("refresh_token", refreshToken));
    }

    private MockHttpServletRequestBuilder logoutRequest(String refreshToken) {
        return post("/auth/logout")
                .header("Origin", "http://localhost:4200")
                .cookie(new Cookie("refresh_token", refreshToken));
    }

    private String accessToken(Session session) throws Exception {
        return json.readTree(session.result().getResponse().getContentAsString())
                .get("accessToken").asText();
    }

    private static String hash(String token) throws Exception {
        return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                .digest(token.getBytes(StandardCharsets.UTF_8)));
    }

    private record Session(MvcResult result, String refreshToken) {
    }
}
