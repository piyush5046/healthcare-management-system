package com.healthcare;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.fasterxml.jackson.databind.JsonNode;
import com.healthcare.repository.UserAccountRepository;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.test.context.TestPropertySource;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@TestPropertySource(properties = {
        "spring.datasource.url=jdbc:h2:mem:http_error_test;DB_CLOSE_DELAY=-1",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "app.jwt-secret=AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA="
})
class HttpErrorIntegrationTest extends DatabaseTestSupport {
    @Autowired TestRestTemplate http;
    @Autowired UserAccountRepository users;
    @MockBean JavaMailSender mailSender;

    @Test
    void applicationErrorsRetainTheirStatusOverHttp() {
        Map<String, String> credentials = Map.of("email", "patient@example.com", "password", "patient-password-123");
        assertEquals(HttpStatus.CREATED, http.postForEntity("/auth/register", credentials, JsonNode.class).getStatusCode());
        assertEquals(HttpStatus.CONFLICT, http.postForEntity("/auth/register", credentials, JsonNode.class).getStatusCode());
        users.markEmailVerified(users.findByEmail("patient@example.com").orElseThrow().getId());

        JsonNode token = http.postForEntity("/auth/login", credentials, JsonNode.class).getBody();
        HttpHeaders headers = new HttpHeaders();
        headers.setBearerAuth(token.get("accessToken").asText());
        ResponseEntity<Void> missingProfile = http.exchange("/patients/me", HttpMethod.GET,
                new HttpEntity<>(headers), Void.class);
        assertEquals(HttpStatus.NOT_FOUND, missingProfile.getStatusCode());
        assertEquals(HttpStatus.UNAUTHORIZED, http.getForEntity("/patients/me", Void.class).getStatusCode());
    }
}
