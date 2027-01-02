package com.healthcare;

import static org.awaitility.Awaitility.await;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.doThrow;

import com.healthcare.entity.UserAccount;
import com.healthcare.repository.UserAccountRepository;
import com.healthcare.service.DoctorInvitationService;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mail.MailSendException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.test.context.TestPropertySource;

@SpringBootTest
@TestPropertySource(properties = {
        "spring.datasource.url=jdbc:h2:mem:invitation_scheduling_test;DB_CLOSE_DELAY=-1",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "app.jwt-secret=AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=",
        "app.invitation-outbox.poll-interval-ms=100"
})
class DoctorInvitationSchedulingIntegrationTest extends DatabaseTestSupport {
    @Autowired DoctorInvitationService invitations;
    @Autowired UserAccountRepository users;
    @Autowired JdbcTemplate jdbc;
    @MockBean JavaMailSender mailSender;

    @Test
    void schedulerRetriesAQueuedInvitationWithoutAnotherRequest() {
        Long adminId = users.save(new UserAccount("outbox-admin@example.com", "test-hash", UserAccount.Role.ADMIN)).getId();
        doThrow(new MailSendException("SMTP unavailable")).when(mailSender).send(any(SimpleMailMessage.class));
        Long doctorId = invitations.create("outbox-scheduled@example.com", "Scheduled Doctor", "General", adminId).getId();
        await().atMost(5, TimeUnit.SECONDS).untilAsserted(() -> assertEquals("SMTP_ERROR", jdbc.queryForObject(
                "SELECT delivery_error FROM doctor_invitations WHERE doctor_id = ?", String.class, doctorId)));
        doNothing().when(mailSender).send(any(SimpleMailMessage.class));
        jdbc.update("UPDATE doctor_invitations SET next_attempt_at = sent_at WHERE doctor_id = ?", doctorId);
        await().atMost(5, TimeUnit.SECONDS).untilAsserted(() -> assertEquals("SENT", jdbc.queryForObject(
                "SELECT delivery_status FROM doctor_invitations WHERE doctor_id = ?", String.class, doctorId)));
        assertEquals(2, jdbc.queryForObject("SELECT delivery_attempts FROM doctor_invitations WHERE doctor_id = ?",
                Integer.class, doctorId));
        assertEquals(null, jdbc.queryForObject("SELECT encrypted_token FROM doctor_invitations WHERE doctor_id = ?",
                String.class, doctorId));
    }
}
