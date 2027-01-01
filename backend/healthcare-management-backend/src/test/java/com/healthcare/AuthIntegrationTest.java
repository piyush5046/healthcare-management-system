package com.healthcare;

import static org.hamcrest.Matchers.startsWith;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.healthcare.entity.PasswordResetToken;
import com.healthcare.repository.EmailVerificationTokenRepository;
import com.healthcare.repository.PasswordResetTokenRepository;
import com.healthcare.repository.RefreshTokenRepository;
import com.healthcare.repository.UserAccountRepository;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.io.Decoders;
import io.jsonwebtoken.security.Keys;
import java.time.Instant;
import java.sql.Timestamp;
import java.util.Date;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.web.util.UriComponentsBuilder;
import org.mockito.ArgumentCaptor;

import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.verify;

@SpringBootTest
@AutoConfigureMockMvc
@TestPropertySource(properties = {
        "spring.datasource.url=jdbc:h2:mem:auth_test;DB_CLOSE_DELAY=-1",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "app.jwt-secret=AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=",
        "app.auth-rate-limit.login-ip-max-attempts=100000",
        "app.auth-rate-limit.failed-login-email-max-attempts=100000",
        "app.auth-rate-limit.registration-ip-max-attempts=100000",
        "app.auth-rate-limit.email-request-ip-max-attempts=100000",
        "app.auth-rate-limit.token-redemption-ip-max-attempts=100000"
})
class AuthIntegrationTest extends DatabaseTestSupport {
    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired UserAccountRepository users;
    @Autowired PasswordResetTokenRepository resetTokens;
    @Autowired RefreshTokenRepository refreshTokens;
    @Autowired EmailVerificationTokenRepository verificationTokens;
    @Autowired JdbcTemplate jdbc;
    @Autowired PasswordEncoder passwords;
    @MockBean JavaMailSender mailSender;

    @BeforeEach
    void clearUsers() {
        verificationTokens.deleteAll();
        resetTokens.deleteAll();
        refreshTokens.deleteAll();
        users.deleteAll();
    }

