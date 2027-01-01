package com.healthcare;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.healthcare.repository.UserAccountRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.TestPropertySource;

@SpringBootTest
@TestPropertySource(properties = {
        "spring.datasource.url=jdbc:h2:mem:bootstrap_test;DB_CLOSE_DELAY=-1",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "app.jwt-secret=AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=",
        "app.demo-admin.enabled=true",
        "app.demo-admin.email=ADMIN@example.com",
        "app.demo-admin.password=demo-password-123"
})
class DemoAdminIntegrationTest extends DatabaseTestSupport {
    @Autowired UserAccountRepository users;
    @Autowired PasswordEncoder passwords;

    @Test
    void createsNormalizedAdminWithHashedPassword() {
        var admin = users.findByEmail("admin@example.com").orElseThrow();
        assertEquals("ADMIN", admin.getRole());
        assertTrue(passwords.matches("demo-password-123", admin.getPasswordHash()));
    }
}
