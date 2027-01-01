package com.healthcare;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.healthcare.entity.UserAccount;
import com.healthcare.repository.UserAccountRepository;
import java.util.Map;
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
import org.springframework.test.web.servlet.request.RequestPostProcessor;

@SpringBootTest
@AutoConfigureMockMvc
@TestPropertySource(properties = {
        "spring.datasource.url=jdbc:h2:mem:auth_rate_limit_test;DB_CLOSE_DELAY=-1",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "app.jwt-secret=AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=",
        "app.auth-rate-limit.login-ip-max-attempts=100",
        "app.auth-rate-limit.failed-login-email-max-attempts=2",
        "app.auth-rate-limit.registration-ip-max-attempts=2",
        "app.auth-rate-limit.email-request-ip-max-attempts=2",
        "app.auth-rate-limit.token-redemption-ip-max-attempts=100"
})
class AuthRateLimitIntegrationTest extends DatabaseTestSupport {
    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired UserAccountRepository users;
    @Autowired PasswordEncoder passwords;
    @MockBean JavaMailSender mailSender;

    @Test
    void registrationIsLimitedPerClientAddress() throws Exception {
        for (int attempt = 1; attempt <= 2; attempt++) {
            mvc.perform(post("/auth/register")
                            .with(fromIp("192.0.2.10"))
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(json.writeValueAsString(Map.of(
                                    "email", "rate-limit-" + attempt + "@example.com",
                                    "password", "example-password-123"))))
                    .andExpect(status().isCreated());
        }

        mvc.perform(post("/auth/register")
                        .with(fromIp("192.0.2.10"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of(
                                "email", "rate-limit-3@example.com",
                                "password", "example-password-123"))))
                .andExpect(status().isTooManyRequests())
                .andExpect(header().exists("Retry-After"))
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.error").value("Too many requests"));
    }

    @Test
    void failedLoginsAreLimitedPerNormalizedEmailAndSuccessfulLoginClearsFailures() throws Exception {
        UserAccount account = users.save(new UserAccount("limited@example.com",
                passwords.encode("example-password-123"), UserAccount.Role.PATIENT));
        users.markEmailVerified(account.getId());

        for (int attempt = 0; attempt < 2; attempt++) {
            login("limited@example.com", "wrong-password-123", "198.51.100." + (attempt + 1))
                    .andExpect(status().isUnauthorized());
        }
        login("LIMITED@example.com", "example-password-123", "198.51.100.3")
                .andExpect(status().isOk());
        for (int attempt = 0; attempt < 2; attempt++) {
            login("limited@example.com", "wrong-password-123", "198.51.100." + (attempt + 4))
                    .andExpect(status().isUnauthorized());
        }
        login("limited@example.com", "wrong-password-123", "198.51.100.6")
                .andExpect(status().isTooManyRequests())
                .andExpect(header().exists("Retry-After"))
                .andExpect(jsonPath("$.error").value("Too many requests"));
        login("unknown@example.com", "wrong-password-123", "198.51.100.6")
                .andExpect(status().isUnauthorized());
    }

    @Test
    void passwordResetAndVerificationRequestsHaveIndependentIpLimits() throws Exception {
        for (int attempt = 0; attempt < 2; attempt++) {
            mvc.perform(post("/auth/password-reset-requests")
                            .with(fromIp("203.0.113.10"))
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(json.writeValueAsString(Map.of("email", "unknown@example.com"))))
                    .andExpect(status().isAccepted());
            mvc.perform(post("/auth/email-verification-requests")
                            .with(fromIp("203.0.113.10"))
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(json.writeValueAsString(Map.of("email", "unknown@example.com"))))
                    .andExpect(status().isAccepted());
        }
        mvc.perform(post("/auth/password-reset-requests")
                        .with(fromIp("203.0.113.10"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of("email", "unknown@example.com"))))
                .andExpect(status().isTooManyRequests())
                .andExpect(header().exists("Retry-After"));
    }

    private org.springframework.test.web.servlet.ResultActions login(String email, String password, String ip)
            throws Exception {
        return mvc.perform(post("/auth/login")
                .with(fromIp(ip))
                .contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(Map.of("email", email, "password", password))));
    }

    private RequestPostProcessor fromIp(String ip) {
        return request -> {
            request.setRemoteAddr(ip);
            return request;
        };
    }
}
