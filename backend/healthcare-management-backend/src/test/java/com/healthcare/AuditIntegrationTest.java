package com.healthcare;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.healthcare.entity.AuditEvent;
import com.healthcare.repository.AuditEventRepository;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;

@SpringBootTest
@AutoConfigureMockMvc
@TestPropertySource(properties = {
        "spring.datasource.url=jdbc:h2:mem:audit_test;DB_CLOSE_DELAY=-1",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "app.jwt-secret=AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA="
})
class AuditIntegrationTest extends DatabaseTestSupport {
    @Autowired MockMvc mvc;
    @Autowired AuditEventRepository events;
    @MockBean JavaMailSender mailSender;

    @BeforeEach
    void clearEvents() {
        events.deleteAll();
    }

    @Test
    void adminsCanSearchAndPaginateEventsWithoutClinicalContent() throws Exception {
        events.saveAll(List.of(
                new AuditEvent(41L, "PROFILE_READ", "PATIENT", 7L),
                new AuditEvent(41L, "MEDICAL_HISTORY_READ", "PATIENT_MEDICAL_HISTORY", 7L),
                new AuditEvent(42L, "PROFILE_READ", "PATIENT", 8L)));
        Instant from = Instant.now().minusSeconds(60);
        Instant through = Instant.now().plusSeconds(60);

        mvc.perform(get("/audit-events")
                        .with(user("admin").roles("ADMIN"))
                        .param("actorId", "41")
                        .param("action", "read")
                        .param("resourceType", "patient")
                        .param("resourceId", "7")
                        .param("from", from.toString())
                        .param("through", through.toString())
                        .param("page", "0")
                        .param("size", "1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(1))
                .andExpect(jsonPath("$.content[0].actorId").value(41))
                .andExpect(jsonPath("$.content[0].resourceId").value(7))
                .andExpect(jsonPath("$.content[0].allergies").doesNotExist())
                .andExpect(jsonPath("$.totalElements").value(2))
                .andExpect(jsonPath("$.totalPages").value(2))
                .andExpect(jsonPath("$.page").value(0));

        mvc.perform(get("/audit-events")
                        .with(user("admin").roles("ADMIN"))
                        .param("actorId", "41")
                        .param("action", "read")
                        .param("resourceType", "patient")
                        .param("resourceId", "7")
                        .param("page", "1")
                        .param("size", "1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(1))
                .andExpect(jsonPath("$.totalElements").value(2))
                .andExpect(jsonPath("$.page").value(1));
    }

    @Test
    void auditFeedRemainsAdminOnly() throws Exception {
        mvc.perform(get("/audit-events").with(user("patient").roles("PATIENT")))
                .andExpect(status().isForbidden());
    }

    @Test
    void rejectsInvalidPageSizeAndDateRange() throws Exception {
        mvc.perform(get("/audit-events")
                        .with(user("admin").roles("ADMIN"))
                        .param("size", "101"))
                .andExpect(status().isBadRequest());

        mvc.perform(get("/audit-events")
                        .with(user("admin").roles("ADMIN"))
                        .param("from", "2025-01-02T00:00:00Z")
                        .param("through", "2025-01-01T00:00:00Z"))
                .andExpect(status().isBadRequest());
    }
}