    @Test
    void registersOnlyPatientsAndAuthenticatesWithToken() throws Exception {
        mvc.perform(post("/auth/register").contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of("email", "PATIENT@example.com",
                                "password", "example-password-123", "role", "ADMIN"))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.email").value("patient@example.com"))
                .andExpect(jsonPath("$.role").value("PATIENT"))
                .andExpect(jsonPath("$.passwordHash").doesNotExist());

        var stored = users.findByEmail("patient@example.com").orElseThrow();
        org.junit.jupiter.api.Assertions.assertTrue(passwords.matches("example-password-123", stored.getPasswordHash()));
        org.junit.jupiter.api.Assertions.assertNotEquals("example-password-123", stored.getPasswordHash());
        org.junit.jupiter.api.Assertions.assertFalse(stored.isEmailVerified());
        mvc.perform(post("/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of("email", "patient@example.com",
                                "password", "example-password-123"))))
                .andExpect(status().isUnauthorized());

        ArgumentCaptor<SimpleMailMessage> verificationMessages = ArgumentCaptor.forClass(SimpleMailMessage.class);
        verify(mailSender, timeout(2000)).send(verificationMessages.capture());
        assertEquals("patient@example.com", verificationMessages.getValue().getTo()[0]);
        String verificationLink = verificationMessages.getValue().getText().lines()
                .filter(line -> line.startsWith("http://"))
                .findFirst().orElseThrow();
        String verificationToken = UriComponentsBuilder.fromUriString(verificationLink).build()
                .getQueryParams().getFirst("emailVerificationToken");
        org.junit.jupiter.api.Assertions.assertNotNull(verificationToken);
        assertEquals(1, verificationTokens.count());
        org.junit.jupiter.api.Assertions.assertNotEquals(
                verificationToken, verificationTokens.findAll().get(0).getTokenHash());

        mvc.perform(post("/auth/email-verifications").header("Authorization", "Bearer invalid")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of("token", verificationToken))))
                .andExpect(status().isNoContent())
                .andExpect(header().string("Cache-Control", "no-store"));
        org.junit.jupiter.api.Assertions.assertTrue(users.findByEmail("patient@example.com").orElseThrow().isEmailVerified());
        assertEquals(0, verificationTokens.count());
        mvc.perform(post("/auth/email-verifications").header("Authorization", "Bearer invalid")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of("token", verificationToken))))
                .andExpect(status().isBadRequest());

        String response = mvc.perform(post("/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of("email", "patient@example.com",
                                "password", "example-password-123"))))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.tokenType").value("Bearer"))
                .andExpect(jsonPath("$.accessToken", startsWith("ey")))
                .andReturn().getResponse().getContentAsString();
        String token = json.readTree(response).get("accessToken").asText();
        mvc.perform(get("/auth/me").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value("patient@example.com"))
                .andExpect(jsonPath("$.role").value("PATIENT"));
    }

    @Test
    void rejectsDuplicatesInvalidPasswordsAndCredentials() throws Exception {
        String valid = json.writeValueAsString(Map.of("email", "patient@example.com", "password", "example-password-123"));
        mvc.perform(post("/auth/register").contentType(MediaType.APPLICATION_JSON).content(valid))
                .andExpect(status().isCreated());
        mvc.perform(post("/auth/register").contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of("email", "PATIENT@example.com", "password", "example-password-123"))))
                .andExpect(status().isConflict());
        mvc.perform(post("/auth/register").contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of("email", "second@example.com", "password", "short"))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("Invalid request"));
        mvc.perform(post("/auth/register").contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of("email", "second@example.com", "password", "é".repeat(37)))))
                .andExpect(status().isBadRequest());
        mvc.perform(post("/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of("email", "patient@example.com", "password", "incorrect-password"))))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void emailVerificationRequestsAreGenericAndThrottled() throws Exception {
        mvc.perform(post("/auth/register").contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of("email", "verify-request@example.com",
                                "password", "example-password-123"))))
                .andExpect(status().isCreated());

        MvcResult unknown = mvc.perform(post("/auth/email-verification-requests")
                        .header("Authorization", "Bearer invalid")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of("email", "unknown@example.com"))))
                .andExpect(status().isAccepted())
                .andExpect(header().string("Cache-Control", "no-store"))
                .andReturn();
        MvcResult known = mvc.perform(post("/auth/email-verification-requests")
                        .header("Authorization", "Bearer invalid")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of("email", "verify-request@example.com"))))
                .andExpect(status().isAccepted())
                .andReturn();
        assertEquals(json.readTree(unknown.getResponse().getContentAsString()),
                json.readTree(known.getResponse().getContentAsString()));

        ArgumentCaptor<SimpleMailMessage> messages = ArgumentCaptor.forClass(SimpleMailMessage.class);
        verify(mailSender, timeout(2000).times(1)).send(messages.capture());
        assertEquals("verify-request@example.com", messages.getValue().getTo()[0]);
        assertEquals(1, verificationTokens.count());
    }

    @Test
    void expiredEmailVerificationTokensCannotVerifyAnAccount() throws Exception {
        mvc.perform(post("/auth/register").contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of("email", "expired-verification@example.com",
                                "password", "example-password-123"))))
                .andExpect(status().isCreated());
        ArgumentCaptor<SimpleMailMessage> messages = ArgumentCaptor.forClass(SimpleMailMessage.class);
        verify(mailSender, timeout(2000)).send(messages.capture());
        String link = messages.getValue().getText().lines()
                .filter(line -> line.startsWith("http://"))
                .findFirst().orElseThrow();
        String token = UriComponentsBuilder.fromUriString(link).build()
                .getQueryParams().getFirst("emailVerificationToken");
        String tokenHash = verificationTokens.findAll().get(0).getTokenHash();
        jdbc.update("UPDATE email_verification_tokens SET expires_at = ? WHERE token_hash = ?",
                Timestamp.from(Instant.now().minusSeconds(1)), tokenHash);

        mvc.perform(post("/auth/email-verifications").header("Authorization", "Bearer invalid")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of("token", token))))
                .andExpect(status().isBadRequest());
        org.junit.jupiter.api.Assertions.assertFalse(
                users.findByEmail("expired-verification@example.com").orElseThrow().isEmailVerified());
    }

    @Test
    void changingPasswordRequiresCurrentPasswordAndRevokesExistingTokens() throws Exception {
        String oldPassword = "example-password-123";
        String newPassword = "another-password-456";
        mvc.perform(post("/auth/register").contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of("email", "change-password@example.com",
                                "password", oldPassword))))
                .andExpect(status().isCreated());
        var account = users.findByEmail("change-password@example.com").orElseThrow();
        users.markEmailVerified(account.getId());
        resetTokens.save(new PasswordResetToken("a".repeat(64), account, Instant.now(),
                Instant.now().plusSeconds(1800)));

        String login = mvc.perform(post("/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of("email", "change-password@example.com",
                                "password", oldPassword))))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        String oldToken = json.readTree(login).get("accessToken").asText();

        mvc.perform(post("/auth/change-password").header("Authorization", "Bearer " + oldToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of("currentPassword", "incorrect-password",
                                "newPassword", newPassword))))
                .andExpect(status().isBadRequest());
        mvc.perform(get("/auth/me").header("Authorization", "Bearer " + oldToken))
                .andExpect(status().isOk());

        mvc.perform(post("/auth/change-password").header("Authorization", "Bearer " + oldToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of("currentPassword", oldPassword,
                                "newPassword", newPassword))))
                .andExpect(status().isNoContent())
                .andExpect(header().string("Cache-Control", "no-store"));
        mvc.perform(get("/auth/me").header("Authorization", "Bearer " + oldToken))
                .andExpect(status().isUnauthorized());
        assertEquals(0, resetTokens.count());
        mvc.perform(post("/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of("email", "change-password@example.com",
                                "password", oldPassword))))
                .andExpect(status().isUnauthorized());
        mvc.perform(post("/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of("email", "change-password@example.com",
                                "password", newPassword))))
                .andExpect(status().isOk());
        assertEquals(1, users.findByEmail("change-password@example.com").orElseThrow().getTokenVersion());
    }

    @Test
    void passwordResetUsesGenericResponsesAndSingleUseTokenToRevokeSessions() throws Exception {
        String oldPassword = "example-password-123";
        String newPassword = "recovered-password-456";
        mvc.perform(post("/auth/register").contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of("email", "recovery@example.com",
                                "password", oldPassword))))
                .andExpect(status().isCreated());
        users.markEmailVerified(users.findByEmail("recovery@example.com").orElseThrow().getId());

        String login = mvc.perform(post("/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of("email", "recovery@example.com",
                                "password", oldPassword))))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        String oldToken = json.readTree(login).get("accessToken").asText();

        MvcResult unknown = mvc.perform(post("/auth/password-reset-requests").header("Authorization", "Bearer invalid")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of("email", "unknown@example.com"))))
                .andExpect(status().isAccepted())
                .andExpect(header().string("Cache-Control", "no-store"))
                .andReturn();
        MvcResult known = mvc.perform(post("/auth/password-reset-requests").header("Authorization", "Bearer invalid")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of("email", "recovery@example.com"))))
                .andExpect(status().isAccepted())
                .andReturn();
        assertEquals(json.readTree(unknown.getResponse().getContentAsString()),
                json.readTree(known.getResponse().getContentAsString()));
        MvcResult repeated = mvc.perform(post("/auth/password-reset-requests").header("Authorization", "Bearer invalid")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of("email", "recovery@example.com"))))
                .andExpect(status().isAccepted())
                .andReturn();
        assertEquals(json.readTree(known.getResponse().getContentAsString()),
                json.readTree(repeated.getResponse().getContentAsString()));

        ArgumentCaptor<SimpleMailMessage> messages = ArgumentCaptor.forClass(SimpleMailMessage.class);
        verify(mailSender, timeout(2000).times(2)).send(messages.capture());
        SimpleMailMessage resetMessage = messages.getAllValues().stream()
                .filter(message -> message.getSubject().startsWith("Reset your"))
                .findFirst().orElseThrow();
        assertEquals("recovery@example.com", resetMessage.getTo()[0]);
        String link = resetMessage.getText().lines()
                .filter(line -> line.startsWith("http://"))
                .findFirst().orElseThrow();
        String token = UriComponentsBuilder.fromUriString(link).build()
                .getQueryParams().getFirst("passwordResetToken");
        org.junit.jupiter.api.Assertions.assertNotNull(token);
        assertEquals(1, resetTokens.count());
        org.junit.jupiter.api.Assertions.assertNotEquals(token, resetTokens.findAll().get(0).getTokenHash());

        mvc.perform(post("/auth/password-resets").header("Authorization", "Bearer invalid")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of("token", token, "newPassword", newPassword))))
                .andExpect(status().isNoContent())
                .andExpect(header().string("Cache-Control", "no-store"));
        mvc.perform(get("/auth/me").header("Authorization", "Bearer " + oldToken))
                .andExpect(status().isUnauthorized());
        mvc.perform(post("/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of("email", "recovery@example.com",
                                "password", oldPassword))))
                .andExpect(status().isUnauthorized());
        mvc.perform(post("/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of("email", "recovery@example.com",
                                "password", newPassword))))
                .andExpect(status().isOk());
        mvc.perform(post("/auth/password-resets").header("Authorization", "Bearer invalid")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of("token", token, "newPassword", oldPassword))))
                .andExpect(status().isBadRequest());
        assertEquals(0, resetTokens.count());
    }

    @Test
    void expiredPasswordResetTokensCannotChangeThePassword() throws Exception {
        String oldPassword = "example-password-123";
        mvc.perform(post("/auth/register").contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of("email", "expired-reset@example.com",
                                "password", oldPassword))))
                .andExpect(status().isCreated());
        mvc.perform(post("/auth/password-reset-requests").header("Authorization", "Bearer invalid")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of("email", "expired-reset@example.com"))))
                .andExpect(status().isAccepted());

        ArgumentCaptor<SimpleMailMessage> messages = ArgumentCaptor.forClass(SimpleMailMessage.class);
        verify(mailSender, timeout(2000).times(2)).send(messages.capture());
        SimpleMailMessage resetMessage = messages.getAllValues().stream()
                .filter(message -> message.getSubject().startsWith("Reset your"))
                .findFirst().orElseThrow();
        String link = resetMessage.getText().lines()
                .filter(line -> line.startsWith("http://"))
                .findFirst().orElseThrow();
        String token = UriComponentsBuilder.fromUriString(link).build()
                .getQueryParams().getFirst("passwordResetToken");
        String tokenHash = resetTokens.findAll().get(0).getTokenHash();
        jdbc.update("UPDATE password_reset_tokens SET expires_at = ? WHERE token_hash = ?",
                Timestamp.from(Instant.now().minusSeconds(1)), tokenHash);

        mvc.perform(post("/auth/password-resets").header("Authorization", "Bearer invalid")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of("token", token, "newPassword", "recovered-password-456"))))
                .andExpect(status().isBadRequest());
        org.junit.jupiter.api.Assertions.assertTrue(passwords.matches(oldPassword,
                users.findByEmail("expired-reset@example.com").orElseThrow().getPasswordHash()));
    }

    @Test
    void requiresAValidTokenForProtectedEndpoints() throws Exception {
        mvc.perform(get("/auth/me")).andExpect(status().isUnauthorized());
        mvc.perform(get("/auth/me").header("Authorization", "Bearer invalid"))
                .andExpect(status().isUnauthorized());
        String expired = Jwts.builder().subject("1")
                .expiration(Date.from(Instant.now().minusSeconds(1)))
                .signWith(Keys.hmacShaKeyFor(Decoders.BASE64.decode("AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=")))
                .compact();
        mvc.perform(get("/auth/me").header("Authorization", "Bearer " + expired))
                .andExpect(status().isUnauthorized());
        String legacy = Jwts.builder().subject("1")
                .expiration(Date.from(Instant.now().plusSeconds(60)))
                .signWith(Keys.hmacShaKeyFor(Decoders.BASE64.decode("AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=")))
                .compact();
        mvc.perform(get("/auth/me").header("Authorization", "Bearer " + legacy))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void simultaneousRegistrationReturnsConflictForDuplicateEmail() throws Exception {
        String body = json.writeValueAsString(Map.of("email", "race@example.com", "password", "example-password-123"));
        var executor = Executors.newFixedThreadPool(2);
        var start = new CountDownLatch(1);
        try {
            var one = executor.submit(() -> {
                start.await();
                return mvc.perform(post("/auth/register").contentType(MediaType.APPLICATION_JSON).content(body))
                        .andReturn().getResponse().getStatus();
            });
            var two = executor.submit(() -> {
                start.await();
                return mvc.perform(post("/auth/register").contentType(MediaType.APPLICATION_JSON).content(body))
                        .andReturn().getResponse().getStatus();
            });
            start.countDown();
            assertEquals(java.util.List.of(201, 409),
                    java.util.stream.Stream.of(one.get(15, TimeUnit.SECONDS), two.get(15, TimeUnit.SECONDS)).sorted().toList());
        } finally {
            executor.shutdownNow();
        }
    }
}
