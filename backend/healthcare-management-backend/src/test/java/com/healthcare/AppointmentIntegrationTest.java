package com.healthcare;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.ArgumentMatchers.any;
import static org.awaitility.Awaitility.await;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.healthcare.entity.AuditEvent;
import com.healthcare.entity.UserAccount;
import com.healthcare.entity.Notification;
import com.healthcare.repository.NotificationRepository;
import com.healthcare.repository.AuditEventRepository;
import com.healthcare.repository.UserAccountRepository;
import com.healthcare.service.AppointmentService;
import com.healthcare.service.AppointmentReminderService;
import com.healthcare.service.AppointmentWaitlistService;
import com.healthcare.service.DoctorInvitationDeliveryService;
import com.healthcare.service.DoctorInvitationService;
import com.healthcare.service.FollowUpTaskReminderService;
import com.healthcare.service.VisitFollowUpReminderService;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.MailSendException;
import org.springframework.mail.javamail.JavaMailSender;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.NestedExceptionUtils;
import org.springframework.dao.DataAccessException;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

@SpringBootTest
@AutoConfigureMockMvc
@TestPropertySource(properties = {
        "spring.datasource.url=jdbc:h2:mem:appointments_test;DB_CLOSE_DELAY=-1",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "app.jwt-secret=AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=",
        "app.auth-rate-limit.login-ip-max-attempts=100000",
        "app.auth-rate-limit.failed-login-email-max-attempts=100000",
        "app.auth-rate-limit.registration-ip-max-attempts=100000",
        "app.auth-rate-limit.email-request-ip-max-attempts=100000",
        "app.auth-rate-limit.token-redemption-ip-max-attempts=100000",
        "app.invitation-outbox.poll-interval-ms=3600000"
})
class AppointmentIntegrationTest extends DatabaseTestSupport {
    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired UserAccountRepository users;
    @Autowired NotificationRepository notifications;
    @Autowired AuditEventRepository auditEvents;
    @Autowired PasswordEncoder passwords;
    @Autowired JdbcTemplate jdbc;
    @Autowired AppointmentService appointmentService;
    @Autowired AppointmentReminderService appointmentReminders;
    @Autowired AppointmentWaitlistService appointmentWaitlist;
    @Autowired FollowUpTaskReminderService followUpTaskReminders;
    @Autowired VisitFollowUpReminderService visitFollowUpReminders;
    @Autowired DoctorInvitationDeliveryService invitationDelivery;
    @Autowired DoctorInvitationService doctorInvitations;
    @Autowired PlatformTransactionManager transactionManager;
    @MockBean JavaMailSender mailSender;

    @BeforeEach
    void admin() {
        if (!users.existsByEmail("admin@example.com")) {
            users.save(new UserAccount("admin@example.com", passwords.encode("admin-password-123"), UserAccount.Role.ADMIN));
        }
    }

    @Test
    void doctorInvitationsRequireActivationAndSupportResendExpiryAndRevocation() throws Exception {
        String admin = login("admin@example.com", "admin-password-123");
        register("invite-patient@example.com");
        String patient = login("invite-patient@example.com", "patient-password-123");
        String email = "invited-clinician@example.com";
        long doctorId = body(send(post("/doctors"), admin, Map.of(
                "email", email, "name", "Invited Clinician", "specialization", "General"))
                .andExpect(status().isCreated())).path("id").asLong();
        long userId = users.findByEmail(email).orElseThrow().getId();
        assertFalse(users.findById(userId).orElseThrow().isAccountActive());
        String first = invitationTokenFor(email, 1);
        assertEquals(0, jdbc.queryForObject("SELECT COUNT(*) FROM doctor_invitations WHERE token_hash = ?",
                Integer.class, first));
        send(post("/auth/login"), null, Map.of("email", email, "password", "doctor-password-123"))
                .andExpect(status().isUnauthorized());
        mvc.perform(get("/doctors").header("Authorization", "Bearer " + patient))
                .andExpect(status().isOk()).andExpect(jsonPath("$[?(@.name == 'Invited Clinician')]").isEmpty());
        mvc.perform(get("/doctors/" + doctorId + "/slots").param("date", LocalDate.now().toString())
                .header("Authorization", "Bearer " + patient)).andExpect(status().isNotFound());
        send(post("/patients/me/medical-history/access-grants"), patient,
                Map.of("doctorId", doctorId, "durationDays", 30)).andExpect(status().isNotFound());
        mvc.perform(get("/doctors/invitations").header("Authorization", "Bearer " + patient))
                .andExpect(status().isForbidden());
        mvc.perform(get("/doctors/invitations").header("Authorization", "Bearer " + admin))
                .andExpect(status().isOk()).andExpect(jsonPath("$[?(@.doctorId == " + doctorId + ")]").isNotEmpty());
        send(post("/auth/password-reset-requests"), null, Map.of("email", email)).andExpect(status().isAccepted());
        assertEquals(0, jdbc.queryForObject("SELECT COUNT(*) FROM password_reset_tokens WHERE user_id = ?",
                Integer.class, userId));

        send(post("/doctors/invitations/" + doctorId + "/resend"), admin, Map.of())
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("PENDING"));
        String second = invitationTokenFor(email, 2);
        assertFalse(first.equals(second));
        send(post("/auth/doctor-invitations/accept"), null,
                Map.of("token", first, "password", "doctor-password-123")).andExpect(status().isBadRequest());
        mvc.perform(delete("/doctors/invitations/" + doctorId).header("Authorization", "Bearer " + admin))
                .andExpect(status().isNoContent());
        send(post("/auth/doctor-invitations/accept"), null,
                Map.of("token", second, "password", "doctor-password-123")).andExpect(status().isBadRequest());
        mvc.perform(get("/doctors/invitations").header("Authorization", "Bearer " + admin))
                .andExpect(status().isOk()).andExpect(jsonPath("$[?(@.doctorId == " + doctorId
                        + " && @.status == 'REVOKED')]").isNotEmpty());
        send(post("/doctors/invitations/" + doctorId + "/resend"), admin, Map.of()).andExpect(status().isOk());
        String third = invitationTokenFor(email, 3);
        jdbc.update("UPDATE doctor_invitations SET expires_at = sent_at WHERE doctor_id = ?", doctorId);
        send(post("/auth/doctor-invitations/accept"), null,
                Map.of("token", third, "password", "doctor-password-123")).andExpect(status().isBadRequest());
        send(post("/doctors/invitations/" + doctorId + "/resend"), admin, Map.of()).andExpect(status().isOk());
        String fourth = invitationTokenFor(email, 4);
        send(post("/auth/doctor-invitations/accept"), null, Map.of("token", fourth, "password", "short"))
                .andExpect(status().isBadRequest());
        send(post("/auth/doctor-invitations/accept"), null, Map.of("token", fourth, "password", "doctor-password-123"))
                .andExpect(status().isNoContent());
        send(post("/auth/doctor-invitations/accept"), null, Map.of("token", fourth, "password", "doctor-password-123"))
                .andExpect(status().isBadRequest());
        assertTrue(users.findById(userId).orElseThrow().isEmailVerified());
        assertTrue(users.findById(userId).orElseThrow().isAccountActive());
        String doctor = login(email, "doctor-password-123");
        mvc.perform(get("/auth/me").header("Authorization", "Bearer " + doctor))
                .andExpect(status().isOk()).andExpect(jsonPath("$.emailVerified").value(true));
        mvc.perform(get("/doctors").header("Authorization", "Bearer " + patient))
                .andExpect(status().isOk()).andExpect(jsonPath("$[?(@.name == 'Invited Clinician')]").isNotEmpty());
        send(post("/doctors/invitations/" + doctorId + "/resend"), admin, Map.of())
                .andExpect(status().isConflict());
    }

    @Test
    void invitationDeliveryRecoversAnInterruptedAttemptAndRetriesTheSameLink() throws Exception {
        String admin = login("admin@example.com", "admin-password-123");
        doThrow(new MailSendException("SMTP unavailable")).when(mailSender).send(any(SimpleMailMessage.class));
        long doctorId = body(send(post("/doctors"), admin, Map.of(
                "email", "delivery-test@example.com", "name", "Delivery Doctor", "specialization", "General"))
                .andExpect(status().isCreated())).path("id").asLong();
        await().atMost(5, TimeUnit.SECONDS).untilAsserted(() -> assertEquals(1, jdbc.queryForObject(
                "SELECT delivery_attempts FROM doctor_invitations WHERE doctor_id = ?", Integer.class, doctorId)));
        await().atMost(5, TimeUnit.SECONDS).untilAsserted(() -> assertEquals("SMTP_ERROR", jdbc.queryForObject(
                "SELECT delivery_error FROM doctor_invitations WHERE doctor_id = ?", String.class, doctorId)));
        String firstToken = invitationTokenFor("delivery-test@example.com", 1);
        String ciphertext = jdbc.queryForObject("SELECT encrypted_token FROM doctor_invitations WHERE doctor_id = ?",
                String.class, doctorId);
        assertNotNull(ciphertext);
        assertFalse(ciphertext.contains(firstToken));
        invitationDelivery.dispatchDue();
        verify(mailSender, org.mockito.Mockito.times(1)).send(any(SimpleMailMessage.class));
        String invitationList = mvc.perform(get("/doctors/invitations").header("Authorization", "Bearer " + admin))
                .andExpect(status().isOk()).andExpect(jsonPath("$[?(@.doctorId == " + doctorId
                        + " && @.deliveryStatus == 'QUEUED' && @.deliveryAttempts == 1)]").isNotEmpty())
                .andReturn().getResponse().getContentAsString();
        assertFalse(invitationList.contains(firstToken));
        assertFalse(invitationList.contains(ciphertext));
        Instant nextAttempt = null;
        for (JsonNode item : json.readTree(invitationList)) {
            if (item.path("doctorId").asLong() == doctorId) {
                nextAttempt = Instant.parse(item.path("nextAttemptAt").asText());
            }
        }
        assertNotNull(nextAttempt);
        assertTrue(nextAttempt.isAfter(Instant.now().plusSeconds(50)));
        assertTrue(nextAttempt.isBefore(Instant.now().plusSeconds(65)));

        jdbc.update("UPDATE doctor_invitations SET next_attempt_at = sent_at, delivery_lease_id = ?, "
                        + "delivery_lease_until = expires_at WHERE doctor_id = ?", "dead-worker", doctorId);
        doNothing().when(mailSender).send(any(SimpleMailMessage.class));
        invitationDelivery.dispatchDue();
        assertEquals(1, jdbc.queryForObject("SELECT delivery_attempts FROM doctor_invitations WHERE doctor_id = ?",
                Integer.class, doctorId));
        jdbc.update("UPDATE doctor_invitations SET delivery_lease_until = sent_at WHERE doctor_id = ?", doctorId);
        invitationDelivery.dispatchDue();
        assertEquals("SENT", jdbc.queryForObject(
                "SELECT delivery_status FROM doctor_invitations WHERE doctor_id = ?", String.class, doctorId));
        assertEquals(firstToken, invitationTokenFor("delivery-test@example.com", 2));
        assertEquals(null, jdbc.queryForObject("SELECT encrypted_token FROM doctor_invitations WHERE doctor_id = ?",
                String.class, doctorId));
        mvc.perform(get("/doctors/invitations").header("Authorization", "Bearer " + admin))
                .andExpect(status().isOk()).andExpect(jsonPath("$[?(@.doctorId == " + doctorId
                        + " && @.deliveryStatus == 'SENT')]").isNotEmpty());
    }

    @Test
    void rolledBackInvitationDoesNotQueueOrSendAnEmail() {
        Long adminId = users.findByEmail("admin@example.com").orElseThrow().getId();
        var transaction = new TransactionTemplate(transactionManager);
        assertThrows(IllegalStateException.class, () -> transaction.executeWithoutResult(status -> {
            doctorInvitations.create("delivery-rollback@example.com", "Rollback Doctor", "General", adminId);
            throw new IllegalStateException("Rollback test");
        }));
        assertFalse(users.existsByEmail("delivery-rollback@example.com"));
        verify(mailSender, org.mockito.Mockito.never()).send(org.mockito.ArgumentMatchers.argThat(
                (SimpleMailMessage message) -> message.getTo() != null
                        && List.of(message.getTo()).contains("delivery-rollback@example.com")));
    }

    @Test
    void invitationDeliveryStopsAfterFiveFailuresAndErasesThePayload() throws Exception {
        String admin = login("admin@example.com", "admin-password-123");
        doThrow(new MailSendException("SMTP unavailable")).when(mailSender).send(any(SimpleMailMessage.class));
        long doctorId = body(send(post("/doctors"), admin, Map.of(
                "email", "delivery-fail@example.com", "name", "Failure Doctor", "specialization", "General"))
                .andExpect(status().isCreated())).path("id").asLong();
        await().atMost(5, TimeUnit.SECONDS).untilAsserted(() -> assertEquals("SMTP_ERROR", jdbc.queryForObject(
                "SELECT delivery_error FROM doctor_invitations WHERE doctor_id = ?", String.class, doctorId)));
        for (int attempt = 1; attempt < 5; attempt++) {
            String list = mvc.perform(get("/doctors/invitations").header("Authorization", "Bearer " + admin))
                    .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
            Instant nextAttempt = null;
            for (JsonNode item : json.readTree(list)) {
                if (item.path("doctorId").asLong() == doctorId) {
                    nextAttempt = Instant.parse(item.path("nextAttemptAt").asText());
                }
            }
            assertNotNull(nextAttempt);
            long delaySeconds = 60L << (attempt - 1);
            assertTrue(nextAttempt.isAfter(Instant.now().plusSeconds(delaySeconds - 15)));
            assertTrue(nextAttempt.isBefore(Instant.now().plusSeconds(delaySeconds + 15)));
            jdbc.update("UPDATE doctor_invitations SET next_attempt_at = sent_at WHERE doctor_id = ?", doctorId);
            invitationDelivery.dispatchDue();
        }
        assertEquals("FAILED", jdbc.queryForObject("SELECT delivery_status FROM doctor_invitations WHERE doctor_id = ?",
                String.class, doctorId));
        assertEquals(5, jdbc.queryForObject("SELECT delivery_attempts FROM doctor_invitations WHERE doctor_id = ?",
                Integer.class, doctorId));
        assertEquals(null, jdbc.queryForObject("SELECT encrypted_token FROM doctor_invitations WHERE doctor_id = ?",
                String.class, doctorId));
    }

    @Test
    void expiredInvitationDeliveryIsDiscardedWithoutSendingAgain() throws Exception {
        String admin = login("admin@example.com", "admin-password-123");
        doThrow(new MailSendException("SMTP unavailable")).when(mailSender).send(any(SimpleMailMessage.class));
        long doctorId = body(send(post("/doctors"), admin, Map.of(
                "email", "delivery-expired@example.com", "name", "Expired Doctor", "specialization", "General"))
                .andExpect(status().isCreated())).path("id").asLong();
        await().atMost(5, TimeUnit.SECONDS).untilAsserted(() -> assertEquals("SMTP_ERROR", jdbc.queryForObject(
                "SELECT delivery_error FROM doctor_invitations WHERE doctor_id = ?", String.class, doctorId)));
        jdbc.update("UPDATE doctor_invitations SET next_attempt_at = sent_at, expires_at = sent_at WHERE doctor_id = ?",
                doctorId);
        invitationDelivery.dispatchDue();
        assertEquals("EXPIRED", jdbc.queryForObject("SELECT delivery_error FROM doctor_invitations WHERE doctor_id = ?",
                String.class, doctorId));
        assertEquals(null, jdbc.queryForObject("SELECT encrypted_token FROM doctor_invitations WHERE doctor_id = ?",
                String.class, doctorId));
        verify(mailSender, org.mockito.Mockito.times(1)).send(any(SimpleMailMessage.class));
    }

    @Test
    void revocationRemovesQueuedPayloadAndCancelsRetries() throws Exception {
        String admin = login("admin@example.com", "admin-password-123");
        doThrow(new MailSendException("SMTP unavailable")).when(mailSender).send(any(SimpleMailMessage.class));
        long doctorId = body(send(post("/doctors"), admin, Map.of(
                "email", "delivery-revoke@example.com", "name", "Revoked Doctor", "specialization", "General"))
                .andExpect(status().isCreated())).path("id").asLong();
        await().atMost(5, TimeUnit.SECONDS).untilAsserted(() -> assertEquals("SMTP_ERROR", jdbc.queryForObject(
                "SELECT delivery_error FROM doctor_invitations WHERE doctor_id = ?", String.class, doctorId)));
        mvc.perform(delete("/doctors/invitations/" + doctorId).header("Authorization", "Bearer " + admin))
                .andExpect(status().isNoContent());
        assertEquals(null, jdbc.queryForObject("SELECT encrypted_token FROM doctor_invitations WHERE doctor_id = ?",
                String.class, doctorId));
        invitationDelivery.dispatchDue();
        verify(mailSender, org.mockito.Mockito.times(1)).send(any(SimpleMailMessage.class));
    }

    @Test
    void corruptEncryptedPayloadIsReportedAndDiscarded() throws Exception {
        String admin = login("admin@example.com", "admin-password-123");
        doThrow(new MailSendException("SMTP unavailable")).when(mailSender).send(any(SimpleMailMessage.class));
        long doctorId = body(send(post("/doctors"), admin, Map.of(
                "email", "delivery-corrupt@example.com", "name", "Corrupt Doctor", "specialization", "General"))
                .andExpect(status().isCreated())).path("id").asLong();
        await().atMost(5, TimeUnit.SECONDS).untilAsserted(() -> assertEquals("SMTP_ERROR", jdbc.queryForObject(
                "SELECT delivery_error FROM doctor_invitations WHERE doctor_id = ?", String.class, doctorId)));
        jdbc.update("UPDATE doctor_invitations SET encrypted_token = ?, next_attempt_at = sent_at WHERE doctor_id = ?",
                "invalid ciphertext", doctorId);
        invitationDelivery.dispatchDue();
        assertEquals("KEY_ERROR", jdbc.queryForObject("SELECT delivery_error FROM doctor_invitations WHERE doctor_id = ?",
                String.class, doctorId));
        assertEquals(null, jdbc.queryForObject("SELECT encrypted_token FROM doctor_invitations WHERE doctor_id = ?",
                String.class, doctorId));
        verify(mailSender, org.mockito.Mockito.times(1)).send(any(SimpleMailMessage.class));
    }

    @Test
    void staleDeliveryCannotOverwriteAResentInvitation() throws Exception {
        String admin = login("admin@example.com", "admin-password-123");
        doThrow(new MailSendException("SMTP unavailable")).when(mailSender).send(any(SimpleMailMessage.class));
        long doctorId = body(send(post("/doctors"), admin, Map.of(
                "email", "delivery-race@example.com", "name", "Race Doctor", "specialization", "General"))
                .andExpect(status().isCreated())).path("id").asLong();
        await().atMost(5, TimeUnit.SECONDS).untilAsserted(() -> assertEquals("SMTP_ERROR", jdbc.queryForObject(
                "SELECT delivery_error FROM doctor_invitations WHERE doctor_id = ?", String.class, doctorId)));
        String oldToken = invitationTokenFor("delivery-race@example.com", 1);
        CountDownLatch sending = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        AtomicInteger calls = new AtomicInteger();
        doAnswer(invocation -> {
            if (calls.incrementAndGet() == 1) {
                sending.countDown();
                if (!release.await(10, TimeUnit.SECONDS)) throw new MailSendException("Test timed out");
            }
            return null;
        }).when(mailSender).send(any(SimpleMailMessage.class));
        jdbc.update("UPDATE doctor_invitations SET next_attempt_at = sent_at WHERE doctor_id = ?", doctorId);
        var executor = Executors.newSingleThreadExecutor();
        try {
            var oldAttempt = executor.submit(invitationDelivery::dispatchDue);
            try {
                assertTrue(sending.await(5, TimeUnit.SECONDS));
                invitationDelivery.dispatchDue();
                assertEquals(1, calls.get());
                send(post("/doctors/invitations/" + doctorId + "/resend"), admin, Map.of())
                        .andExpect(status().isOk());
                await().atMost(5, TimeUnit.SECONDS).untilAsserted(() -> assertEquals("SENT", jdbc.queryForObject(
                        "SELECT delivery_status FROM doctor_invitations WHERE doctor_id = ?", String.class, doctorId)));
                String newToken = invitationTokenFor("delivery-race@example.com", 3);
                assertFalse(oldToken.equals(newToken));
            } finally {
                release.countDown();
            }
            oldAttempt.get(5, TimeUnit.SECONDS);
        } finally {
            release.countDown();
            executor.shutdownNow();
        }
        assertEquals("SENT", jdbc.queryForObject("SELECT delivery_status FROM doctor_invitations WHERE doctor_id = ?",
                String.class, doctorId));
        assertEquals(1, jdbc.queryForObject("SELECT delivery_attempts FROM doctor_invitations WHERE doctor_id = ?",
                Integer.class, doctorId));
        assertEquals(null, jdbc.queryForObject("SELECT encrypted_token FROM doctor_invitations WHERE doctor_id = ?",
                String.class, doctorId));
    }

    @Test
    void finalInterruptedAttemptIsReportedAsUnknown() throws Exception {
        String admin = login("admin@example.com", "admin-password-123");
        doThrow(new MailSendException("SMTP unavailable")).when(mailSender).send(any(SimpleMailMessage.class));
        long doctorId = body(send(post("/doctors"), admin, Map.of(
                "email", "delivery-interrupted@example.com", "name", "Interrupted Doctor", "specialization", "General"))
                .andExpect(status().isCreated())).path("id").asLong();
        await().atMost(5, TimeUnit.SECONDS).untilAsserted(() -> assertEquals("SMTP_ERROR", jdbc.queryForObject(
                "SELECT delivery_error FROM doctor_invitations WHERE doctor_id = ?", String.class, doctorId)));
        jdbc.update("UPDATE doctor_invitations SET delivery_attempts = 5, next_attempt_at = sent_at, "
                        + "delivery_lease_id = ?, delivery_lease_until = sent_at WHERE doctor_id = ?",
                "dead-worker", doctorId);
        invitationDelivery.dispatchDue();
        assertEquals("UNKNOWN", jdbc.queryForObject("SELECT delivery_status FROM doctor_invitations WHERE doctor_id = ?",
                String.class, doctorId));
        assertEquals("INTERRUPTED", jdbc.queryForObject("SELECT delivery_error FROM doctor_invitations WHERE doctor_id = ?",
                String.class, doctorId));
        assertEquals(null, jdbc.queryForObject("SELECT encrypted_token FROM doctor_invitations WHERE doctor_id = ?",
                String.class, doctorId));
    }

    @Test
    void patientsCanReviewOnlyTheirCompletedAppointmentsAndDirectoryShowsRatings() throws Exception {
        String admin = login("admin@example.com", "admin-password-123");
        register("review-patient@example.com");
        register("review-other@example.com");
        String patient = login("review-patient@example.com", "patient-password-123");
        String other = login("review-other@example.com", "patient-password-123");
        long doctorId = body(send(post("/doctors"), admin, Map.of(
                "email", "review-doctor@example.com", "password", "review-doctor-password-123",
                "name", "Review Doctor", "specialization", "General")).andExpect(status().isCreated()))
                .get("id").asLong();
        String doctor = login("review-doctor@example.com", "review-doctor-password-123");
        allowAllWeek(doctor);

        Instant firstSlot = Instant.ofEpochSecond((Instant.now().getEpochSecond() / 1800 + 2) * 1800);
        long firstAppointment = body(send(post("/appointments"), patient,
                Map.of("doctorId", doctorId, "startsAt", firstSlot.toString())).andExpect(status().isCreated()))
                .get("id").asLong();
        long secondAppointment = body(send(post("/appointments"), other,
                Map.of("doctorId", doctorId, "startsAt", firstSlot.plusSeconds(1800).toString()))
                .andExpect(status().isCreated())).get("id").asLong();
        String firstReviewPath = "/appointments/" + firstAppointment + "/review";
        String secondReviewPath = "/appointments/" + secondAppointment + "/review";

        send(post(firstReviewPath), patient, Map.of("rating", 5)).andExpect(status().isConflict());
        mvc.perform(get(firstReviewPath).header("Authorization", "Bearer " + patient))
                .andExpect(status().isNoContent());
        send(post(firstReviewPath), other, Map.of("rating", 5)).andExpect(status().isNotFound());
        send(post(firstReviewPath), doctor, Map.of("rating", 5)).andExpect(status().isForbidden());
        send(patch("/appointments/" + firstAppointment + "/status"), doctor, Map.of("status", "CONFIRMED"))
                .andExpect(status().isOk());
        send(patch("/appointments/" + firstAppointment + "/status"), doctor, Map.of("status", "COMPLETED"))
                .andExpect(status().isOk());
        send(patch("/appointments/" + secondAppointment + "/status"), doctor, Map.of("status", "CONFIRMED"))
                .andExpect(status().isOk());
        send(patch("/appointments/" + secondAppointment + "/status"), doctor, Map.of("status", "COMPLETED"))
                .andExpect(status().isOk());

        send(post(firstReviewPath), patient, Map.of("rating", 0)).andExpect(status().isBadRequest());
        JsonNode firstReview = body(send(post(firstReviewPath), patient, Map.of("rating", 5, "comment", "  Helpful visit  "))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.rating").value(5))
                .andExpect(jsonPath("$.comment").value("Helpful visit")));
        long firstReviewId = firstReview.get("id").asLong();
        send(post(firstReviewPath), patient, Map.of("rating", 4)).andExpect(status().isConflict());
        send(post(secondReviewPath), other, Map.of("rating", 4, "comment", "x".repeat(1001)))
                .andExpect(status().isBadRequest());
        mvc.perform(get(firstReviewPath).header("Authorization", "Bearer " + patient))
                .andExpect(status().isOk()).andExpect(jsonPath("$.rating").value(5));
        mvc.perform(get(firstReviewPath).header("Authorization", "Bearer " + other))
                .andExpect(status().isNotFound());
        send(post(secondReviewPath), other, Map.of("rating", 3)).andExpect(status().isCreated());

        JsonNode doctorRows = body(mvc.perform(get("/doctors").header("Authorization", "Bearer " + patient))
                .andExpect(status().isOk()));
        JsonNode doctorSummary = null;
        for (JsonNode row : doctorRows) {
            if (row.get("id").asLong() == doctorId) doctorSummary = row;
        }
        assertNotNull(doctorSummary);
        assertEquals(4.0, doctorSummary.get("averageRating").asDouble());
        assertEquals(2, doctorSummary.get("reviewCount").asInt());

        mvc.perform(get("/admin/reviews").header("Authorization", "Bearer " + patient))
                .andExpect(status().isForbidden());
        mvc.perform(get("/admin/reviews").header("Authorization", "Bearer " + doctor))
                .andExpect(status().isForbidden());
        JsonNode moderationQueue = body(mvc.perform(get("/admin/reviews").header("Authorization", "Bearer " + admin))
                .andExpect(status().isOk()));
        assertEquals(2, moderationQueue.size());
        send(patch("/admin/reviews/" + firstReviewId + "/visibility"), admin, Map.of("hidden", true))
                .andExpect(status().isOk()).andExpect(jsonPath("$.hidden").value(true));
        mvc.perform(get("/admin/reviews").header("Authorization", "Bearer " + admin))
                .andExpect(status().isOk()).andExpect(jsonPath("$[?(@.id == " + firstReviewId + ")].hidden").value(true));
        mvc.perform(get("/doctors").header("Authorization", "Bearer " + patient))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.id == " + doctorId + ")].averageRating").value(3.0))
                .andExpect(jsonPath("$[?(@.id == " + doctorId + ")].reviewCount").value(1));
        send(patch("/admin/reviews/" + firstReviewId + "/visibility"), patient, Map.of("hidden", true))
                .andExpect(status().isForbidden());
        send(patch("/admin/reviews/" + firstReviewId + "/visibility"), doctor, Map.of("hidden", true))
                .andExpect(status().isForbidden());
        send(patch("/admin/reviews/" + firstReviewId + "/visibility"), admin, Map.of("hidden", false))
                .andExpect(status().isOk()).andExpect(jsonPath("$.hidden").value(false));
        mvc.perform(get("/audit-events").param("action", "DOCTOR_REVIEW_RESTORED")
                        .header("Authorization", "Bearer " + admin))
                .andExpect(status().isOk()).andExpect(jsonPath("$.content[0].action").value("DOCTOR_REVIEW_RESTORED"));
    }

    @Test
    void doctorsCanRespondOnlyToTheirVisibleReviewsAndPatientsSeePublicResponses() throws Exception {
        String admin = login("admin@example.com", "admin-password-123");
        register("response-patient@example.com");
        String patient = login("response-patient@example.com", "patient-password-123");
        long doctorId = body(send(post("/doctors"), admin, Map.of(
                "email", "response-doctor@example.com", "password", "response-doctor-password-123",
                "name", "Response Doctor", "specialization", "General")).andExpect(status().isCreated()))
                .get("id").asLong();
        long otherDoctorId = body(send(post("/doctors"), admin, Map.of(
                "email", "other-response-doctor@example.com", "password", "other-doctor-password-123",
                "name", "Other Doctor", "specialization", "General")).andExpect(status().isCreated()))
                .get("id").asLong();
        String doctor = login("response-doctor@example.com", "response-doctor-password-123");
        String otherDoctor = login("other-response-doctor@example.com", "other-doctor-password-123");
        allowAllWeek(doctor);

        Instant startsAt = Instant.ofEpochSecond((Instant.now().getEpochSecond() / 1800 + 2) * 1800);
        long appointmentId = body(send(post("/appointments"), patient,
                Map.of("doctorId", doctorId, "startsAt", startsAt.toString())).andExpect(status().isCreated()))
                .get("id").asLong();
        send(patch("/appointments/" + appointmentId + "/status"), doctor, Map.of("status", "CONFIRMED"))
                .andExpect(status().isOk());
        send(patch("/appointments/" + appointmentId + "/status"), doctor, Map.of("status", "COMPLETED"))
                .andExpect(status().isOk());
        long reviewId = body(send(post("/appointments/" + appointmentId + "/review"), patient,
                Map.of("rating", 5, "comment", "Helpful care")).andExpect(status().isCreated())).get("id").asLong();

        mvc.perform(get("/doctors/" + doctorId + "/reviews").header("Authorization", "Bearer " + patient))
                .andExpect(status().isOk()).andExpect(jsonPath("$[0].comment").value("Helpful care"))
                .andExpect(jsonPath("$[0].doctorResponse").doesNotExist())
                .andExpect(jsonPath("$[0].patientId").doesNotExist());
        mvc.perform(get("/doctor/reviews").header("Authorization", "Bearer " + patient))
                .andExpect(status().isForbidden());
        mvc.perform(get("/doctor/reviews").header("Authorization", "Bearer " + doctor))
                .andExpect(status().isOk()).andExpect(jsonPath("$[0].id").value(reviewId));
        send(put("/doctor/reviews/" + reviewId + "/response"), patient, Map.of("response", "Thank you"))
                .andExpect(status().isForbidden());
        send(put("/doctor/reviews/" + reviewId + "/response"), otherDoctor, Map.of("response", "Thank you"))
                .andExpect(status().isNotFound());
        send(put("/doctor/reviews/" + reviewId + "/response"), doctor, Map.of("response", "  "))
                .andExpect(status().isBadRequest());
        send(put("/doctor/reviews/" + reviewId + "/response"), doctor, Map.of("response", "x".repeat(1001)))
                .andExpect(status().isBadRequest());
        send(put("/doctor/reviews/" + reviewId + "/response"), doctor, Map.of("response", "  Thank you for sharing.  "))
                .andExpect(status().isOk()).andExpect(jsonPath("$.doctorResponse").value("Thank you for sharing."));
        send(put("/doctor/reviews/" + reviewId + "/response"), doctor, Map.of("response", "We appreciate your feedback."))
                .andExpect(status().isOk()).andExpect(jsonPath("$.doctorResponse").value("We appreciate your feedback."));
        mvc.perform(get("/doctors/" + otherDoctorId + "/reviews").header("Authorization", "Bearer " + patient))
                .andExpect(status().isOk()).andExpect(jsonPath("$").isEmpty());
        mvc.perform(get("/doctors/" + doctorId + "/reviews").header("Authorization", "Bearer " + patient))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].doctorResponse").value("We appreciate your feedback."))
                .andExpect(jsonPath("$[0].doctorResponseAt").isNotEmpty());

        send(delete("/doctor/reviews/" + reviewId + "/response"), otherDoctor, Map.of())
                .andExpect(status().isNotFound());
        send(delete("/doctor/reviews/" + reviewId + "/response"), patient, Map.of()).andExpect(status().isForbidden());
        send(delete("/doctor/reviews/" + reviewId + "/response"), doctor, Map.of()).andExpect(status().isNoContent());
        send(put("/doctor/reviews/" + reviewId + "/response"), doctor, Map.of("response", "Thank you again."))
                .andExpect(status().isOk());
        send(patch("/admin/reviews/" + reviewId + "/visibility"), admin, Map.of("hidden", true))
                .andExpect(status().isOk());
        send(put("/doctor/reviews/" + reviewId + "/response"), doctor, Map.of("response", "Hidden response"))
                .andExpect(status().isConflict());
        mvc.perform(get("/doctors/" + doctorId + "/reviews").header("Authorization", "Bearer " + patient))
                .andExpect(status().isOk()).andExpect(jsonPath("$").isEmpty());
        mvc.perform(get("/doctor/reviews").header("Authorization", "Bearer " + doctor))
                .andExpect(status().isOk()).andExpect(jsonPath("$[0].hidden").value(true));
        send(patch("/admin/reviews/" + reviewId + "/visibility"), admin, Map.of("hidden", false))
                .andExpect(status().isOk());
        mvc.perform(get("/doctors/" + doctorId + "/reviews").header("Authorization", "Bearer " + patient))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].doctorResponse").value("Thank you again."));
        send(delete("/doctor/reviews/" + reviewId + "/response"), doctor, Map.of()).andExpect(status().isNoContent());

        List<String> responseActions = auditEvents.findByResourceTypeAndResourceIdOrderByIdAsc(
                        "DOCTOR_REVIEW", reviewId).stream().map(event -> event.getAction())
                .filter(action -> action.startsWith("DOCTOR_REVIEW_RESPONSE_")).toList();
        assertEquals(List.of("DOCTOR_REVIEW_RESPONSE_ADDED", "DOCTOR_REVIEW_RESPONSE_UPDATED",
                "DOCTOR_REVIEW_RESPONSE_REMOVED", "DOCTOR_REVIEW_RESPONSE_ADDED",
                "DOCTOR_REVIEW_RESPONSE_REMOVED"), responseActions);
    }

    @Test
    void patientControlsDoctorMedicalHistoryAccessWithExpiringRevocableGrants() throws Exception {
        String admin = login("admin@example.com", "admin-password-123");
        register("medical-history-patient@example.com");
        register("medical-history-other-patient@example.com");
        String patient = login("medical-history-patient@example.com", "patient-password-123");
        String otherPatient = login("medical-history-other-patient@example.com", "patient-password-123");
        long patientId = users.findByEmail("medical-history-patient@example.com").orElseThrow().getId();
        long doctorId = body(send(post("/doctors"), admin, Map.of(
                "email", "medical-history-doctor@example.com", "password", "medical-history-doctor-password-123",
                "name", "History Doctor", "specialization", "General")).andExpect(status().isCreated()))
                .get("id").asLong();
        body(send(post("/doctors"), admin, Map.of(
                "email", "medical-history-other-doctor@example.com", "password", "medical-history-other-doctor-password-123",
                "name", "Other History Doctor", "specialization", "General")).andExpect(status().isCreated()));
        String doctor = login("medical-history-doctor@example.com", "medical-history-doctor-password-123");
        String otherDoctor = login("medical-history-other-doctor@example.com", "medical-history-other-doctor-password-123");
        allowAllWeek(doctor);

        mvc.perform(get("/patients/me/medical-history").header("Authorization", "Bearer " + patient))
                .andExpect(status().isOk()).andExpect(jsonPath("$.allergies").doesNotExist());
        send(put("/patients/me/medical-history"), doctor,
                Map.of("allergies", "Latex", "conditions", "Asthma")).andExpect(status().isForbidden());
        send(put("/patients/me/medical-history"), patient,
                Map.of("allergies", "  Penicillin  ", "conditions", "  Asthma  "))
                .andExpect(status().isOk()).andExpect(jsonPath("$.allergies").value("Penicillin"))
                .andExpect(jsonPath("$.conditions").value("Asthma"));
        send(put("/patients/me/medical-history"), patient,
                Map.of("allergies", "x".repeat(2001), "conditions", "Asthma"))
                .andExpect(status().isBadRequest());
        mvc.perform(get("/patients/me/medical-history").header("Authorization", "Bearer " + otherPatient))
                .andExpect(status().isOk()).andExpect(jsonPath("$.conditions").doesNotExist());

        Instant startsAt = Instant.ofEpochSecond((Instant.now().getEpochSecond() / 1800 + 2) * 1800);
        long appointmentId = body(send(post("/appointments"), patient,
                Map.of("doctorId", doctorId, "startsAt", startsAt.toString())).andExpect(status().isCreated()))
                .get("id").asLong();
        String historyPath = "/appointments/" + appointmentId + "/medical-history";
        mvc.perform(get(historyPath).header("Authorization", "Bearer " + patient))
                .andExpect(status().isForbidden());
        mvc.perform(get(historyPath).header("Authorization", "Bearer " + otherDoctor))
                .andExpect(status().isNotFound());
        String sharedHistoryPath = "/doctors/me/patients/" + patientId + "/medical-history";
        mvc.perform(get(sharedHistoryPath).header("Authorization", "Bearer " + doctor))
                .andExpect(status().isNotFound());
        mvc.perform(get(historyPath).header("Authorization", "Bearer " + doctor))
                .andExpect(status().isNotFound());

        send(post("/patients/me/medical-history/access-grants"), patient,
                Map.of("doctorId", doctorId, "durationDays", 91))
                .andExpect(status().isBadRequest());
        JsonNode grant = body(send(post("/patients/me/medical-history/access-grants"), patient,
                Map.of("doctorId", doctorId, "durationDays", 30)).andExpect(status().isCreated()));
        long grantId = grant.get("id").asLong();
        Instant expiresAt = Instant.parse(grant.get("expiresAt").asText());
        assertTrue(expiresAt.isAfter(Instant.now().plusSeconds(29L * 24 * 60 * 60)));
        assertTrue(expiresAt.isBefore(Instant.now().plusSeconds(31L * 24 * 60 * 60)));
        assertEquals("ACTIVE", grant.get("status").asText());
        mvc.perform(get("/patients/me/medical-history/access-grants")
                        .header("Authorization", "Bearer " + otherPatient))
                .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(0));
        mvc.perform(delete("/patients/me/medical-history/access-grants/" + grantId)
                        .header("Authorization", "Bearer " + otherPatient))
                .andExpect(status().isNotFound());
        send(post("/patients/me/medical-history/access-grants"), patient,
                Map.of("doctorId", doctorId, "durationDays", 7))
                .andExpect(status().isConflict());
        mvc.perform(get("/doctors/me/patient-history-grants").header("Authorization", "Bearer " + doctor))
                .andExpect(status().isOk()).andExpect(jsonPath("$[0].patientId").value(patientId));
        mvc.perform(get(sharedHistoryPath).header("Authorization", "Bearer " + otherDoctor))
                .andExpect(status().isNotFound());
        mvc.perform(get(sharedHistoryPath).header("Authorization", "Bearer " + doctor))
                .andExpect(status().isOk()).andExpect(jsonPath("$.allergies").value("Penicillin"))
                .andExpect(jsonPath("$.conditions").value("Asthma"))
                .andExpect(jsonPath("$.patientId").doesNotExist());
        mvc.perform(get(historyPath).header("Authorization", "Bearer " + doctor))
                .andExpect(status().isOk()).andExpect(jsonPath("$.allergies").value("Penicillin"));

        jdbc.update("UPDATE patient_medical_history_access_grants SET expires_at=? WHERE id=?",
                Timestamp.from(Instant.now().minusSeconds(1)), grantId);
        mvc.perform(get("/doctors/me/patient-history-grants").header("Authorization", "Bearer " + doctor))
                .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(0));
        mvc.perform(get(sharedHistoryPath).header("Authorization", "Bearer " + doctor))
                .andExpect(status().isNotFound());
        mvc.perform(get(historyPath).header("Authorization", "Bearer " + doctor))
                .andExpect(status().isNotFound());
        mvc.perform(get("/patients/me/medical-history/access-grants").header("Authorization", "Bearer " + patient))
                .andExpect(status().isOk()).andExpect(jsonPath("$[0].status").value("EXPIRED"));

        JsonNode renewedGrant = body(send(post("/patients/me/medical-history/access-grants"), patient,
                Map.of("doctorId", doctorId, "durationDays", 7)).andExpect(status().isCreated()));
        long renewedGrantId = renewedGrant.get("id").asLong();
        mvc.perform(delete("/patients/me/medical-history/access-grants/" + renewedGrantId)
                        .header("Authorization", "Bearer " + patient))
                .andExpect(status().isNoContent());
        mvc.perform(delete("/patients/me/medical-history/access-grants/" + renewedGrantId)
                        .header("Authorization", "Bearer " + patient))
                .andExpect(status().isNoContent());
        mvc.perform(get(sharedHistoryPath).header("Authorization", "Bearer " + doctor))
                .andExpect(status().isNotFound());
        mvc.perform(get("/patients/me/medical-history/access-grants").header("Authorization", "Bearer " + patient))
                .andExpect(status().isOk()).andExpect(jsonPath("$[0].status").value("REVOKED"));

        send(put("/patients/me/medical-history"), patient,
                Map.of("allergies", "Penicillin", "conditions", "Asthma")).andExpect(status().isOk());
        send(put("/patients/me/medical-history"), patient,
                Map.of("allergies", "Penicillin", "conditions", "Asthma, hypertension")).andExpect(status().isOk());

        send(patch("/appointments/" + appointmentId + "/status"), doctor, Map.of("status", "CONFIRMED"))
                .andExpect(status().isOk());
        send(patch("/appointments/" + appointmentId + "/status"), doctor, Map.of("status", "COMPLETED"))
                .andExpect(status().isOk());
        mvc.perform(get(historyPath).header("Authorization", "Bearer " + doctor))
                .andExpect(status().isConflict());

        List<AuditEvent> historyEvents =
                auditEvents.findByResourceTypeAndResourceIdOrderByIdAsc("PATIENT_MEDICAL_HISTORY", patientId);
        assertEquals(List.of("MEDICAL_HISTORY_READ", "MEDICAL_HISTORY_UPDATED", "MEDICAL_HISTORY_READ",
                        "MEDICAL_HISTORY_READ", "MEDICAL_HISTORY_UPDATED"),
                historyEvents.stream().map(event -> event.getAction()).toList());
        assertEquals(patientId, historyEvents.get(0).getActorId());
        assertEquals(users.findByEmail("medical-history-doctor@example.com").orElseThrow().getId(),
                historyEvents.get(2).getActorId());
        assertEquals(users.findByEmail("medical-history-doctor@example.com").orElseThrow().getId(),
                historyEvents.get(3).getActorId());
        assertEquals(List.of("MEDICAL_HISTORY_ACCESS_GRANTED", "MEDICAL_HISTORY_ACCESS_REVOKED"),
                auditEvents.findByResourceTypeAndResourceIdOrderByIdAsc("MEDICAL_HISTORY_ACCESS_GRANT", renewedGrantId)
                        .stream().map(AuditEvent::getAction).toList());
    }

    @Test
    void patientsSeeOnlyTheirCliniciansSuccessfulHistoryAndTimelineReads() throws Exception {
        String admin = login("admin@example.com", "admin-password-123");
        register("record-access-patient@example.com");
        register("record-access-other@example.com");
        String patient = login("record-access-patient@example.com", "patient-password-123");
        String other = login("record-access-other@example.com", "patient-password-123");
        long patientId = users.findByEmail("record-access-patient@example.com").orElseThrow().getId();
        long doctorId = body(send(post("/doctors"), admin, Map.of(
                "email", "record-access-doctor@example.com", "password", "activity-doctor-password-123",
                "name", "Activity Doctor", "specialization", "General")).andExpect(status().isCreated()))
                .get("id").asLong();
        String doctor = login("record-access-doctor@example.com", "activity-doctor-password-123");
        long doctorUserId = users.findByEmail("record-access-doctor@example.com").orElseThrow().getId();
        String path = "/patients/me/medical-history/access-activity";
        String history = "/doctors/me/patients/" + patientId + "/medical-history";
        String timeline = "/patient/timeline/shared/" + patientId;

        mvc.perform(get(path)).andExpect(status().isUnauthorized());
        mvc.perform(get(path).header("Authorization", "Bearer " + doctor)).andExpect(status().isForbidden());
        mvc.perform(get(path).header("Authorization", "Bearer " + admin)).andExpect(status().isForbidden());
        mvc.perform(get(history).header("Authorization", "Bearer " + doctor)).andExpect(status().isNotFound());
        mvc.perform(get("/patients/me/medical-history").header("Authorization", "Bearer " + patient))
                .andExpect(status().isOk());
        mvc.perform(get(path).header("Authorization", "Bearer " + patient))
                .andExpect(status().isOk()).andExpect(jsonPath("$.totalElements").value(0));

        long grantId = body(send(post("/patients/me/medical-history/access-grants"), patient,
                Map.of("doctorId", doctorId, "durationDays", 30)).andExpect(status().isCreated())).get("id").asLong();
        mvc.perform(get(history).header("Authorization", "Bearer " + doctor)).andExpect(status().isOk());
        mvc.perform(get(timeline).header("Authorization", "Bearer " + doctor)).andExpect(status().isOk());
        auditEvents.saveAndFlush(new AuditEvent(doctorUserId, "MEDICAL_HISTORY_READ", "OTHER_RESOURCE", patientId));
        mvc.perform(get(path).header("Authorization", "Bearer " + patient))
                .andExpect(status().isOk())
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.header().string(
                        "Cache-Control", "no-store"))
                .andExpect(jsonPath("$.totalElements").value(2))
                .andExpect(jsonPath("$.content[0].doctorName").value("Activity Doctor"))
                .andExpect(jsonPath("$.content[0].type").value("TIMELINE"))
                .andExpect(jsonPath("$.content[1].type").value("MEDICAL_HISTORY"))
                .andExpect(jsonPath("$.content[0].accessedAt").exists());
        mvc.perform(get(path).param("type", "MEDICAL_HISTORY").param("doctorId", Long.toString(doctorId))
                        .header("Authorization", "Bearer " + patient))
                .andExpect(status().isOk()).andExpect(jsonPath("$.totalElements").value(1));
        mvc.perform(get(path).param("type", "TIMELINE").param("doctorId", Long.toString(doctorId + 100000))
                        .header("Authorization", "Bearer " + patient))
                .andExpect(status().isOk()).andExpect(jsonPath("$.totalElements").value(0));
        mvc.perform(get(path).header("Authorization", "Bearer " + other))
                .andExpect(status().isOk()).andExpect(jsonPath("$.totalElements").value(0));
        long otherId = users.findByEmail("record-access-other@example.com").orElseThrow().getId();
        send(post("/patients/me/medical-history/access-grants"), other,
                Map.of("doctorId", doctorId, "durationDays", 30)).andExpect(status().isCreated());
        mvc.perform(get("/doctors/me/patients/" + otherId + "/medical-history")
                .header("Authorization", "Bearer " + doctor)).andExpect(status().isOk());
        mvc.perform(get(path).header("Authorization", "Bearer " + other))
                .andExpect(status().isOk()).andExpect(jsonPath("$.totalElements").value(1));
        mvc.perform(get(path).header("Authorization", "Bearer " + patient))
                .andExpect(status().isOk()).andExpect(jsonPath("$.totalElements").value(2));
        mvc.perform(get(path).param("type", "INVALID").header("Authorization", "Bearer " + patient))
                .andExpect(status().isBadRequest());
        mvc.perform(get(path).param("page", "-1").header("Authorization", "Bearer " + patient))
                .andExpect(status().isBadRequest());
        mvc.perform(get(path).param("doctorId", "0").header("Authorization", "Bearer " + patient))
                .andExpect(status().isBadRequest());

        mvc.perform(delete("/patients/me/medical-history/access-grants/" + grantId)
                .header("Authorization", "Bearer " + patient)).andExpect(status().isNoContent());
        mvc.perform(get(history).header("Authorization", "Bearer " + doctor)).andExpect(status().isNotFound());
        mvc.perform(get(path).header("Authorization", "Bearer " + patient))
                .andExpect(status().isOk()).andExpect(jsonPath("$.totalElements").value(2));
        for (int i = 0; i < 20; i++) {
            auditEvents.save(new AuditEvent(doctorUserId, "MEDICAL_HISTORY_READ", "PATIENT_MEDICAL_HISTORY", patientId));
        }
        auditEvents.flush();
        mvc.perform(get(path).param("page", "1").header("Authorization", "Bearer " + patient))
                .andExpect(status().isOk()).andExpect(jsonPath("$.totalElements").value(22))
                .andExpect(jsonPath("$.totalPages").value(2))
                .andExpect(jsonPath("$.content.length()").value(2));
    }

    @Test
    void allergyReportsRequirePatientGrantAndExplicitClinicianConfirmation() throws Exception {
        String admin = login("admin@example.com", "admin-password-123");
        register("allergy-report-patient@example.com");
        register("allergy-report-other-patient@example.com");
        String patient = login("allergy-report-patient@example.com", "patient-password-123");
        String otherPatient = login("allergy-report-other-patient@example.com", "patient-password-123");
        long patientId = users.findByEmail("allergy-report-patient@example.com").orElseThrow().getId();
        long doctorId = body(send(post("/doctors"), admin, Map.of(
                        "email", "allergy-report-doctor@example.com", "password", "allergy-report-doctor-password-123",
                        "name", "Allergy Review Doctor", "specialization", "General")).andExpect(status().isCreated()))
                        .get("id").asLong();
        body(send(post("/doctors"), admin, Map.of(
                        "email", "allergy-report-other-doctor@example.com", "password", "allergy-report-other-doctor-password-123",
                        "name", "Other Allergy Doctor", "specialization", "General")).andExpect(status().isCreated()));
        String doctor = login("allergy-report-doctor@example.com", "allergy-report-doctor-password-123");
        String otherDoctor = login("allergy-report-other-doctor@example.com", "allergy-report-other-doctor-password-123");
        send(put("/patients/me/medical-history"), patient,
                        Map.of("allergies", "Penicillin", "conditions", "Asthma")).andExpect(status().isOk());
        send(post("/patients/me/medical-history/access-grants"), patient,
                        Map.of("doctorId", doctorId, "durationDays", 30)).andExpect(status().isCreated());

        String patientReportsPath = "/patients/me/medical-history/allergy-reconciliation";
        String doctorReportsPath = "/doctors/me/patients/" + patientId + "/allergy-reconciliation";
        Map<String, Object> reportRequest = Map.of(
                        "doctorId", doctorId, "reportType", "CORRECTION",
                        "allergen", "Penicillin", "details", "Please verify this entry.");
        send(post(patientReportsPath), otherPatient, reportRequest).andExpect(status().isNotFound());
        send(post(patientReportsPath), patient,
                        Map.of("doctorId", doctorId, "reportType", "INVALID", "allergen", "Penicillin"))
                        .andExpect(status().isBadRequest());
        send(post(patientReportsPath), patient,
                        Map.of("doctorId", doctorId, "reportType", "MISSING", "allergen", "x".repeat(201)))
                        .andExpect(status().isBadRequest());

        JsonNode report = body(send(post(patientReportsPath), patient, reportRequest)
                        .andExpect(status().isCreated())
                        .andExpect(jsonPath("$.allergiesAtReport").value("Penicillin"))
                        .andExpect(jsonPath("$.clinicianDecision").doesNotExist()));
        long reportId = report.get("id").asLong();
        mvc.perform(get("/patients/me/medical-history").header("Authorization", "Bearer " + patient))
                        .andExpect(status().isOk()).andExpect(jsonPath("$.allergies").value("Penicillin"));
        mvc.perform(get(patientReportsPath).header("Authorization", "Bearer " + patient))
                        .andExpect(status().isOk()).andExpect(jsonPath("$[0].allergen").value("Penicillin"));
        mvc.perform(get(doctorReportsPath).header("Authorization", "Bearer " + otherDoctor))
                        .andExpect(status().isNotFound());
        mvc.perform(get(doctorReportsPath).header("Authorization", "Bearer " + doctor))
                        .andExpect(status().isOk()).andExpect(jsonPath("$[0].patientDetails").value("Please verify this entry."));
        send(patch("/doctors/me/allergy-reconciliation/" + reportId), otherDoctor,
                        Map.of("decision", "CONFIRMED", "expectedAllergies", "Penicillin",
                                "updatedAllergies", "Penicillin, Latex"))
                        .andExpect(status().isNotFound());
        send(patch("/doctors/me/allergy-reconciliation/" + reportId), doctor,
                        Map.of("decision", "FOLLOW_UP_REQUIRED", "note", " "))
                        .andExpect(status().isBadRequest());
        send(patch("/doctors/me/allergy-reconciliation/" + reportId), doctor,
                        Map.of("decision", "CONFIRMED", "expectedAllergies", "Penicillin"))
                        .andExpect(status().isBadRequest());
        send(put("/patients/me/medical-history"), patient,
                        Map.of("allergies", "Penicillin, Acetaminophen", "conditions", "Asthma"))
                        .andExpect(status().isOk());
        send(patch("/doctors/me/allergy-reconciliation/" + reportId), doctor,
                        Map.of("decision", "CONFIRMED", "expectedAllergies", "Penicillin",
                                "updatedAllergies", "Penicillin, Latex"))
                        .andExpect(status().isConflict());

        send(patch("/doctors/me/allergy-reconciliation/" + reportId), doctor,
                        Map.of("decision", "CONFIRMED", "note", "Reviewed with the patient.",
                                "expectedAllergies", "Penicillin, Acetaminophen",
                                "updatedAllergies", " Penicillin, Latex "))
                        .andExpect(status().isOk())
                        .andExpect(jsonPath("$.clinicianDecision").value("CONFIRMED"))
                        .andExpect(jsonPath("$.clinicianConfirmedAllergies").value("Penicillin, Latex"))
                        .andExpect(jsonPath("$.reviewedAt").isNotEmpty());
        send(patch("/doctors/me/allergy-reconciliation/" + reportId), doctor,
                        Map.of("decision", "NOT_CONFIRMED")).andExpect(status().isConflict());
        mvc.perform(get("/patients/me/medical-history").header("Authorization", "Bearer " + patient))
                        .andExpect(status().isOk()).andExpect(jsonPath("$.allergies").value("Penicillin, Latex"));

        JsonNode unconfirmedReport = body(send(post(patientReportsPath), patient,
                        Map.of("doctorId", doctorId, "reportType", "UNSURE", "allergen", "Acetaminophen"))
                        .andExpect(status().isCreated()));
        send(patch("/doctors/me/allergy-reconciliation/" + unconfirmedReport.get("id").asLong()), doctor,
                        Map.of("decision", "NOT_CONFIRMED", "note", "Not verified at this visit."))
                        .andExpect(status().isOk()).andExpect(jsonPath("$.clinicianDecision").value("NOT_CONFIRMED"));
        mvc.perform(get("/patients/me/medical-history").header("Authorization", "Bearer " + patient))
                        .andExpect(status().isOk()).andExpect(jsonPath("$.allergies").value("Penicillin, Latex"));

        JsonNode followUpReport = body(send(post(patientReportsPath), patient,
                        Map.of("doctorId", doctorId, "reportType", "MISSING", "allergen", "Sulfa"))
                        .andExpect(status().isCreated()));
        send(patch("/doctors/me/allergy-reconciliation/" + followUpReport.get("id").asLong()), doctor,
                        Map.of("decision", "FOLLOW_UP_REQUIRED", "note", " "))
                        .andExpect(status().isBadRequest());
        send(patch("/doctors/me/allergy-reconciliation/" + followUpReport.get("id").asLong()), doctor,
                        Map.of("decision", "FOLLOW_UP_REQUIRED", "note", "Please discuss this at your next visit."))
                        .andExpect(status().isOk())
                        .andExpect(jsonPath("$.clinicianDecision").value("FOLLOW_UP_REQUIRED"))
                        .andExpect(jsonPath("$.clinicianNote").value("Please discuss this at your next visit."));
        mvc.perform(get(patientReportsPath).header("Authorization", "Bearer " + patient))
                        .andExpect(status().isOk())
                        .andExpect(jsonPath("$[2].allergiesAtReport").value("Penicillin"))
                        .andExpect(jsonPath("$[2].clinicianConfirmedAllergies").value("Penicillin, Latex"));
        mvc.perform(get("/notifications").header("Authorization", "Bearer " + doctor))
                        .andExpect(status().isOk())
                        .andExpect(jsonPath("$[?(@.type == 'ALLERGY_REPORT_SUBMITTED')]").isNotEmpty());
        mvc.perform(get("/notifications").header("Authorization", "Bearer " + patient))
                        .andExpect(status().isOk())
                        .andExpect(jsonPath("$[?(@.type == 'ALLERGY_REPORT_REVIEWED')]").isNotEmpty());
        assertEquals(List.of("ALLERGY_RECONCILIATION_REPORTED", "ALLERGY_RECONCILIATION_REVIEWED"),
                        auditEvents.findByResourceTypeAndResourceIdOrderByIdAsc(
                                        "ALLERGY_RECONCILIATION_EVENT", reportId).stream()
                                .map(AuditEvent::getAction).toList());
    }

    @Test
    void successfulPatientProfileReadsAreAudited() throws Exception {
        String admin = login("admin@example.com", "admin-password-123");
        register("profile-audit@example.com");
        String patient = login("profile-audit@example.com", "patient-password-123");
        long patientId = users.findByEmail("profile-audit@example.com").orElseThrow().getId();

        mvc.perform(get("/patients/me").header("Authorization", "Bearer " + patient))
                .andExpect(status().isNotFound());
        send(put("/patients/me"), patient, Map.of("name", "Audit Test Patient", "phone", "555-0101"))
                .andExpect(status().isOk());
        mvc.perform(get("/patients/me").header("Authorization", "Bearer " + patient))
                .andExpect(status().isOk()).andExpect(jsonPath("$.name").value("Audit Test Patient"));

        List<AuditEvent> profileEvents =
                auditEvents.findByResourceTypeAndResourceIdOrderByIdAsc("PATIENT", patientId);
        assertEquals(List.of("PROFILE_UPDATED", "PROFILE_READ"),
                profileEvents.stream().map(event -> event.getAction()).toList());
        assertEquals(patientId, profileEvents.get(1).getActorId());
        mvc.perform(get("/audit-events").param("action", "PROFILE_READ")
                        .param("resourceId", String.valueOf(patientId))
                        .header("Authorization", "Bearer " + admin))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].action").value("PROFILE_READ"));
    }

    @Test
    void doctorBookingAndStatusWorkflowEnforcesOwnership() throws Exception {
        String admin = login("admin@example.com", "admin-password-123");
        register("patient@example.com");
        register("other@example.com");
        String patient = login("patient@example.com", "patient-password-123");
        String other = login("other@example.com", "patient-password-123");
        mvc.perform(get("/patients/me").header("Authorization", "Bearer " + patient))
                .andExpect(status().isNotFound());
        send(put("/patients/me"), patient, Map.of("name", "Demo Patient", "phone", "555-0101"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.name").value("Demo Patient"));
        mvc.perform(get("/patients/me").header("Authorization", "Bearer " + other))
                .andExpect(status().isNotFound());
        Map<String, String> doctor = Map.of("email", "doctor@example.com", "password", "doctor-password-123",
                "name", "Demo Doctor", "specialization", "General");
        send(post("/doctors"), patient, doctor).andExpect(status().isForbidden());
        long doctorId = body(send(post("/doctors"), admin, doctor).andExpect(status().isCreated())).get("id").asLong();
        String doctorToken = login("doctor@example.com", "doctor-password-123");
        allowAllWeek(doctorToken);
        mvc.perform(get("/doctors").header("Authorization", "Bearer " + patient))
                .andExpect(status().isOk()).andExpect(jsonPath("$[?(@.name == 'Demo Doctor')]").isNotEmpty());
        long nextSlot = (Instant.now().getEpochSecond() / 1800 + 2) * 1800;
        Map<String, Object> booking = Map.of("doctorId", doctorId, "startsAt", Instant.ofEpochSecond(nextSlot).toString());
        long appointmentId = body(send(post("/appointments"), patient, booking).andExpect(status().isCreated()))
                .get("id").asLong();
        mvc.perform(get("/notifications").header("Authorization", "Bearer " + patient))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.type == 'APPOINTMENT_BOOKED' && @.resourceId == " + appointmentId + ")]").isNotEmpty());
        JsonNode doctorNotifications = body(mvc.perform(get("/notifications").header("Authorization", "Bearer " + doctorToken))
                .andExpect(status().isOk()));
        assertEquals("APPOINTMENT_BOOKED", doctorNotifications.get(0).get("type").asText());
        long notificationId = doctorNotifications.get(0).get("id").asLong();
        send(patch("/notifications/" + notificationId + "/read"), other, Map.of()).andExpect(status().isNotFound());
        send(patch("/notifications/" + notificationId + "/read"), doctorToken, Map.of())
                .andExpect(status().isOk()).andExpect(jsonPath("$.readAt").isNotEmpty());
        send(patch("/notifications/" + notificationId + "/read"), doctorToken, Map.of())
                .andExpect(status().isOk()).andExpect(jsonPath("$.readAt").isNotEmpty());
        send(post("/appointments"), other, booking).andExpect(status().isConflict());
        Map<String, Object> invoice = Map.of("appointmentId", appointmentId, "amount", 125.50, "currency", "USD");
        send(post("/invoices"), patient, invoice).andExpect(status().isForbidden());
        send(post("/invoices"), admin, invoice).andExpect(status().isConflict());
        mvc.perform(get("/appointments").header("Authorization", "Bearer " + other))
                .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(0));
        String statusPath = "/appointments/" + appointmentId + "/status";
        send(patch(statusPath), other, Map.of("status", "CANCELLED")).andExpect(status().isNotFound());
        send(patch(statusPath), patient, Map.of("status", "COMPLETED")).andExpect(status().isConflict());
        String prescriptionPath = "/appointments/" + appointmentId + "/prescriptions";
        Map<String, String> prescription = Map.of("medication", "Demo medication", "dosage", "Demo dosage",
                "instructions", "Synthetic example only");
        send(post(prescriptionPath), doctorToken, prescription).andExpect(status().isConflict());
        send(post(prescriptionPath), patient, prescription).andExpect(status().isForbidden());
        send(patch(statusPath), doctorToken, Map.of("status", "CONFIRMED")).andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CONFIRMED"));
        String notesPath = "/appointments/" + appointmentId + "/notes";
        send(post(notesPath), patient, Map.of("content", "Synthetic note")).andExpect(status().isForbidden());
        send(post(notesPath), doctorToken, Map.of("content", "Synthetic note")).andExpect(status().isCreated());
        mvc.perform(get(notesPath).header("Authorization", "Bearer " + patient))
                .andExpect(status().isOk()).andExpect(jsonPath("$[0].content").value("Synthetic note"));
        mvc.perform(get(notesPath).header("Authorization", "Bearer " + other))
                .andExpect(status().isNotFound());
        send(post(prescriptionPath), doctorToken, prescription).andExpect(status().isCreated());
        mvc.perform(get(prescriptionPath).header("Authorization", "Bearer " + patient))
                .andExpect(status().isOk()).andExpect(jsonPath("$[0].medication").value("Demo medication"));
        mvc.perform(get(prescriptionPath).header("Authorization", "Bearer " + other))
                .andExpect(status().isNotFound());
        send(patch(statusPath), doctorToken, Map.of("status", "COMPLETED")).andExpect(status().isOk());
        send(patch(statusPath), patient, Map.of("status", "CANCELLED")).andExpect(status().isConflict());
        send(post("/invoices"), admin, Map.of("appointmentId", appointmentId, "amount", -1, "currency", "USD"))
                .andExpect(status().isBadRequest());
        send(post("/invoices"), admin, Map.of("appointmentId", appointmentId, "amount", 1, "currency", "usd"))
                .andExpect(status().isBadRequest());
        long invoiceId = body(send(post("/invoices"), admin, invoice).andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("OPEN"))).get("id").asLong();
        send(post("/invoices"), admin, invoice).andExpect(status().isConflict());
        mvc.perform(get("/invoices").header("Authorization", "Bearer " + patient))
                .andExpect(status().isOk()).andExpect(jsonPath("$[0].id").value(invoiceId));
        mvc.perform(get("/invoices").header("Authorization", "Bearer " + other))
                .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(0));
        send(patch("/invoices/" + invoiceId + "/mark-paid"), patient, Map.of()).andExpect(status().isForbidden());
        send(patch("/invoices/" + invoiceId + "/mark-paid"), admin, Map.of())
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("PAID"))
                .andExpect(jsonPath("$.paidAt").isNotEmpty());
        send(patch("/invoices/" + invoiceId + "/mark-paid"), admin, Map.of()).andExpect(status().isConflict());
        mvc.perform(get("/notifications").header("Authorization", "Bearer " + patient))
                .andExpect(status().isOk()).andExpect(jsonPath("$[0].type").value("INVOICE_MARKED_PAID"))
                .andExpect(jsonPath("$[0].resourceId").value(invoiceId));
        mvc.perform(get("/audit-events").header("Authorization", "Bearer " + patient))
                .andExpect(status().isForbidden());
        mvc.perform(get("/audit-events").param("action", "INVOICE_MARKED_PAID")
                        .header("Authorization", "Bearer " + admin))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].action").value("INVOICE_MARKED_PAID"))
                .andExpect(jsonPath("$.content[0].content").doesNotExist());
        mvc.perform(get("/audit-events").param("action", "NOTE_CREATED")
                        .header("Authorization", "Bearer " + admin))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].action").value("NOTE_CREATED"));
        mvc.perform(get("/audit-events").param("action", "PRESCRIPTIONS_READ")
                        .header("Authorization", "Bearer " + admin))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].action").value("PRESCRIPTIONS_READ"));
        Map<String, Object> otherSlot = Map.of("doctorId", doctorId,
                "startsAt", Instant.ofEpochSecond(nextSlot + 1800).toString());
        long cancelledId = body(send(post("/appointments"), patient, otherSlot).andExpect(status().isCreated()))
                .get("id").asLong();
        send(patch("/appointments/" + cancelledId + "/status"), patient, Map.of("status", "CANCELLED"))
                .andExpect(status().isOk());
        send(post("/appointments"), other, otherSlot).andExpect(status().isCreated());
    }

    @Test
    void patientsCanCheckInAndDoctorsManageTheArrivalOrderedWaitingRoom() throws Exception {
        String admin = login("admin@example.com", "admin-password-123");
        register("checkin-patient@example.com");
        register("checkin-other@example.com");
        String patient = login("checkin-patient@example.com", "patient-password-123");
        String other = login("checkin-other@example.com", "patient-password-123");
        long doctorId = body(send(post("/doctors"), admin, Map.of(
                "email", "checkin-doctor@example.com", "password", "checkin-doctor-password-123",
                "name", "Check-in Doctor", "specialization", "General")).andExpect(status().isCreated()))
                .get("id").asLong();
        String doctor = login("checkin-doctor@example.com", "checkin-doctor-password-123");
        send(post("/doctors"), admin, Map.of(
                "email", "checkin-other-doctor@example.com", "password", "checkin-other-doctor-password-123",
                "name", "Other Check-in Doctor", "specialization", "General")).andExpect(status().isCreated());
        String otherDoctor = login("checkin-other-doctor@example.com", "checkin-other-doctor-password-123");
        allowAllWeek(doctor);

        long startsAt = (Instant.now().getEpochSecond() / 1800 + 1) * 1800;
        long appointmentId = body(send(post("/appointments"), patient,
                Map.of("doctorId", doctorId, "startsAt", Instant.ofEpochSecond(startsAt).toString()))
                .andExpect(status().isCreated())).get("id").asLong();
        long earlyAppointmentId = body(send(post("/appointments"), patient,
                Map.of("doctorId", doctorId, "startsAt", Instant.ofEpochSecond(startsAt + 3600).toString()))
                .andExpect(status().isCreated())).get("id").asLong();
        send(patch("/appointments/" + appointmentId + "/status"), doctor, Map.of("status", "CONFIRMED"))
                .andExpect(status().isOk());
        send(post("/appointments/" + appointmentId + "/reschedule-requests"), patient,
                Map.of("startsAt", Instant.ofEpochSecond(startsAt + 7200).toString()))
                .andExpect(status().isCreated());
        Instant checkInStart = Instant.ofEpochSecond((Instant.now().getEpochSecond() / 60 + 15) * 60);
        jdbc.update("UPDATE appointments SET starts_at=? WHERE id=?", Timestamp.from(checkInStart), appointmentId);

        send(post("/appointments/" + earlyAppointmentId + "/check-in"), patient, Map.of())
                .andExpect(status().isConflict());
        send(post("/appointments/" + appointmentId + "/check-in"), other, Map.of())
                .andExpect(status().isNotFound());
        mvc.perform(get("/appointments/waiting-room").header("Authorization", "Bearer " + patient))
                .andExpect(status().isForbidden());
        send(patch("/appointments/" + appointmentId + "/status"), patient, Map.of("status", "IN_PROGRESS"))
                .andExpect(status().isConflict());

        JsonNode checkedIn = body(send(post("/appointments/" + appointmentId + "/check-in"), patient, Map.of())
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("CONFIRMED"))
                .andExpect(jsonPath("$.checkedInAt").isNotEmpty()));
        String checkedInAt = checkedIn.get("checkedInAt").asText();
        send(post("/appointments/" + appointmentId + "/check-in"), patient, Map.of())
                .andExpect(status().isOk()).andExpect(jsonPath("$.checkedInAt").value(checkedInAt));
        jdbc.update("UPDATE appointments SET starts_at=? WHERE id=?",
                Timestamp.from(checkInStart.plusSeconds(300)), earlyAppointmentId);
        send(post("/appointments/" + earlyAppointmentId + "/check-in"), patient, Map.of()).andExpect(status().isOk());
        mvc.perform(get("/appointments/waiting-room").header("Authorization", "Bearer " + doctor))
                .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[0].id").value(appointmentId))
                .andExpect(jsonPath("$[0].checkedInAt").value(checkedInAt))
                .andExpect(jsonPath("$[1].id").value(earlyAppointmentId));
        mvc.perform(get("/appointments/waiting-room").header("Authorization", "Bearer " + otherDoctor))
                .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(0));

        jdbc.update("UPDATE appointments SET starts_at=? WHERE id=?",
                Timestamp.from(Instant.now().minusSeconds(60)), appointmentId);
        send(patch("/appointments/" + appointmentId + "/status"), doctor, Map.of("status", "NO_SHOW"))
                .andExpect(status().isConflict());
        send(patch("/appointments/" + appointmentId + "/status"), doctor, Map.of("status", "IN_PROGRESS"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("IN_PROGRESS"));
        mvc.perform(get("/appointments/" + appointmentId + "/reschedule-requests")
                        .header("Authorization", "Bearer " + patient))
                .andExpect(status().isOk()).andExpect(jsonPath("$[0].status").value("CLOSED"));
        mvc.perform(get("/appointments/waiting-room").header("Authorization", "Bearer " + doctor))
                .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].id").value(earlyAppointmentId));
        send(post("/appointments/" + appointmentId + "/notes"), doctor, Map.of("content", "Synthetic visit note"))
                .andExpect(status().isCreated());
        send(patch("/appointments/" + appointmentId + "/status"), doctor, Map.of("status", "COMPLETED"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("COMPLETED"));
        mvc.perform(get("/appointments/" + appointmentId + "/activity").header("Authorization", "Bearer " + patient))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.action == 'APPOINTMENT_CHECKED_IN')]").isNotEmpty())
                .andExpect(jsonPath("$[?(@.action == 'APPOINTMENT_IN_PROGRESS')]").isNotEmpty());
    }

    @Test
    void simultaneousBookingsCannotReserveTheSameSlot() throws Exception {
        String admin = login("admin@example.com", "admin-password-123");
        register("concurrent1@example.com");
        register("concurrent2@example.com");
        String first = login("concurrent1@example.com", "patient-password-123");
        String second = login("concurrent2@example.com", "patient-password-123");
        long doctorId = body(send(post("/doctors"), admin,
                Map.of("email", "concurrent-doctor@example.com", "password", "doctor-password-123",
                        "name", "Concurrent Doctor", "specialization", "General"))
                .andExpect(status().isCreated())).get("id").asLong();
        allowAllWeek(login("concurrent-doctor@example.com", "doctor-password-123"));
        long slot = (Instant.now().getEpochSecond() / 1800 + 2) * 1800;
        Map<String, Object> booking = Map.of("doctorId", doctorId, "startsAt", Instant.ofEpochSecond(slot).toString());
        var executor = Executors.newFixedThreadPool(2);
        var start = new CountDownLatch(1);
        try {
            var one = executor.submit(() -> {
                start.await();
                return send(post("/appointments"), first, booking).andReturn().getResponse().getStatus();
            });
            var two = executor.submit(() -> {
                start.await();
                return send(post("/appointments"), second, booking).andReturn().getResponse().getStatus();
            });
            start.countDown();
            assertEquals(java.util.List.of(201, 409),
                    java.util.stream.Stream.of(one.get(15, TimeUnit.SECONDS), two.get(15, TimeUnit.SECONDS)).sorted().toList());
        } finally {
            executor.shutdownNow();
        }
    }

    @Test
    void appointmentBookingAndChangesEmailBothParticipants() throws Exception {
        String admin = login("admin@example.com", "admin-password-123");
        register("email-patient@example.com");
        String patient = login("email-patient@example.com", "patient-password-123");
        long doctorId = body(send(post("/doctors"), admin, Map.of(
                "email", "email-doctor@example.com", "password", "doctor-password-123",
                "name", "Email Doctor", "specialization", "General")).andExpect(status().isCreated()))
                .get("id").asLong();
        invitationTokenFor("email-doctor@example.com", 1);
        String doctor = login("email-doctor@example.com", "doctor-password-123");
        org.mockito.Mockito.clearInvocations(mailSender);
        allowAllWeek(doctor);

        Instant startsAt = Instant.ofEpochSecond((Instant.now().getEpochSecond() / 1800 + 8) * 1800);
        long appointmentId = body(send(post("/appointments"), patient,
                Map.of("doctorId", doctorId, "startsAt", startsAt.toString())).andExpect(status().isCreated()))
                .get("id").asLong();
        Instant movedStartsAt = startsAt.plusSeconds(1800);
        send(patch("/appointments/" + appointmentId + "/reschedule"), patient,
                Map.of("startsAt", movedStartsAt.toString())).andExpect(status().isOk());
        send(patch("/appointments/" + appointmentId + "/status"), doctor, Map.of("status", "CANCELLED"))
                .andExpect(status().isOk());

        org.mockito.ArgumentCaptor<SimpleMailMessage> sentEmail =
                org.mockito.ArgumentCaptor.forClass(SimpleMailMessage.class);
        verify(mailSender, org.mockito.Mockito.times(4)).send(sentEmail.capture());
        List<SimpleMailMessage> messages = sentEmail.getAllValues();
        assertEquals("email-patient@example.com", messages.get(0).getTo()[0]);
        assertTrue(messages.get(0).getSubject().contains("booked"));
        assertEquals("email-doctor@example.com", messages.get(1).getTo()[0]);
        assertTrue(messages.get(1).getSubject().contains("booked"));
        assertEquals("email-doctor@example.com", messages.get(2).getTo()[0]);
        assertTrue(messages.get(2).getSubject().contains("rescheduled"));
        assertTrue(messages.get(2).getText().contains(movedStartsAt.toString()));
        assertEquals("email-patient@example.com", messages.get(3).getTo()[0]);
        assertTrue(messages.get(3).getText().contains("cancelled"));
    }

    @Test
    void doctorsCanOrderLabTestsAndPublishAuditedResultsToAppointmentParticipants() throws Exception {
        String admin = login("admin@example.com", "admin-password-123");
        register("lab-patient@example.com");
        register("lab-other@example.com");
        String patient = login("lab-patient@example.com", "patient-password-123");
        String other = login("lab-other@example.com", "patient-password-123");
        long patientId = users.findByEmail("lab-patient@example.com").orElseThrow().getId();
        long doctorId = body(send(post("/doctors"), admin, Map.of(
                "email", "lab-doctor@example.com", "password", "lab-doctor-password-123",
                "name", "Lab Doctor", "specialization", "General")).andExpect(status().isCreated()))
                .get("id").asLong();
        long otherDoctorId = body(send(post("/doctors"), admin, Map.of(
                "email", "lab-other-doctor@example.com", "password", "lab-other-doctor-password-123",
                "name", "Other Lab Doctor", "specialization", "General")).andExpect(status().isCreated()))
                .get("id").asLong();
        long doctorUserId = users.findByEmail("lab-doctor@example.com").orElseThrow().getId();
        String doctor = login("lab-doctor@example.com", "lab-doctor-password-123");
        String otherDoctor = login("lab-other-doctor@example.com", "lab-other-doctor-password-123");
        allowAllWeek(doctor);
        allowAllWeek(otherDoctor);

        Instant startsAt = Instant.ofEpochSecond((Instant.now().getEpochSecond() / 1800 + 2) * 1800);
        long appointmentId = body(send(post("/appointments"), patient,
                Map.of("doctorId", doctorId, "startsAt", startsAt.toString())).andExpect(status().isCreated()))
                .get("id").asLong();
        String ordersPath = "/appointments/" + appointmentId + "/lab-orders";
        Map<String, String> order = Map.of("testName", "Demo blood panel", "instructions", "Synthetic test instructions");
        Map<String, String> result = Map.of("result", "Synthetic lab result: within demo range");

        mvc.perform(get(ordersPath).header("Authorization", "Bearer " + other))
                .andExpect(status().isNotFound());
        send(post(ordersPath), patient, order).andExpect(status().isForbidden());
        send(post(ordersPath), doctor, order).andExpect(status().isConflict());
        send(patch("/appointments/" + appointmentId + "/status"), doctor, Map.of("status", "CONFIRMED"))
                .andExpect(status().isOk());

        send(post(ordersPath), otherDoctor, order).andExpect(status().isNotFound());
        JsonNode created = body(send(post(ordersPath), doctor, order)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.testName").value("Demo blood panel")));
        assertTrue(created.get("result").isNull());
        long orderId = created.get("id").asLong();
        String resultPath = ordersPath + "/" + orderId + "/result";
        String reviewPath = ordersPath + "/" + orderId + "/review";
        String followUpPath = ordersPath + "/" + orderId + "/follow-up-requests";

        JsonNode pendingOrders = body(mvc.perform(get(ordersPath)
                .header("Authorization", "Bearer " + patient)).andExpect(status().isOk()));
        assertTrue(pendingOrders.get(0).get("result").isNull());
        send(put(reviewPath), patient, Map.of()).andExpect(status().isConflict());
        send(post(followUpPath), patient, Map.of()).andExpect(status().isConflict());
        send(put(resultPath), patient, result).andExpect(status().isForbidden());
        send(put(resultPath), otherDoctor, result).andExpect(status().isNotFound());
        send(put(resultPath), doctor, Map.of("result", "  ")).andExpect(status().isBadRequest());
        send(put(resultPath), doctor, result).andExpect(status().isOk())
                .andExpect(jsonPath("$.result").value("Synthetic lab result: within demo range"))
                .andExpect(jsonPath("$.resultedAt").isNotEmpty());
        send(put(resultPath), doctor, result).andExpect(status().isOk());
        assertEquals(1, reminderCount(patientId, appointmentId, Notification.Type.LAB_RESULT_AVAILABLE));

        send(put(reviewPath), other, Map.of()).andExpect(status().isNotFound());
        send(post(followUpPath), other, Map.of()).andExpect(status().isNotFound());
        JsonNode review = body(send(put(reviewPath), patient, Map.of()).andExpect(status().isOk()));
        assertTrue(review.get("reviewedAt").isTextual());
        send(put(reviewPath), patient, Map.of()).andExpect(status().isOk())
                .andExpect(jsonPath("$.reviewedAt").value(review.get("reviewedAt").asText()));
        JsonNode followUp = body(send(post(followUpPath), patient,
                Map.of("message", "Could you clarify this synthetic result?"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("PENDING")));
        long followUpId = followUp.get("id").asLong();
        send(post(followUpPath), patient, Map.of()).andExpect(status().isConflict());
        mvc.perform(get("/doctor/lab-result-follow-up-queue")
                        .header("Authorization", "Bearer " + otherDoctor))
                .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(0));
        JsonNode doctorQueue = body(mvc.perform(get("/doctor/lab-result-follow-up-queue")
                .header("Authorization", "Bearer " + doctor)).andExpect(status().isOk()));
        assertEquals(1, doctorQueue.size());
        assertEquals(followUpId, doctorQueue.get(0).get("id").asLong());
        assertEquals(patientId, doctorQueue.get(0).get("patientId").asLong());
        String responsePath = "/doctor/lab-result-follow-up-requests/" + followUpId + "/respond";
        send(put(responsePath), otherDoctor, Map.of("response", "Synthetic response"))
                .andExpect(status().isNotFound());
        send(put(responsePath), doctor, Map.of("response", "  ")).andExpect(status().isBadRequest());
        send(put(responsePath), doctor, Map.of("response", "Please discuss this synthetic result at your visit."))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("RESPONDED"))
                .andExpect(jsonPath("$.respondedAt").isNotEmpty());
        send(put(responsePath), doctor, Map.of("response", "Duplicate response"))
                .andExpect(status().isConflict());
        mvc.perform(get("/doctor/lab-result-follow-up-queue")
                        .header("Authorization", "Bearer " + doctor))
                .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(0));
        assertEquals(1, reminderCount(doctorUserId, appointmentId,
                Notification.Type.LAB_RESULT_FOLLOW_UP_REQUESTED));
        assertEquals(1, reminderCount(patientId, appointmentId,
                Notification.Type.LAB_RESULT_FOLLOW_UP_RESPONDED));
        mvc.perform(get(ordersPath).header("Authorization", "Bearer " + patient))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].patientReviewedAt").isNotEmpty())
                .andExpect(jsonPath("$[0].followUpRequests[0].doctorResponse")
                        .value("Please discuss this synthetic result at your visit."));

        Map<String, String> correctedResult = Map.of("result", "Corrected synthetic lab result");
        send(put(resultPath), doctor, correctedResult).andExpect(status().isOk());
        assertEquals(2, reminderCount(patientId, appointmentId, Notification.Type.LAB_RESULT_AVAILABLE));
        mvc.perform(get(ordersPath).header("Authorization", "Bearer " + patient))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].result").value("Corrected synthetic lab result"))
                .andExpect(jsonPath("$[0].patientReviewedAt").isEmpty())
                .andExpect(jsonPath("$[0].followUpRequests[0].status").value("RESPONDED"));

        List<AuditEvent> labAudit = auditEvents
                .findByResourceTypeAndResourceIdOrderByIdAsc("APPOINTMENT", appointmentId).stream()
                .filter(event -> event.getAction().equals("LAB_ORDER_CREATED")
                        || event.getAction().startsWith("LAB_RESULT_"))
                .toList();
        assertEquals(7, labAudit.size());
        JsonNode activity = body(mvc.perform(get("/appointments/" + appointmentId + "/activity")
                .header("Authorization", "Bearer " + patient)).andExpect(status().isOk()));
        assertTrue(activity.toString().contains("LAB_ORDER_CREATED"));
        assertTrue(activity.toString().contains("LAB_RESULT_PUBLISHED"));
        assertTrue(activity.toString().contains("LAB_RESULT_UPDATED"));
        assertFalse(activity.toString().contains("Corrected synthetic lab result"));
    }

    @Test
    void acceptedReferralBookingKeepsVisitDateAndStatusSynchronized() throws Exception {
        String admin = login("admin@example.com", "admin-password-123");
        register("referral-booking-patient@example.com");
        register("referral-booking-other@example.com");
        String patient = login("referral-booking-patient@example.com", "patient-password-123");
        String otherPatient = login("referral-booking-other@example.com", "patient-password-123");
        long patientId = users.findByEmail("referral-booking-patient@example.com").orElseThrow().getId();
        long referrerDoctorId = body(send(post("/doctors"), admin, Map.of(
                "email", "referral-booking-referrer@example.com", "password", "booking-referrer-password-123",
                "name", "Referring Doctor", "specialization", "General")).andExpect(status().isCreated()))
                .get("id").asLong();
        long specialistDoctorId = body(send(post("/doctors"), admin, Map.of(
                "email", "referral-booking-specialist@example.com", "password", "booking-specialist-password-123",
                "name", "Demo Specialist", "specialization", "Cardiology")).andExpect(status().isCreated()))
                .get("id").asLong();
        String referrer = login("referral-booking-referrer@example.com", "booking-referrer-password-123");
        String specialist = login("referral-booking-specialist@example.com", "booking-specialist-password-123");
        long referrerUserId = users.findByEmail("referral-booking-referrer@example.com").orElseThrow().getId();
        allowAllWeek(referrer);
        allowAllWeek(specialist);

        Instant sourceVisit = Instant.ofEpochSecond((Instant.now().getEpochSecond() / 1800 + 2) * 1800);
        long sourceAppointmentId = body(send(post("/appointments"), patient,
                Map.of("doctorId", referrerDoctorId, "startsAt", sourceVisit.toString()))
                .andExpect(status().isCreated())).get("id").asLong();
        send(patch("/appointments/" + sourceAppointmentId + "/status"), referrer, Map.of("status", "CONFIRMED"))
                .andExpect(status().isOk());
        long referralId = body(send(post("/appointments/" + sourceAppointmentId + "/referrals"), referrer,
                Map.of("receivingDoctorId", specialistDoctorId, "reason", "Synthetic referral reason"))
                .andExpect(status().isCreated())).get("id").asLong();
        String referralStatusPath = "/doctor/referrals/" + referralId + "/status";
        String appointmentsPath = "/appointments";

        Instant firstSlot = sourceVisit.plusSeconds(86_400);
        Instant secondSlot = firstSlot.plusSeconds(1800);
        Instant thirdSlot = secondSlot.plusSeconds(1800);
        send(post(appointmentsPath), patient, Map.of(
                "doctorId", specialistDoctorId, "startsAt", firstSlot.toString(), "referralId", referralId))
                .andExpect(status().isConflict());
        send(patch(referralStatusPath), specialist, Map.of("status", "ACCEPTED"))
                .andExpect(status().isOk());
        send(post(appointmentsPath), otherPatient, Map.of(
                "doctorId", specialistDoctorId, "startsAt", firstSlot.toString(), "referralId", referralId))
                .andExpect(status().isNotFound());
        send(post(appointmentsPath), patient, Map.of(
                "doctorId", referrerDoctorId, "startsAt", firstSlot.toString(), "referralId", referralId))
                .andExpect(status().isNotFound());

        JsonNode booked = body(send(post(appointmentsPath), patient, Map.of(
                "doctorId", specialistDoctorId, "startsAt", firstSlot.toString(), "referralId", referralId))
                .andExpect(status().isCreated()));
        long specialistAppointmentId = booked.get("id").asLong();
        mvc.perform(get("/patient/referrals").header("Authorization", "Bearer " + patient))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].status").value("SCHEDULED"))
                .andExpect(jsonPath("$[0].specialistAppointmentId").value(specialistAppointmentId))
                .andExpect(jsonPath("$[0].scheduledAt").value(firstSlot.toString()));
        send(post(appointmentsPath), patient, Map.of(
                "doctorId", specialistDoctorId, "startsAt", secondSlot.toString(), "referralId", referralId))
                .andExpect(status().isConflict());

        send(patch("/appointments/" + specialistAppointmentId + "/reschedule"), patient,
                Map.of("startsAt", secondSlot.toString())).andExpect(status().isOk());
        mvc.perform(get("/patient/referrals").header("Authorization", "Bearer " + patient))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].scheduledAt").value(secondSlot.toString()))
                .andExpect(jsonPath("$[0].specialistAppointmentId").value(specialistAppointmentId));

        send(patch("/appointments/" + specialistAppointmentId + "/status"), specialist,
                Map.of("status", "CONFIRMED")).andExpect(status().isOk());
        long rescheduleRequestId = body(send(post("/appointments/" + specialistAppointmentId
                + "/reschedule-requests"), patient, Map.of("startsAt", thirdSlot.toString()))
                .andExpect(status().isCreated())).get("id").asLong();
        send(post("/appointments/" + specialistAppointmentId + "/reschedule-requests/"
                + rescheduleRequestId + "/accept"), specialist, Map.of())
                .andExpect(status().isOk());
        mvc.perform(get("/patient/referrals").header("Authorization", "Bearer " + patient))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].scheduledAt").value(thirdSlot.toString()));

        send(patch("/appointments/" + specialistAppointmentId + "/status"), patient,
                Map.of("status", "CANCELLED")).andExpect(status().isOk());
        mvc.perform(get("/patient/referrals").header("Authorization", "Bearer " + patient))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].status").value("ACCEPTED"))
                .andExpect(jsonPath("$[0].specialistAppointmentId").isEmpty())
                .andExpect(jsonPath("$[0].scheduledAt").isEmpty());
        mvc.perform(get("/doctor/referral-outbox").header("Authorization", "Bearer " + referrer))
                .andExpect(status().isOk()).andExpect(jsonPath("$[0].status").value("ACCEPTED"));
        long replacementAppointmentId = body(send(post(appointmentsPath), patient, Map.of(
                "doctorId", specialistDoctorId, "startsAt", firstSlot.toString(), "referralId", referralId))
                .andExpect(status().isCreated())).get("id").asLong();
        mvc.perform(get("/patient/referrals").header("Authorization", "Bearer " + patient))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].status").value("SCHEDULED"))
                .andExpect(jsonPath("$[0].specialistAppointmentId").value(replacementAppointmentId));
        send(patch("/appointments/" + replacementAppointmentId + "/status"), patient,
                Map.of("status", "CANCELLED")).andExpect(status().isOk());
        assertTrue(auditEvents.findByResourceTypeAndResourceIdOrderByIdAsc("REFERRAL", referralId).stream()
                .anyMatch(event -> event.getAction().equals("REFERRAL_SPECIALIST_VISIT_RESCHEDULED")));
        assertTrue(auditEvents.findByResourceTypeAndResourceIdOrderByIdAsc("REFERRAL", referralId).stream()
                .anyMatch(event -> event.getAction().equals("REFERRAL_SPECIALIST_VISIT_CANCELLED")));
        assertEquals(7, reminderCount(patientId, referralId, Notification.Type.REFERRAL_STATUS_CHANGED));
        assertEquals(7, reminderCount(referrerUserId, referralId, Notification.Type.REFERRAL_STATUS_CHANGED));
    }

    @Test
    void specialistReferralsAreScopedAndProgressThroughAssignedDoctorQueue() throws Exception {
        String admin = login("admin@example.com", "admin-password-123");
        register("referral-patient@example.com");
        register("referral-other-patient@example.com");
        String patient = login("referral-patient@example.com", "patient-password-123");
        String otherPatient = login("referral-other-patient@example.com", "patient-password-123");
        long patientId = users.findByEmail("referral-patient@example.com").orElseThrow().getId();
        long referrerDoctorId = body(send(post("/doctors"), admin, Map.of(
                "email", "referrer-doctor@example.com", "password", "referrer-password-123",
                "name", "Referring Doctor", "specialization", "General")).andExpect(status().isCreated()))
                .get("id").asLong();
        long specialistDoctorId = body(send(post("/doctors"), admin, Map.of(
                "email", "specialist-doctor@example.com", "password", "specialist-password-123",
                "name", "Demo Specialist", "specialization", "Cardiology")).andExpect(status().isCreated()))
                .get("id").asLong();
        long otherDoctorId = body(send(post("/doctors"), admin, Map.of(
                "email", "referral-other-doctor@example.com", "password", "other-doctor-password-123",
                "name", "Other Doctor", "specialization", "General")).andExpect(status().isCreated()))
                .get("id").asLong();
        String referrer = login("referrer-doctor@example.com", "referrer-password-123");
        String specialist = login("specialist-doctor@example.com", "specialist-password-123");
        String otherDoctor = login("referral-other-doctor@example.com", "other-doctor-password-123");
        long referrerUserId = users.findByEmail("referrer-doctor@example.com").orElseThrow().getId();
        long specialistUserId = users.findByEmail("specialist-doctor@example.com").orElseThrow().getId();
        allowAllWeek(referrer);
        allowAllWeek(specialist);
        allowAllWeek(otherDoctor);

        Instant startsAt = Instant.ofEpochSecond((Instant.now().getEpochSecond() / 1800 + 2) * 1800);
        long appointmentId = body(send(post("/appointments"), patient,
                Map.of("doctorId", referrerDoctorId, "startsAt", startsAt.toString()))
                .andExpect(status().isCreated())).get("id").asLong();
        String referralsPath = "/appointments/" + appointmentId + "/referrals";
        Map<String, Object> request = Map.of(
                "receivingDoctorId", specialistDoctorId, "reason", "Synthetic referral reason");

        send(post(referralsPath), patient, request).andExpect(status().isForbidden());
        mvc.perform(get(referralsPath).header("Authorization", "Bearer " + otherDoctor))
                .andExpect(status().isNotFound());
        send(post(referralsPath), referrer, request).andExpect(status().isConflict());
        send(patch("/appointments/" + appointmentId + "/status"), referrer, Map.of("status", "CONFIRMED"))
                .andExpect(status().isOk());
        send(post(referralsPath), referrer, Map.of(
                "receivingDoctorId", referrerDoctorId, "reason", "Synthetic referral reason"))
                .andExpect(status().isConflict());
        send(post(referralsPath), referrer, Map.of(
                "receivingDoctorId", specialistDoctorId, "reason", "  ")).andExpect(status().isBadRequest());
        JsonNode created = body(send(post(referralsPath), referrer, request)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("REQUESTED"))
                .andExpect(jsonPath("$.receivingDoctorName").value("Demo Specialist")));
        long referralId = created.get("id").asLong();

        mvc.perform(get("/patient/referrals").header("Authorization", "Bearer " + patient))
                .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].reason").value("Synthetic referral reason"));
        mvc.perform(get("/patient/referrals").header("Authorization", "Bearer " + otherPatient))
                .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(0));
        mvc.perform(get("/doctor/referral-queue").header("Authorization", "Bearer " + specialist))
                .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(1));
        mvc.perform(get("/doctor/referral-queue").header("Authorization", "Bearer " + referrer))
                .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(0));
        mvc.perform(get("/doctor/referral-outbox").header("Authorization", "Bearer " + referrer))
                .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(1));
        mvc.perform(get("/doctor/referral-outbox").header("Authorization", "Bearer " + otherDoctor))
                .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(0));
        mvc.perform(get("/doctor/referral-queue").header("Authorization", "Bearer " + patient))
                .andExpect(status().isForbidden());

        String statusPath = "/doctor/referrals/" + referralId + "/status";
        send(patch(statusPath), otherDoctor, Map.of("status", "ACCEPTED")).andExpect(status().isNotFound());
        send(patch(statusPath), specialist, Map.of("status", "SCHEDULED")).andExpect(status().isConflict());
        send(patch(statusPath), specialist, Map.of("status", "ACCEPTED"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("ACCEPTED"));
        send(patch(statusPath), specialist, Map.of("status", "SCHEDULED"))
                .andExpect(status().isBadRequest());
        send(patch(statusPath), specialist, Map.of("status", "SCHEDULED",
                "scheduledAt", Instant.ofEpochMilli(Instant.now().toEpochMilli() - 60_000).toString()))
                .andExpect(status().isBadRequest());
        Instant specialistVisit = Instant.ofEpochMilli(Instant.now().toEpochMilli() + 86_400_000);
        send(patch(statusPath), specialist, Map.of("status", "SCHEDULED",
                "scheduledAt", specialistVisit.toString()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("SCHEDULED"));
        send(patch(statusPath), specialist, Map.of("status", "COMPLETED"))
                .andExpect(status().isBadRequest());
        send(patch(statusPath), specialist, Map.of("status", "COMPLETED",
                "outcomeSummary", "x".repeat(2001)))
                .andExpect(status().isBadRequest());
        send(patch(statusPath), specialist, Map.of("status", "COMPLETED",
                "outcomeSummary", "  Synthetic specialist outcome summary  "))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("COMPLETED"))
                .andExpect(jsonPath("$.scheduledAt").value(specialistVisit.toString()))
                .andExpect(jsonPath("$.outcomeSummary").value("Synthetic specialist outcome summary"))
                .andExpect(jsonPath("$.completedAt").isNotEmpty());
        send(patch(statusPath), specialist, Map.of("status", "ACCEPTED")).andExpect(status().isConflict());
        mvc.perform(get("/doctor/referral-queue").header("Authorization", "Bearer " + specialist))
                .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(0));
        mvc.perform(get("/doctor/referral-outbox").header("Authorization", "Bearer " + referrer))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].outcomeSummary").value("Synthetic specialist outcome summary"));
        mvc.perform(get("/patient/referrals").header("Authorization", "Bearer " + patient))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].outcomeSummary").value("Synthetic specialist outcome summary"));
        mvc.perform(get("/doctor/referral-outbox").header("Authorization", "Bearer " + patient))
                .andExpect(status().isForbidden());

        JsonNode second = body(send(post(referralsPath), referrer, request)
                .andExpect(status().isCreated()));
        long secondReferralId = second.get("id").asLong();
        send(patch("/doctor/referrals/" + secondReferralId + "/status"), specialist,
                Map.of("status", "DECLINED")).andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("DECLINED"));
        mvc.perform(get(referralsPath).header("Authorization", "Bearer " + patient))
                .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(2));
        assertEquals(1, reminderCount(patientId, referralId, Notification.Type.REFERRAL_CREATED));
        assertEquals(1, reminderCount(patientId, secondReferralId, Notification.Type.REFERRAL_CREATED));
        assertEquals(1, reminderCount(specialistUserId, referralId, Notification.Type.REFERRAL_CREATED));
        assertEquals(1, reminderCount(specialistUserId, secondReferralId, Notification.Type.REFERRAL_CREATED));
        assertEquals(3, reminderCount(patientId, referralId, Notification.Type.REFERRAL_STATUS_CHANGED));
        assertEquals(1, reminderCount(patientId, secondReferralId, Notification.Type.REFERRAL_STATUS_CHANGED));
        assertEquals(3, reminderCount(referrerUserId, referralId, Notification.Type.REFERRAL_STATUS_CHANGED));
        assertEquals(1, reminderCount(referrerUserId, secondReferralId, Notification.Type.REFERRAL_STATUS_CHANGED));
        assertEquals(1, reminderCount(patientId, referralId, Notification.Type.REFERRAL_OUTCOME_AVAILABLE));
        assertEquals(1, reminderCount(referrerUserId, referralId, Notification.Type.REFERRAL_OUTCOME_AVAILABLE));

        List<AuditEvent> referralAudit = auditEvents
                .findByResourceTypeAndResourceIdOrderByIdAsc("REFERRAL", referralId);
        assertTrue(referralAudit.stream().anyMatch(event -> event.getAction().equals("REFERRAL_CREATED")));
        assertTrue(referralAudit.stream().anyMatch(event -> event.getAction().equals("REFERRAL_STATUS_CHANGED")));
        assertTrue(referralAudit.stream().anyMatch(event -> event.getAction().equals("REFERRAL_OUTCOME_RECORDED")));
        assertFalse(referralAudit.toString().contains("Synthetic referral reason"));
    }

    @Test
    void preventiveCareItemsAreClinicianEnteredAndPatientTracked() throws Exception {
        String admin = login("admin@example.com", "admin-password-123");
        register("preventive-patient@example.com");
        register("preventive-other-patient@example.com");
        String patient = login("preventive-patient@example.com", "patient-password-123");
        String otherPatient = login("preventive-other-patient@example.com", "patient-password-123");
        long patientId = users.findByEmail("preventive-patient@example.com").orElseThrow().getId();
        long doctorId = body(send(post("/doctors"), admin, Map.of(
                "email", "preventive-doctor@example.com", "password", "preventive-doctor-password-123",
                "name", "Preventive Doctor", "specialization", "General")).andExpect(status().isCreated()))
                .get("id").asLong();
        long otherDoctorId = body(send(post("/doctors"), admin, Map.of(
                "email", "preventive-other-doctor@example.com", "password", "other-doctor-password-123",
                "name", "Other Preventive Doctor", "specialization", "General")).andExpect(status().isCreated()))
                .get("id").asLong();
        String doctor = login("preventive-doctor@example.com", "preventive-doctor-password-123");
        String otherDoctor = login("preventive-other-doctor@example.com", "other-doctor-password-123");
        long doctorUserId = users.findByEmail("preventive-doctor@example.com").orElseThrow().getId();
        allowAllWeek(doctor);
        allowAllWeek(otherDoctor);

        Instant startsAt = Instant.ofEpochSecond((Instant.now().getEpochSecond() / 1800 + 2) * 1800);
        long appointmentId = body(send(post("/appointments"), patient,
                Map.of("doctorId", doctorId, "startsAt", startsAt.toString()))
                .andExpect(status().isCreated())).get("id").asLong();
        String itemsPath = "/appointments/" + appointmentId + "/preventive-care";
        Map<String, Object> request = Map.of("category", "SCREENING", "title", "Synthetic screening",
                "dueDate", LocalDate.now(ZoneOffset.UTC).plusDays(30).toString());

        send(post(itemsPath), patient, request).andExpect(status().isForbidden());
        send(post(itemsPath), doctor, request).andExpect(status().isConflict());
        send(patch("/appointments/" + appointmentId + "/status"), doctor, Map.of("status", "CONFIRMED"))
                .andExpect(status().isOk());
        send(post(itemsPath), doctor, Map.of("category", "SCREENING", "title", "Past screening",
                "dueDate", LocalDate.now(ZoneOffset.UTC).minusDays(1).toString()))
                .andExpect(status().isBadRequest());
        send(post(itemsPath), doctor, Map.of("category", "INVALID", "title", "Invalid category",
                "dueDate", request.get("dueDate"))).andExpect(status().isBadRequest());
        send(post(itemsPath), doctor, Map.of("category", "SCREENING", "title", "  ",
                "dueDate", request.get("dueDate"))).andExpect(status().isBadRequest());

        JsonNode created = body(send(post(itemsPath), doctor, request)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.category").value("SCREENING"))
                .andExpect(jsonPath("$.status").value("DUE"))
                .andExpect(jsonPath("$.doctorName").value("Preventive Doctor")));
        long itemId = created.get("id").asLong();

        mvc.perform(get(itemsPath).header("Authorization", "Bearer " + patient))
                .andExpect(status().isOk()).andExpect(jsonPath("$[0].title").value("Synthetic screening"));
        mvc.perform(get(itemsPath).header("Authorization", "Bearer " + otherDoctor))
                .andExpect(status().isNotFound());
        mvc.perform(get("/patient/preventive-care").header("Authorization", "Bearer " + patient))
                .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(1));
        mvc.perform(get("/patient/preventive-care").header("Authorization", "Bearer " + otherPatient))
                .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(0));
        mvc.perform(get("/patient/preventive-care").header("Authorization", "Bearer " + doctor))
                .andExpect(status().isForbidden());

        String statusPath = "/patient/preventive-care/" + itemId + "/status";
        send(patch(statusPath), otherPatient, Map.of("status", "SCHEDULED")).andExpect(status().isNotFound());
        send(patch(statusPath), doctor, Map.of("status", "SCHEDULED")).andExpect(status().isForbidden());
        send(patch(statusPath), patient, Map.of("status", "DUE")).andExpect(status().isConflict());
        send(patch(statusPath), patient, Map.of("status", "SCHEDULED"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("SCHEDULED"));
        send(patch(statusPath), patient, Map.of("status", "COMPLETED"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("COMPLETED"));
        send(patch(statusPath), patient, Map.of("status", "DECLINED")).andExpect(status().isConflict());

        assertEquals(1, reminderCount(patientId, appointmentId, Notification.Type.PREVENTIVE_CARE_ADDED));
        assertEquals(2, reminderCount(doctorUserId, appointmentId,
                Notification.Type.PREVENTIVE_CARE_STATUS_CHANGED));
        List<AuditEvent> itemAudit = auditEvents
                .findByResourceTypeAndResourceIdOrderByIdAsc("PREVENTIVE_CARE_ITEM", itemId);
        assertTrue(itemAudit.stream().anyMatch(event -> event.getAction().equals("PREVENTIVE_CARE_ADDED")));
        assertEquals(2, itemAudit.stream()
                .filter(event -> event.getAction().equals("PREVENTIVE_CARE_STATUS_CHANGED")).count());
        assertFalse(itemAudit.toString().contains("Synthetic screening"));
    }

    @Test
    void completedVisitsHavePatientSummariesAuditedEditsAndOneFollowUpReminder() throws Exception {
        String admin = login("admin@example.com", "admin-password-123");
        register("summary-patient@example.com");
        register("summary-other@example.com");
        String patient = login("summary-patient@example.com", "patient-password-123");
        String other = login("summary-other@example.com", "patient-password-123");
        long patientId = users.findByEmail("summary-patient@example.com").orElseThrow().getId();
        long doctorId = body(send(post("/doctors"), admin, Map.of(
                "email", "summary-doctor@example.com", "password", "summary-doctor-password-123",
                "name", "Summary Doctor", "specialization", "General")).andExpect(status().isCreated()))
                .get("id").asLong();
        String doctor = login("summary-doctor@example.com", "summary-doctor-password-123");
        allowAllWeek(doctor);

        Instant startsAt = Instant.ofEpochSecond((Instant.now().getEpochSecond() / 1800 + 2) * 1800);
        long appointmentId = body(send(post("/appointments"), patient,
                Map.of("doctorId", doctorId, "startsAt", startsAt.toString())).andExpect(status().isCreated()))
                .get("id").asLong();
        String summaryPath = "/appointments/" + appointmentId + "/visit-summary";
        LocalDate followUpDate = LocalDate.now(ZoneOffset.UTC).plusDays(2);
        Map<String, Object> summary = Map.of("summary", "Synthetic visit summary",
                "followUpInstructions", "Synthetic follow-up instructions", "followUpDate", followUpDate.toString());

        mvc.perform(get(summaryPath).header("Authorization", "Bearer " + patient)).andExpect(status().isConflict());
        send(put(summaryPath), doctor, summary).andExpect(status().isConflict());
        mvc.perform(get(summaryPath).header("Authorization", "Bearer " + other)).andExpect(status().isNotFound());

        send(patch("/appointments/" + appointmentId + "/status"), doctor, Map.of("status", "CONFIRMED"))
                .andExpect(status().isOk());
        send(patch("/appointments/" + appointmentId + "/status"), doctor, Map.of("status", "COMPLETED"))
                .andExpect(status().isOk());
        send(put(summaryPath), doctor, Map.of("summary", "Synthetic visit summary",
                "followUpInstructions", "Synthetic instructions", "followUpDate",
                LocalDate.now(ZoneOffset.UTC).minusDays(1).toString())).andExpect(status().isBadRequest());

        send(put(summaryPath), doctor, summary).andExpect(status().isOk())
                .andExpect(jsonPath("$.summary").value("Synthetic visit summary"))
                .andExpect(jsonPath("$.followUpDate").value(followUpDate.toString()));
        send(put(summaryPath), doctor, summary).andExpect(status().isOk());
        Map<String, Object> updatedSummary = Map.of("summary", "Updated synthetic visit summary",
                "followUpInstructions", "Synthetic follow-up instructions", "followUpDate", followUpDate.toString());
        send(put(summaryPath), doctor, updatedSummary).andExpect(status().isOk());

        mvc.perform(get(summaryPath).header("Authorization", "Bearer " + patient))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.summary").value("Updated synthetic visit summary"))
                .andExpect(jsonPath("$.followUpInstructions").value("Synthetic follow-up instructions"));
        JsonNode activity = body(mvc.perform(get("/appointments/" + appointmentId + "/activity")
                .header("Authorization", "Bearer " + patient)).andExpect(status().isOk()));
        assertTrue(activity.toString().contains("VISIT_SUMMARY_CREATED"));
        assertTrue(activity.toString().contains("VISIT_SUMMARY_UPDATED"));
        assertEquals(2, auditEvents.findByResourceTypeAndResourceIdOrderByIdAsc("APPOINTMENT", appointmentId)
                .stream().filter(event -> event.getAction().startsWith("VISIT_SUMMARY_")
                        && !event.getAction().equals("VISIT_SUMMARY_READ")).count());
        assertEquals(2, reminderCount(patientId, appointmentId, Notification.Type.VISIT_SUMMARY_AVAILABLE));

        visitFollowUpReminders.dispatchDueReminders(followUpDate.minusDays(1));
        assertEquals(0, reminderCount(patientId, appointmentId, Notification.Type.VISIT_FOLLOW_UP_REMINDER));
        visitFollowUpReminders.dispatchDueReminders(followUpDate);
        visitFollowUpReminders.dispatchDueReminders(followUpDate);
        assertEquals(1, reminderCount(patientId, appointmentId, Notification.Type.VISIT_FOLLOW_UP_REMINDER));
        assertEquals(0, reminderCount(users.findByEmail("summary-doctor@example.com").orElseThrow().getId(),
                appointmentId, Notification.Type.VISIT_FOLLOW_UP_REMINDER));
    }

    @Test
    void followUpTasksTrackPatientProgressAndSendDueReminders() throws Exception {
        String admin = login("admin@example.com", "admin-password-123");
        register("task-patient@example.com");
        register("task-other-patient@example.com");
        String patient = login("task-patient@example.com", "patient-password-123");
        String otherPatient = login("task-other-patient@example.com", "patient-password-123");
        long patientId = users.findByEmail("task-patient@example.com").orElseThrow().getId();
        long doctorId = body(send(post("/doctors"), admin, Map.of(
                "email", "task-doctor@example.com", "password", "task-doctor-password-123",
                "name", "Task Doctor", "specialization", "General")).andExpect(status().isCreated()))
                .get("id").asLong();
        long doctorUserId = users.findByEmail("task-doctor@example.com").orElseThrow().getId();
        send(post("/doctors"), admin, Map.of(
                "email", "task-other-doctor@example.com", "password", "task-other-doctor-password-123",
                "name", "Other Task Doctor", "specialization", "General"))
                .andExpect(status().isCreated());
        String doctor = login("task-doctor@example.com", "task-doctor-password-123");
        String otherDoctor = login("task-other-doctor@example.com", "task-other-doctor-password-123");
        allowAllWeek(doctor);
        allowAllWeek(otherDoctor);

        Instant startsAt = Instant.ofEpochSecond((Instant.now().getEpochSecond() / 1800 + 2) * 1800);
        long appointmentId = body(send(post("/appointments"), patient,
                Map.of("doctorId", doctorId, "startsAt", startsAt.toString())).andExpect(status().isCreated()))
                .get("id").asLong();
        String tasksPath = "/appointments/" + appointmentId + "/follow-up-tasks";
        LocalDate dueDate = LocalDate.now(ZoneOffset.UTC).plusDays(2);
        Map<String, Object> taskRequest = Map.of("title", "Review the care plan",
                "description", "Synthetic follow-up instructions", "dueDate", dueDate.toString());
        send(post(tasksPath), doctor, taskRequest).andExpect(status().isConflict());
        send(post(tasksPath), patient, taskRequest).andExpect(status().isForbidden());

        send(patch("/appointments/" + appointmentId + "/status"), doctor, Map.of("status", "CONFIRMED"))
                .andExpect(status().isOk());
        send(patch("/appointments/" + appointmentId + "/status"), doctor, Map.of("status", "COMPLETED"))
                .andExpect(status().isOk());
        send(post(tasksPath), otherDoctor, taskRequest).andExpect(status().isNotFound());
        send(post(tasksPath), doctor, Map.of("title", "Past task", "dueDate",
                LocalDate.now(ZoneOffset.UTC).minusDays(1).toString())).andExpect(status().isBadRequest());

        JsonNode created = body(send(post(tasksPath), doctor, taskRequest)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("OPEN"))
                .andExpect(jsonPath("$.dueDate").value(dueDate.toString())));
        long taskId = created.get("id").asLong();
        String statusPath = tasksPath + "/" + taskId + "/status";
        assertEquals(1, reminderCount(patientId, appointmentId, Notification.Type.FOLLOW_UP_TASK_ASSIGNED));

        mvc.perform(get(tasksPath).header("Authorization", "Bearer " + otherPatient))
                .andExpect(status().isNotFound());
        mvc.perform(get(tasksPath).header("Authorization", "Bearer " + otherDoctor))
                .andExpect(status().isNotFound());
        mvc.perform(get(tasksPath).header("Authorization", "Bearer " + patient))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].title").value("Review the care plan"));
        send(patch(statusPath), patient, Map.of("status", "OPEN")).andExpect(status().isBadRequest());
        send(patch(statusPath), doctor, Map.of("status", "COMPLETED")).andExpect(status().isBadRequest());

        send(patch(statusPath), patient, Map.of("status", "NEEDS_HELP"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("NEEDS_HELP"));
        assertEquals(1, reminderCount(doctorUserId, appointmentId,
                Notification.Type.FOLLOW_UP_TASK_HELP_REQUESTED));
        send(patch(statusPath), doctor, Map.of("status", "OPEN"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("OPEN"));
        assertEquals(1, reminderCount(patientId, appointmentId, Notification.Type.FOLLOW_UP_TASK_REOPENED));

        followUpTaskReminders.dispatchDueReminders(dueDate.minusDays(1));
        assertEquals(0, reminderCount(patientId, appointmentId, Notification.Type.FOLLOW_UP_TASK_DUE));
        followUpTaskReminders.dispatchDueReminders(dueDate);
        followUpTaskReminders.dispatchDueReminders(dueDate);
        assertEquals(1, reminderCount(patientId, appointmentId, Notification.Type.FOLLOW_UP_TASK_DUE));

        send(patch(statusPath), patient, Map.of("status", "COMPLETED"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.completedAt").isNotEmpty());
        assertEquals(1, reminderCount(doctorUserId, appointmentId, Notification.Type.FOLLOW_UP_TASK_COMPLETED));
        followUpTaskReminders.dispatchDueReminders(dueDate.plusDays(1));
        assertEquals(1, reminderCount(patientId, appointmentId, Notification.Type.FOLLOW_UP_TASK_DUE));

        List<AuditEvent> taskAudit = auditEvents
                .findByResourceTypeAndResourceIdOrderByIdAsc("APPOINTMENT", appointmentId).stream()
                .filter(event -> event.getAction().startsWith("FOLLOW_UP_TASK_")
                        && !event.getAction().equals("FOLLOW_UP_TASKS_READ"))
                .toList();
        assertEquals(4, taskAudit.size());
        JsonNode activity = body(mvc.perform(get("/appointments/" + appointmentId + "/activity")
                .header("Authorization", "Bearer " + patient)).andExpect(status().isOk()));
        assertTrue(activity.toString().contains("FOLLOW_UP_TASK_CREATED"));
        assertTrue(activity.toString().contains("FOLLOW_UP_TASK_HELP_REQUESTED"));
        assertTrue(activity.toString().contains("FOLLOW_UP_TASK_REOPENED"));
        assertTrue(activity.toString().contains("FOLLOW_UP_TASK_COMPLETED"));
        assertFalse(activity.toString().contains("Synthetic follow-up instructions"));
    }

    @Test
    void patientsCanRequestPrescriptionRefillsAndAssignedDoctorsCanReviewThem() throws Exception {
        String admin = login("admin@example.com", "admin-password-123");
        register("refill-patient@example.com");
        register("refill-other-patient@example.com");
        String patient = login("refill-patient@example.com", "patient-password-123");
        String otherPatient = login("refill-other-patient@example.com", "patient-password-123");
        long doctorId = body(send(post("/doctors"), admin, Map.of(
                "email", "refill-doctor@example.com", "password", "refill-doctor-password-123",
                "name", "Refill Doctor", "specialization", "General")).andExpect(status().isCreated()))
                .get("id").asLong();
        String doctor = login("refill-doctor@example.com", "refill-doctor-password-123");
        body(send(post("/doctors"), admin, Map.of(
                "email", "refill-other-doctor@example.com", "password", "refill-other-doctor-password-123",
                "name", "Other Refill Doctor", "specialization", "General")).andExpect(status().isCreated()));
        String otherDoctor = login("refill-other-doctor@example.com", "refill-other-doctor-password-123");
        allowAllWeek(doctor);

        Instant startsAt = Instant.ofEpochSecond((Instant.now().getEpochSecond() / 1800 + 2) * 1800);
        long appointmentId = body(send(post("/appointments"), patient,
                Map.of("doctorId", doctorId, "startsAt", startsAt.toString())).andExpect(status().isCreated()))
                .get("id").asLong();
        send(patch("/appointments/" + appointmentId + "/status"), doctor, Map.of("status", "CONFIRMED"))
                .andExpect(status().isOk());
        send(patch("/appointments/" + appointmentId + "/status"), doctor, Map.of("status", "COMPLETED"))
                .andExpect(status().isOk());
        String prescriptionsPath = "/appointments/" + appointmentId + "/prescriptions";
        long firstPrescriptionId = body(send(post(prescriptionsPath), doctor, Map.of(
                "medication", "Synthetic medication A", "dosage", "Synthetic dosage",
                "instructions", "Synthetic instructions")).andExpect(status().isCreated())).get("id").asLong();
        long secondPrescriptionId = body(send(post(prescriptionsPath), doctor, Map.of(
                "medication", "Synthetic medication B", "dosage", "Synthetic dosage",
                "instructions", "Synthetic instructions")).andExpect(status().isCreated())).get("id").asLong();
        long upcomingAppointmentId = body(send(post("/appointments"), patient,
                Map.of("doctorId", doctorId, "startsAt", startsAt.plusSeconds(1800).toString()))
                .andExpect(status().isCreated())).get("id").asLong();
        send(patch("/appointments/" + upcomingAppointmentId + "/status"), doctor, Map.of("status", "CONFIRMED"))
                .andExpect(status().isOk());
        long upcomingPrescriptionId = body(send(post("/appointments/" + upcomingAppointmentId + "/prescriptions"),
                doctor, Map.of("medication", "Synthetic future medication", "dosage", "Synthetic dosage",
                        "instructions", "Synthetic instructions")).andExpect(status().isCreated())).get("id").asLong();

        JsonNode medications = body(mvc.perform(get("/patient/medications")
                .header("Authorization", "Bearer " + patient)).andExpect(status().isOk()));
        assertEquals(3, medications.size());
        JsonNode upcomingPrescription = null;
        for (JsonNode medication : medications) {
            if (medication.path("prescriptionId").asLong() == upcomingPrescriptionId) {
                upcomingPrescription = medication;
            }
        }
        assertNotNull(upcomingPrescription);
        assertFalse(upcomingPrescription.path("canRequestRefill").asBoolean());
        assertEquals(0, body(mvc.perform(get("/patient/medications")
                .header("Authorization", "Bearer " + otherPatient)).andExpect(status().isOk())).size());
        mvc.perform(get("/patient/medications").header("Authorization", "Bearer " + doctor))
                .andExpect(status().isForbidden());
        mvc.perform(get("/doctor/refill-requests").header("Authorization", "Bearer " + patient))
                .andExpect(status().isForbidden());

        String doseEventsPath = "/patient/medication-dose-events";
        String firstDosePath = "/patient/prescriptions/" + firstPrescriptionId + "/dose-events";
        send(post(firstDosePath), patient, Map.of("status", "INVALID")).andExpect(status().isBadRequest());
        send(post(firstDosePath), otherPatient, Map.of("status", "TAKEN")).andExpect(status().isNotFound());
        send(post(firstDosePath), doctor, Map.of("status", "TAKEN")).andExpect(status().isForbidden());
        JsonNode takenDose = body(send(post(firstDosePath), patient, Map.of("status", "TAKEN"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("TAKEN"))
                .andExpect(jsonPath("$.prescriptionId").value(firstPrescriptionId)));
        long takenDoseId = takenDose.path("id").asLong();
        send(post("/patient/prescriptions/" + secondPrescriptionId + "/dose-events"), patient,
                Map.of("status", "MISSED")).andExpect(status().isCreated()).andExpect(jsonPath("$.status").value("MISSED"));
        mvc.perform(get(doseEventsPath).header("Authorization", "Bearer " + patient))
                .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(2));
        mvc.perform(get(doseEventsPath).header("Authorization", "Bearer " + doctor))
                .andExpect(status().isForbidden());
        mvc.perform(get("/doctor/medication-adherence").header("Authorization", "Bearer " + doctor))
                .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[?(@.status == 'TAKEN')]").isNotEmpty())
                .andExpect(jsonPath("$[?(@.status == 'MISSED')]").isNotEmpty());
        mvc.perform(get("/doctor/medication-adherence").header("Authorization", "Bearer " + otherDoctor))
                .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(0));
        String doseReviewPath = "/doctor/medication-adherence/" + takenDoseId + "/review";
        send(patch(doseReviewPath), patient, Map.of("note", "Synthetic follow-up note"))
                .andExpect(status().isForbidden());
        send(patch(doseReviewPath), otherDoctor, Map.of("note", "Synthetic follow-up note"))
                .andExpect(status().isNotFound());
        send(patch(doseReviewPath), doctor, Map.of("note", "  "))
                .andExpect(status().isBadRequest());
        send(patch(doseReviewPath), doctor, Map.of("note", "Synthetic follow-up note"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.reviewNote").value("Synthetic follow-up note"))
                .andExpect(jsonPath("$.reviewedAt").isNotEmpty());
        send(patch(doseReviewPath), doctor, Map.of("note", "Another note"))
                .andExpect(status().isConflict());
        JsonNode patientDoseHistory = body(mvc.perform(get(doseEventsPath)
                .header("Authorization", "Bearer " + patient)).andExpect(status().isOk()));
        boolean patientSawReview = false;
        for (JsonNode event : patientDoseHistory) {
            if (event.path("id").asLong() == takenDoseId) {
                patientSawReview = "Synthetic follow-up note".equals(event.path("reviewNote").asText());
            }
        }
        assertTrue(patientSawReview);
        mvc.perform(get("/notifications").header("Authorization", "Bearer " + patient))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.type == 'MEDICATION_DOSE_REVIEWED')]").isNotEmpty());
        mvc.perform(get("/notifications").header("Authorization", "Bearer " + doctor))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.type == 'MEDICATION_DOSE_REPORTED')]").isNotEmpty());

        JsonNode firstRequest = body(send(post("/patient/prescriptions/" + firstPrescriptionId + "/refill-requests"),
                patient, Map.of("note", "Synthetic patient note")).andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("PENDING")));
        long firstRequestId = firstRequest.path("id").asLong();
        send(post("/patient/prescriptions/" + firstPrescriptionId + "/refill-requests"), patient, Map.of())
                .andExpect(status().isConflict());
        send(post("/patient/prescriptions/" + firstPrescriptionId + "/refill-requests"), otherPatient, Map.of())
                .andExpect(status().isNotFound());
        send(post("/patient/prescriptions/" + upcomingPrescriptionId + "/refill-requests"), patient, Map.of())
                .andExpect(status().isConflict());
        JsonNode secondRequest = body(send(post("/patient/prescriptions/" + secondPrescriptionId + "/refill-requests"),
                patient, Map.of()).andExpect(status().isCreated()));
        long secondRequestId = secondRequest.path("id").asLong();

        JsonNode queue = body(mvc.perform(get("/doctor/refill-requests")
                .header("Authorization", "Bearer " + doctor)).andExpect(status().isOk()));
        assertEquals(2, queue.size());
        assertEquals("Synthetic patient note", queue.get(0).path("patientNote").asText());
        assertEquals(0, body(mvc.perform(get("/doctor/refill-requests")
                .header("Authorization", "Bearer " + otherDoctor)).andExpect(status().isOk())).size());
        send(patch("/doctor/refill-requests/" + firstRequestId), otherDoctor,
                Map.of("status", "APPROVED")).andExpect(status().isNotFound());
        send(patch("/doctor/refill-requests/" + firstRequestId), doctor,
                Map.of("status", "APPROVED", "note", "Synthetic review note"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("APPROVED"));
        send(patch("/doctor/refill-requests/" + firstRequestId), doctor,
                Map.of("status", "DECLINED")).andExpect(status().isConflict());
        send(patch("/doctor/refill-requests/" + secondRequestId), doctor,
                Map.of("status", "DECLINED")).andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("DECLINED"));

        JsonNode reviewedMedications = body(mvc.perform(get("/patient/medications")
                .header("Authorization", "Bearer " + patient)).andExpect(status().isOk()));
        JsonNode approvedPrescription = null;
        JsonNode declinedPrescription = null;
        for (JsonNode medication : reviewedMedications) {
            if (medication.path("prescriptionId").asLong() == firstPrescriptionId) approvedPrescription = medication;
            if (medication.path("prescriptionId").asLong() == secondPrescriptionId) declinedPrescription = medication;
        }
        assertNotNull(approvedPrescription);
        assertNotNull(declinedPrescription);
        assertEquals("APPROVED", approvedPrescription.at("/refillRequests/0/status").asText());
        assertEquals("Synthetic review note", approvedPrescription.at("/refillRequests/0/doctorNote").asText());
        assertEquals("DECLINED", declinedPrescription.at("/refillRequests/0/status").asText());
        mvc.perform(get("/notifications").header("Authorization", "Bearer " + patient))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.type == 'PRESCRIPTION_REFILL_APPROVED')]").isNotEmpty())
                .andExpect(jsonPath("$[?(@.type == 'PRESCRIPTION_REFILL_DECLINED')]").isNotEmpty());
        mvc.perform(get("/notifications").header("Authorization", "Bearer " + doctor))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.type == 'PRESCRIPTION_REFILL_REQUESTED')]").isNotEmpty());
    }

    @Test
    void patientsCanReportMedicationStatusForClinicianReconciliation() throws Exception {
        String admin = login("admin@example.com", "admin-password-123");
        register("reconciliation-patient@example.com");
        register("reconciliation-other-patient@example.com");
        String patient = login("reconciliation-patient@example.com", "patient-password-123");
        String otherPatient = login("reconciliation-other-patient@example.com", "patient-password-123");
        long doctorId = body(send(post("/doctors"), admin, Map.of(
                "email", "reconciliation-doctor@example.com", "password", "reconciliation-doctor-password-123",
                "name", "Reconciliation Doctor", "specialization", "General")).andExpect(status().isCreated()))
                .get("id").asLong();
        body(send(post("/doctors"), admin, Map.of(
                "email", "reconciliation-other-doctor@example.com", "password", "reconciliation-other-doctor-password-123",
                "name", "Other Reconciliation Doctor", "specialization", "General")).andExpect(status().isCreated()));
        String doctor = login("reconciliation-doctor@example.com", "reconciliation-doctor-password-123");
        String otherDoctor = login("reconciliation-other-doctor@example.com", "reconciliation-other-doctor-password-123");
        allowAllWeek(doctor);

        Instant startsAt = Instant.ofEpochSecond((Instant.now().getEpochSecond() / 1800 + 2) * 1800);
        long appointmentId = body(send(post("/appointments"), patient,
                Map.of("doctorId", doctorId, "startsAt", startsAt.toString())).andExpect(status().isCreated()))
                .get("id").asLong();
        send(patch("/appointments/" + appointmentId + "/status"), doctor, Map.of("status", "CONFIRMED"))
                .andExpect(status().isOk());
        send(patch("/appointments/" + appointmentId + "/status"), doctor, Map.of("status", "COMPLETED"))
                .andExpect(status().isOk());
        long prescriptionId = body(send(post("/appointments/" + appointmentId + "/prescriptions"), doctor,
                Map.of("medication", "Synthetic reconciliation medication", "dosage", "Synthetic dosage",
                        "instructions", "Synthetic instructions")).andExpect(status().isCreated())).get("id").asLong();

        String reportPath = "/patient/prescriptions/" + prescriptionId + "/reconciliation-events";
        send(post(reportPath), patient, Map.of("status", "INVALID")).andExpect(status().isBadRequest());
        send(post(reportPath), otherPatient, Map.of("status", "STOPPED")).andExpect(status().isNotFound());
        JsonNode report = body(send(post(reportPath), patient,
                Map.of("status", "STOPPED", "note", "Not currently taking")).andExpect(status().isCreated())
                .andExpect(jsonPath("$.patientStatus").value("STOPPED"))
                .andExpect(jsonPath("$.clinicianDecision").doesNotExist()));
        long reportId = report.path("id").asLong();
        send(post(reportPath), patient, Map.of("status", "TAKING")).andExpect(status().isConflict());
        mvc.perform(get("/patient/medication-reconciliation-events").header("Authorization", "Bearer " + doctor))
                .andExpect(status().isForbidden());
        mvc.perform(get("/doctor/medication-reconciliation").header("Authorization", "Bearer " + patient))
                .andExpect(status().isForbidden());
        mvc.perform(get("/doctor/medication-reconciliation").header("Authorization", "Bearer " + doctor))
                .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].patientNote").value("Not currently taking"));
        mvc.perform(get("/doctor/medication-reconciliation").header("Authorization", "Bearer " + otherDoctor))
                .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(0));

        String reviewPath = "/doctor/medication-reconciliation/" + reportId;
        send(patch(reviewPath), otherDoctor,
                Map.of("decision", "FOLLOW_UP_REQUIRED", "note", "Contact the clinic"))
                .andExpect(status().isNotFound());
        send(patch(reviewPath), doctor, Map.of("decision", "FOLLOW_UP_REQUIRED", "note", " "))
                .andExpect(status().isBadRequest());
        send(patch(reviewPath), doctor,
                Map.of("decision", "FOLLOW_UP_REQUIRED", "note", "Please discuss this at your next visit."))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.clinicianDecision").value("FOLLOW_UP_REQUIRED"))
                .andExpect(jsonPath("$.reviewedAt").isNotEmpty());
        send(patch(reviewPath), doctor,
                Map.of("decision", "CONFIRMED_STOPPED")).andExpect(status().isConflict());
        mvc.perform(get("/patient/medication-reconciliation-events")
                        .header("Authorization", "Bearer " + patient))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].clinicianNote").value("Please discuss this at your next visit."));
        mvc.perform(get("/notifications").header("Authorization", "Bearer " + doctor))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.type == 'MED_RECONCILIATION_REPORTED')]").isNotEmpty());
        mvc.perform(get("/notifications").header("Authorization", "Bearer " + patient))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.type == 'MED_RECONCILIATION_REVIEWED')]").isNotEmpty());
    }

    @Test
    void careOverviewAggregatesPatientVisitsAndDoctorFollowUpQueue() throws Exception {
        String admin = login("admin@example.com", "admin-password-123");
        register("overview-patient@example.com");
        register("overview-other-patient@example.com");
        String patient = login("overview-patient@example.com", "patient-password-123");
        String otherPatient = login("overview-other-patient@example.com", "patient-password-123");
        long doctorId = body(send(post("/doctors"), admin, Map.of(
                "email", "overview-doctor@example.com", "password", "overview-doctor-password-123",
                "name", "Overview Doctor", "specialization", "General")).andExpect(status().isCreated()))
                .get("id").asLong();
        String doctor = login("overview-doctor@example.com", "overview-doctor-password-123");
        allowAllWeek(doctor);

        Instant startsAt = Instant.ofEpochSecond((Instant.now().getEpochSecond() / 1800 + 2) * 1800);
        long completedAppointmentId = body(send(post("/appointments"), patient,
                Map.of("doctorId", doctorId, "startsAt", startsAt.toString())).andExpect(status().isCreated()))
                .get("id").asLong();
        long upcomingAppointmentId = body(send(post("/appointments"), patient,
                Map.of("doctorId", doctorId, "startsAt", startsAt.plusSeconds(1800).toString()))
                .andExpect(status().isCreated())).get("id").asLong();
        send(patch("/appointments/" + completedAppointmentId + "/status"), doctor, Map.of("status", "CONFIRMED"))
                .andExpect(status().isOk());
        send(patch("/appointments/" + completedAppointmentId + "/status"), doctor, Map.of("status", "COMPLETED"))
                .andExpect(status().isOk());

        String labOrdersPath = "/appointments/" + completedAppointmentId + "/lab-orders";
        JsonNode labOrder = body(send(post(labOrdersPath), doctor,
                Map.of("testName", "Synthetic panel")).andExpect(status().isCreated()));
        send(put(labOrdersPath + "/" + labOrder.get("id").asLong() + "/result"), doctor,
                Map.of("result", "Synthetic result")).andExpect(status().isOk());
        send(put("/appointments/" + completedAppointmentId + "/visit-summary"), doctor,
                Map.of("summary", "Synthetic visit summary", "followUpInstructions", "Synthetic instructions"))
                .andExpect(status().isOk());

        String taskPath = "/appointments/" + completedAppointmentId + "/follow-up-tasks";
        LocalDate dueDate = LocalDate.now(ZoneOffset.UTC).plusDays(2);
        JsonNode overdueTask = body(send(post(taskPath), doctor,
                Map.of("title", "Overdue task", "dueDate", dueDate.toString())).andExpect(status().isCreated()));
        JsonNode helpTask = body(send(post(taskPath), doctor,
                Map.of("title", "Needs help task", "dueDate", dueDate.toString())).andExpect(status().isCreated()));
        send(patch(taskPath + "/" + helpTask.get("id").asLong() + "/status"), patient,
                Map.of("status", "NEEDS_HELP")).andExpect(status().isOk());
        jdbc.update("UPDATE follow_up_tasks SET due_date=? WHERE id=?",
                LocalDate.now(ZoneOffset.UTC).minusDays(1), overdueTask.get("id").asLong());

        JsonNode patientOverview = body(mvc.perform(get("/care-overview")
                .header("Authorization", "Bearer " + patient)).andExpect(status().isOk()));
        assertEquals(upcomingAppointmentId, patientOverview.at("/upcomingAppointments/0/id").asLong());
        assertEquals("Overview Doctor", patientOverview.at("/upcomingAppointments/0/doctorName").asText());
        assertEquals("Synthetic result", patientOverview.at("/recentResults/0/result").asText());
        assertEquals("Synthetic visit summary", patientOverview.at("/recentSummaries/0/summary").asText());
        assertEquals(2, patientOverview.path("openTasks").size());
        assertEquals(2, patientOverview.path("actionItems").size());
        assertEquals("FOLLOW_UP_TASK", patientOverview.at("/actionItems/0/category").asText());
        assertTrue(patientOverview.at("/actionItems/0/overdue").asBoolean());
        assertEquals("WAITING_FOR_CLINICIAN", patientOverview.at("/actionItems/1/state").asText());

        JsonNode doctorQueue = body(mvc.perform(get("/doctor/follow-up-task-queue")
                .header("Authorization", "Bearer " + doctor)).andExpect(status().isOk()));
        assertEquals(2, doctorQueue.size());
        assertEquals("NEEDS_HELP", doctorQueue.get(0).path("status").asText());
        assertTrue(doctorQueue.get(1).path("overdue").asBoolean());
        JsonNode doctorActionPlan = body(mvc.perform(get("/doctor/care-action-plan")
                .header("Authorization", "Bearer " + doctor)).andExpect(status().isOk()));
        assertEquals(2, doctorActionPlan.size());
        assertEquals("FOLLOW_UP_TASK", doctorActionPlan.get(0).path("category").asText());
        assertTrue(doctorActionPlan.get(0).path("overdue").asBoolean());
        mvc.perform(get("/doctor/follow-up-task-queue").header("Authorization", "Bearer " + otherPatient))
                .andExpect(status().isForbidden());
        mvc.perform(get("/doctor/care-action-plan").header("Authorization", "Bearer " + otherPatient))
                .andExpect(status().isForbidden());
        mvc.perform(get("/care-overview").header("Authorization", "Bearer " + doctor))
                .andExpect(status().isForbidden());
        JsonNode otherPatientOverview = body(mvc.perform(get("/care-overview")
                .header("Authorization", "Bearer " + otherPatient)).andExpect(status().isOk()));
        assertEquals(0, otherPatientOverview.path("recentResults").size());
        assertEquals(0, otherPatientOverview.path("openTasks").size());
        assertEquals(0, otherPatientOverview.path("actionItems").size());
    }

    @Test
    void healthTimelineAggregatesHistoryAndRequiresPatientGrantedDoctorAccess() throws Exception {
        String admin = login("admin@example.com", "admin-password-123");
        register("timeline-patient@example.com");
        register("timeline-other-patient@example.com");
        String patient = login("timeline-patient@example.com", "patient-password-123");
        String otherPatient = login("timeline-other-patient@example.com", "patient-password-123");
        long patientId = users.findByEmail("timeline-patient@example.com").orElseThrow().getId();
        long doctorId = body(send(post("/doctors"), admin, Map.of(
                "email", "timeline-doctor@example.com", "password", "timeline-doctor-password-123",
                "name", "Timeline Doctor", "specialization", "General")).andExpect(status().isCreated()))
                .get("id").asLong();
        long otherDoctorId = body(send(post("/doctors"), admin, Map.of(
                "email", "timeline-other-doctor@example.com", "password", "timeline-other-doctor-password-123",
                "name", "Other Timeline Doctor", "specialization", "General")).andExpect(status().isCreated()))
                .get("id").asLong();
        String doctor = login("timeline-doctor@example.com", "timeline-doctor-password-123");
        String otherDoctor = login("timeline-other-doctor@example.com", "timeline-other-doctor-password-123");
        allowAllWeek(doctor);

        Instant startsAt = Instant.ofEpochSecond((Instant.now().getEpochSecond() / 1800 + 4) * 1800);
        long appointmentId = body(send(post("/appointments"), patient,
                Map.of("doctorId", doctorId, "startsAt", startsAt.toString()))
                .andExpect(status().isCreated())).get("id").asLong();
        send(patch("/appointments/" + appointmentId + "/status"), doctor, Map.of("status", "CONFIRMED"))
                .andExpect(status().isOk());
        send(post("/appointments/" + appointmentId + "/preventive-care"), doctor, Map.of(
                "category", "SCREENING", "title", "Synthetic timeline screening",
                "dueDate", LocalDate.now(ZoneOffset.UTC).plusDays(20).toString()))
                .andExpect(status().isCreated());

        long labOrderId = body(send(post("/appointments/" + appointmentId + "/lab-orders"), doctor,
                Map.of("testName", "Synthetic timeline panel")).andExpect(status().isCreated()))
                .get("id").asLong();
        send(put("/appointments/" + appointmentId + "/lab-orders/" + labOrderId + "/result"), doctor,
                Map.of("result", "Synthetic timeline result")).andExpect(status().isOk());
        send(post("/appointments/" + appointmentId + "/referrals"), doctor, Map.of(
                "receivingDoctorId", otherDoctorId, "reason", "Synthetic timeline referral"))
                .andExpect(status().isCreated());
        send(patch("/appointments/" + appointmentId + "/status"), doctor, Map.of("status", "COMPLETED"))
                .andExpect(status().isOk());
        send(put("/appointments/" + appointmentId + "/visit-summary"), doctor, Map.of(
                "summary", "Synthetic timeline summary", "followUpInstructions", "Synthetic next step"))
                .andExpect(status().isOk());
        long prescriptionId = body(send(post("/appointments/" + appointmentId + "/prescriptions"), doctor, Map.of(
                "medication", "Synthetic timeline medication", "dosage", "Synthetic dosage",
                "instructions", "Synthetic instructions")).andExpect(status().isCreated()))
                .get("id").asLong();
        send(post("/patient/prescriptions/" + prescriptionId + "/reconciliation-events"), patient,
                Map.of("status", "TAKING", "note", "Synthetic timeline medication report"))
                .andExpect(status().isCreated());
        long taskId = body(send(post("/appointments/" + appointmentId + "/follow-up-tasks"), doctor, Map.of(
                "title", "Synthetic timeline task",
                "dueDate", LocalDate.now(ZoneOffset.UTC).plusDays(5).toString()))
                .andExpect(status().isCreated())).get("id").asLong();

        JsonNode timeline = body(mvc.perform(get("/patient/timeline")
                .header("Authorization", "Bearer " + patient)).andExpect(status().isOk()));
        List<String> categories = new java.util.ArrayList<>();
        Instant previous = null;
        for (JsonNode entry : timeline) {
            categories.add(entry.path("category").asText());
            Instant occurredAt = Instant.parse(entry.path("occurredAt").asText());
            if (previous != null) assertFalse(previous.isBefore(occurredAt));
            previous = occurredAt;
            assertEquals(appointmentId, entry.path("appointmentId").asLong());
        }
        assertTrue(categories.containsAll(List.of("APPOINTMENT", "VISIT_SUMMARY", "LAB_RESULT",
                "MEDICATION_RECONCILIATION", "REFERRAL", "PREVENTIVE_CARE", "FOLLOW_UP_TASK")));
        assertEquals(0, body(mvc.perform(get("/patient/timeline")
                .header("Authorization", "Bearer " + otherPatient)).andExpect(status().isOk())).size());
        mvc.perform(get("/patient/timeline").header("Authorization", "Bearer " + doctor))
                .andExpect(status().isForbidden());
        JsonNode csvExport = body(send(post("/patient/timeline/export"), patient,
                Map.of("format", "CSV")).andExpect(status().isOk()));
        JsonNode printExport = body(send(post("/patient/timeline/export"), patient,
                Map.of("format", "PRINT")).andExpect(status().isOk()));
        assertEquals(timeline.size(), csvExport.size());
        assertEquals(timeline.size(), printExport.size());
        JsonNode fhirBundle = body(send(post("/patient/timeline/export/fhir"), patient, Map.of())
                .andExpect(status().isOk()));
        assertEquals("Bundle", fhirBundle.path("resourceType").asText());
        assertEquals("collection", fhirBundle.path("type").asText());
        Map<String, JsonNode> fhirResources = new HashMap<>();
        Set<String> fullUrls = new HashSet<>();
        for (JsonNode bundleEntry : fhirBundle.path("entry")) {
            fullUrls.add(bundleEntry.path("fullUrl").asText());
            JsonNode resource = bundleEntry.path("resource");
            fhirResources.put(resource.path("resourceType").asText(), resource);
        }
        assertTrue(fhirResources.keySet().containsAll(List.of("Patient", "Appointment", "Encounter",
                "DocumentReference", "DiagnosticReport", "MedicationStatement", "ServiceRequest", "Task")));
        assertEquals("fulfilled", fhirResources.get("Appointment").path("status").asText());
        assertEquals("completed", fhirResources.get("Encounter").path("status").asText());
        assertEquals("final", fhirResources.get("DiagnosticReport").path("status").asText());
        assertEquals("active", fhirResources.get("MedicationStatement").path("status").asText());
        for (JsonNode bundleEntry : fhirBundle.path("entry")) {
            for (JsonNode reference : bundleEntry.path("resource").findValues("reference")) {
                if (reference.asText().startsWith("urn:uuid:")) {
                    assertTrue(fullUrls.contains(reference.asText()));
                }
            }
        }
        String shareFromDate = LocalDate.now(ZoneOffset.UTC).minusDays(1).toString();
        String shareThroughDate = LocalDate.now(ZoneOffset.UTC).plusDays(1).toString();
        String recipientEmail = "timeline-doctor@example.com";
        JsonNode createdShare = body(send(post("/patients/me/fhir-shares"), patient,
                Map.of("categories", List.of("LAB_RESULT"), "fromDate", shareFromDate,
                        "throughDate", shareThroughDate, "durationDays", 7,
                        "recipientEmail", recipientEmail))
                .andExpect(status().isCreated()));
        String shareToken = createdShare.path("token").asText();
        assertEquals(43, shareToken.length());
        assertEquals(0, jdbc.queryForObject(
                "SELECT COUNT(*) FROM patient_fhir_shares WHERE token_hash = ?", Integer.class, shareToken));
        assertEquals(shareFromDate, createdShare.path("fromDate").asText());
        assertEquals(shareThroughDate, createdShare.path("throughDate").asText());
        assertEquals(recipientEmail, createdShare.path("recipientEmail").asText());
        assertFalse(createdShare.has("tokenHash"));
        mvc.perform(post("/external/fhir-shares/access").header("X-FHIR-Share-Token", shareToken))
                .andExpect(status().isUnauthorized());
        mvc.perform(post("/external/fhir-shares/access")
                        .header("Authorization", "Bearer " + patient)
                        .header("X-FHIR-Share-Token", shareToken))
                .andExpect(status().isForbidden());
        mvc.perform(post("/external/fhir-shares/access")
                        .header("Authorization", "Bearer " + otherDoctor)
                        .header("X-FHIR-Share-Token", shareToken))
                .andExpect(status().isForbidden());
        long recipientUserId = users.findByEmail(recipientEmail).orElseThrow().getId();
        jdbc.update("UPDATE user_accounts SET email_verified = false WHERE id = ?", recipientUserId);
        assertFalse(users.findById(recipientUserId).orElseThrow().isEmailVerified());
        mvc.perform(get("/auth/me").header("Authorization", "Bearer " + doctor))
                .andExpect(status().isOk()).andExpect(jsonPath("$.emailVerified").value(false));
        mvc.perform(post("/external/fhir-shares/access")
                        .header("Authorization", "Bearer " + doctor)
                        .header("X-FHIR-Share-Token", shareToken))
                .andExpect(status().isForbidden());
        assertEquals(0, jdbc.queryForObject(
                "SELECT COUNT(*) FROM patient_fhir_share_access_events WHERE share_id = ?",
                Integer.class, createdShare.path("id").asLong()));
        send(post("/auth/email-verification-requests"), null, Map.of("email", recipientEmail))
                .andExpect(status().isAccepted());
        String verificationLink = verificationEmailFor(recipientEmail).getText().lines()
                .filter(line -> line.startsWith("http://")).findFirst().orElseThrow();
        String verificationToken = org.springframework.web.util.UriComponentsBuilder.fromUriString(verificationLink)
                .build().getQueryParams().getFirst("emailVerificationToken");
        send(post("/auth/email-verifications"), null, Map.of("token", verificationToken))
                .andExpect(status().isNoContent());
        send(post("/auth/email-verifications"), null, Map.of("token", verificationToken))
                .andExpect(status().isBadRequest());
        assertTrue(users.findById(recipientUserId).orElseThrow().isEmailVerified());
        mvc.perform(get("/auth/me").header("Authorization", "Bearer " + doctor))
                .andExpect(status().isOk()).andExpect(jsonPath("$.emailVerified").value(true));
        var scopedResponse = mvc.perform(post("/external/fhir-shares/access")
                .header("Authorization", "Bearer " + doctor)
                .header("X-FHIR-Share-Token", shareToken)).andExpect(status().isOk()).andReturn();
        assertEquals("application/fhir+json", scopedResponse.getResponse().getContentType());
        assertTrue(scopedResponse.getResponse().getHeader("Cache-Control").contains("no-store"));
        JsonNode scopedBundle = json.readTree(scopedResponse.getResponse().getContentAsByteArray());
        Set<String> scopedResourceTypes = new HashSet<>();
        for (JsonNode bundleEntry : scopedBundle.path("entry")) {
            scopedResourceTypes.add(bundleEntry.path("resource").path("resourceType").asText());
        }
        assertEquals(Set.of("Patient", "DiagnosticReport"), scopedResourceTypes);
        JsonNode outOfRangeShare = body(send(post("/patients/me/fhir-shares"), patient,
                Map.of("categories", List.of("LAB_RESULT"), "throughDate",
                        LocalDate.of(2000, 1, 1).toString(), "durationDays", 7,
                        "recipientEmail", recipientEmail))
                .andExpect(status().isCreated()));
        String outOfRangeToken = outOfRangeShare.path("token").asText();
        JsonNode outOfRangeBundle = body(mvc.perform(post("/external/fhir-shares/access")
                .header("Authorization", "Bearer " + doctor)
                .header("X-FHIR-Share-Token", outOfRangeToken))
                .andExpect(status().isOk()));
        Set<String> outOfRangeResourceTypes = new HashSet<>();
        for (JsonNode bundleEntry : outOfRangeBundle.path("entry")) {
            outOfRangeResourceTypes.add(bundleEntry.path("resource").path("resourceType").asText());
        }
        assertEquals(Set.of("Patient"), outOfRangeResourceTypes);
        JsonNode shareList = body(mvc.perform(get("/patients/me/fhir-shares")
                .header("Authorization", "Bearer " + patient)).andExpect(status().isOk()));
        int createdShareIndex = -1;
        for (int index = 0; index < shareList.size(); index++) {
            if (shareList.get(index).path("id").asLong() == createdShare.path("id").asLong()) {
                createdShareIndex = index;
            }
        }
        assertTrue(createdShareIndex >= 0);
        assertFalse(shareList.get(createdShareIndex).hasNonNull("token"));
        assertEquals(recipientEmail, shareList.get(createdShareIndex).path("recipientEmail").asText());
        assertEquals(1, shareList.get(createdShareIndex).path("accessCount").asInt());
        assertEquals(1, shareList.get(createdShareIndex).path("recentAccesses").size());
        assertEquals(1, jdbc.queryForObject(
                "SELECT COUNT(*) FROM notifications WHERE user_id = ? AND type = 'FHIR_SHARE_ACCESSED' AND resource_id = ?",
                Integer.class, patientId, createdShare.path("id").asLong()));
        JsonNode accessNotifications = body(mvc.perform(get("/notifications")
                .header("Authorization", "Bearer " + patient)).andExpect(status().isOk()));
        boolean accessNotificationFound = false;
        for (JsonNode notification : accessNotifications) {
            if (notification.path("type").asText().equals("FHIR_SHARE_ACCESSED")
                    && notification.path("resourceId").asLong() == createdShare.path("id").asLong()) {
                accessNotificationFound = true;
                assertFalse(notification.has("message"));
            }
        }
        assertTrue(accessNotificationFound);
        mvc.perform(delete("/patients/me/fhir-shares/" + createdShare.path("id").asLong())
                        .header("Authorization", "Bearer " + patient))
                .andExpect(status().isNoContent());
        mvc.perform(post("/external/fhir-shares/access")
                        .header("Authorization", "Bearer " + doctor)
                        .header("X-FHIR-Share-Token", shareToken))
                .andExpect(status().isNotFound());
        send(post("/patients/me/fhir-shares"), patient,
                Map.of("categories", List.of("LAB_RESULT"), "durationDays", 31,
                        "recipientEmail", recipientEmail))
                .andExpect(status().isBadRequest());
        send(post("/patients/me/fhir-shares"), patient,
                Map.of("categories", List.of("LAB_RESULT"), "fromDate", shareFromDate,
                        "throughDate", LocalDate.of(2000, 1, 1).toString(), "durationDays", 7,
                        "recipientEmail", recipientEmail))
                .andExpect(status().isBadRequest());
        send(post("/patients/me/fhir-shares"), doctor,
                Map.of("categories", List.of("LAB_RESULT"), "durationDays", 7,
                        "recipientEmail", recipientEmail))
                .andExpect(status().isForbidden());
        send(post("/patient/timeline/export"), patient, Map.of("format", "UNSUPPORTED"))
                .andExpect(status().isBadRequest());
        send(post("/patient/timeline/export"), doctor, Map.of("format", "CSV"))
                .andExpect(status().isForbidden());
        send(post("/patient/timeline/export/fhir"), doctor, Map.of())
                .andExpect(status().isForbidden());

        String sharedTimelinePath = "/patient/timeline/shared/" + patientId;
        mvc.perform(get(sharedTimelinePath).header("Authorization", "Bearer " + otherDoctor))
                .andExpect(status().isNotFound());
        long grantId = body(send(post("/patients/me/medical-history/access-grants"), patient,
                Map.of("doctorId", doctorId, "durationDays", 30)).andExpect(status().isCreated()))
                .get("id").asLong();
        JsonNode sharedTimeline = body(mvc.perform(get(sharedTimelinePath)
                .header("Authorization", "Bearer " + doctor)).andExpect(status().isOk()));
        assertEquals(timeline.size(), sharedTimeline.size());
        assertEquals(0, body(mvc.perform(get("/patient/timeline/shared/" + users
                .findByEmail("timeline-other-patient@example.com").orElseThrow().getId())
                .header("Authorization", "Bearer " + doctor)).andExpect(status().isNotFound())).size());
        assertTrue(auditEvents.findByResourceTypeAndResourceIdOrderByIdAsc(
                        "PATIENT_HEALTH_TIMELINE", patientId).stream()
                .anyMatch(event -> event.getActorId().equals(users.findByEmail("timeline-doctor@example.com")
                        .orElseThrow().getId())
                        && event.getAction().equals("SHARED_PATIENT_HEALTH_TIMELINE_READ")));
        List<String> exportActions = auditEvents
                .findByResourceTypeAndResourceIdOrderByIdAsc("PATIENT_HEALTH_TIMELINE", patientId).stream()
                .map(AuditEvent::getAction).toList();
        assertTrue(exportActions.contains("PATIENT_HEALTH_TIMELINE_EXPORTED_CSV"));
        assertTrue(exportActions.contains("PATIENT_HEALTH_TIMELINE_EXPORTED_PRINT"));
        assertTrue(exportActions.contains("PATIENT_HEALTH_TIMELINE_EXPORTED_FHIR"));
        List<String> shareActions = auditEvents
                .findByResourceTypeAndResourceIdOrderByIdAsc("PATIENT_FHIR_SHARE",
                        createdShare.path("id").asLong()).stream()
                .map(AuditEvent::getAction).toList();
        assertTrue(shareActions.contains("FHIR_SHARE_CREATED"));
        assertTrue(shareActions.contains("FHIR_SHARE_REVOKED"));
        mvc.perform(delete("/patients/me/medical-history/access-grants/" + grantId)
                        .header("Authorization", "Bearer " + patient))
                .andExpect(status().isNoContent());
        mvc.perform(get(sharedTimelinePath).header("Authorization", "Bearer " + doctor))
                .andExpect(status().isNotFound());
    }

    @Test
    void existingDoctorCanReverifyEmailWithoutLosingTheirSession() throws Exception {
        String admin = login("admin@example.com", "admin-password-123");
        register("reverify-share-patient@example.com");
        String patient = login("reverify-share-patient@example.com", "patient-password-123");
        String email = "reverify-share-doctor@example.com";
        send(post("/doctors"), admin, Map.of(
                "email", email, "password", "doctor-password-123",
                "name", "Reverify Doctor", "specialization", "General")).andExpect(status().isCreated());
        invitationTokenFor(email, 1);
        long userId = users.findByEmail(email).orElseThrow().getId();
        jdbc.update("DELETE FROM email_verification_tokens WHERE user_id = ?", userId);
        jdbc.update("UPDATE user_accounts SET email_verified = true WHERE id = ?", userId);
        String doctor = login(email, "doctor-password-123");
        org.mockito.Mockito.clearInvocations(mailSender);
        jdbc.update("UPDATE user_accounts SET email_verified = false WHERE id = ?", userId);
        String shareToken = body(send(post("/patients/me/fhir-shares"), patient,
                Map.of("categories", List.of("LAB_RESULT"), "durationDays", 7, "recipientEmail", email))
                .andExpect(status().isCreated())).path("token").asText();
        mvc.perform(post("/external/fhir-shares/access")
                        .header("Authorization", "Bearer " + doctor)
                        .header("X-FHIR-Share-Token", shareToken)).andExpect(status().isForbidden());
        mvc.perform(get("/auth/me").header("Authorization", "Bearer " + doctor))
                .andExpect(status().isOk()).andExpect(jsonPath("$.emailVerified").value(false));
        send(post("/auth/email-verification-requests"), null, Map.of("email", email))
                .andExpect(status().isAccepted());
        String link = verificationEmailFor(email).getText().lines()
                .filter(line -> line.startsWith("http://")).findFirst().orElseThrow();
        String token = org.springframework.web.util.UriComponentsBuilder.fromUriString(link).build()
                .getQueryParams().getFirst("emailVerificationToken");
        send(post("/auth/email-verifications"), null, Map.of("token", token)).andExpect(status().isNoContent());
        mvc.perform(post("/external/fhir-shares/access")
                        .header("Authorization", "Bearer " + doctor)
                        .header("X-FHIR-Share-Token", shareToken)).andExpect(status().isOk());
    }

    @Test
    void careActionPlansAggregateAllWorkflowTypesForTheirOwners() throws Exception {
        String admin = login("admin@example.com", "admin-password-123");
        register("action-plan-patient@example.com");
        register("action-plan-other-patient@example.com");
        String patient = login("action-plan-patient@example.com", "patient-password-123");
        String otherPatient = login("action-plan-other-patient@example.com", "patient-password-123");
        long doctorId = body(send(post("/doctors"), admin, Map.of(
                "email", "action-plan-doctor@example.com", "password", "action-plan-doctor-password-123",
                "name", "Action Plan Doctor", "specialization", "General")).andExpect(status().isCreated()))
                .get("id").asLong();
        long specialistId = body(send(post("/doctors"), admin, Map.of(
                "email", "action-plan-specialist@example.com", "password", "action-plan-specialist-password-123",
                "name", "Action Plan Specialist", "specialization", "Cardiology"))
                .andExpect(status().isCreated())).get("id").asLong();
        String doctor = login("action-plan-doctor@example.com", "action-plan-doctor-password-123");
        String specialist = login("action-plan-specialist@example.com", "action-plan-specialist-password-123");
        allowAllWeek(doctor);
        allowAllWeek(specialist);

        Instant startsAt = Instant.ofEpochSecond((Instant.now().getEpochSecond() / 1800 + 2) * 1800);
        long appointmentId = body(send(post("/appointments"), patient,
                Map.of("doctorId", doctorId, "startsAt", startsAt.toString()))
                .andExpect(status().isCreated())).get("id").asLong();
        send(patch("/appointments/" + appointmentId + "/status"), doctor, Map.of("status", "CONFIRMED"))
                .andExpect(status().isOk());

        send(post("/appointments/" + appointmentId + "/preventive-care"), doctor, Map.of(
                "category", "SCREENING", "title", "Synthetic action-plan screening",
                "dueDate", LocalDate.now(ZoneOffset.UTC).plusDays(10).toString()))
                .andExpect(status().isCreated());
        send(post("/appointments/" + appointmentId + "/referrals"), doctor, Map.of(
                "receivingDoctorId", specialistId, "reason", "Synthetic action-plan referral"))
                .andExpect(status().isCreated());

        String labOrdersPath = "/appointments/" + appointmentId + "/lab-orders";
        long labOrderId = body(send(post(labOrdersPath), doctor, Map.of(
                "testName", "Synthetic action-plan panel")).andExpect(status().isCreated()))
                .get("id").asLong();
        send(put(labOrdersPath + "/" + labOrderId + "/result"), doctor,
                Map.of("result", "Synthetic action-plan result")).andExpect(status().isOk());
        send(post("/appointments/" + appointmentId + "/lab-orders/" + labOrderId + "/follow-up-requests"),
                patient, Map.of("message", "Synthetic question for the clinician"))
                .andExpect(status().isCreated());

        send(patch("/appointments/" + appointmentId + "/status"), doctor, Map.of("status", "COMPLETED"))
                .andExpect(status().isOk());
        long prescriptionId = body(send(post("/appointments/" + appointmentId + "/prescriptions"), doctor, Map.of(
                "medication", "Synthetic action-plan medication", "dosage", "Synthetic dosage",
                "instructions", "Synthetic instructions")).andExpect(status().isCreated()))
                .get("id").asLong();
        send(post("/patient/prescriptions/" + prescriptionId + "/reconciliation-events"), patient,
                Map.of("status", "UNSURE", "note", "Synthetic medication question"))
                .andExpect(status().isCreated());
        long taskId = body(send(post("/appointments/" + appointmentId + "/follow-up-tasks"), doctor, Map.of(
                "title", "Synthetic action-plan task",
                "dueDate", LocalDate.now(ZoneOffset.UTC).plusDays(2).toString()))
                .andExpect(status().isCreated())).get("id").asLong();
        send(patch("/appointments/" + appointmentId + "/follow-up-tasks/" + taskId + "/status"),
                patient, Map.of("status", "NEEDS_HELP")).andExpect(status().isOk());

        JsonNode patientPlan = body(mvc.perform(get("/care-overview")
                .header("Authorization", "Bearer " + patient)).andExpect(status().isOk()))
                .path("actionItems");
        List<String> patientCategories = new java.util.ArrayList<>();
        patientPlan.forEach(item -> patientCategories.add(item.path("category").asText()));
        assertTrue(patientCategories.containsAll(List.of("FOLLOW_UP_TASK", "LAB_RESULT_QUESTION",
                "MEDICATION_RECONCILIATION", "PREVENTIVE_CARE", "SPECIALIST_REFERRAL")));
        assertEquals(0, body(mvc.perform(get("/care-overview")
                .header("Authorization", "Bearer " + otherPatient)).andExpect(status().isOk()))
                .path("actionItems").size());

        JsonNode doctorPlan = body(mvc.perform(get("/doctor/care-action-plan")
                .header("Authorization", "Bearer " + doctor)).andExpect(status().isOk()));
        List<String> doctorCategories = new java.util.ArrayList<>();
        doctorPlan.forEach(item -> doctorCategories.add(item.path("category").asText()));
        assertTrue(doctorCategories.containsAll(List.of("FOLLOW_UP_TASK", "LAB_RESULT_QUESTION",
                "MEDICATION_RECONCILIATION")));
        JsonNode specialistPlan = body(mvc.perform(get("/doctor/care-action-plan")
                .header("Authorization", "Bearer " + specialist)).andExpect(status().isOk()));
        assertEquals("SPECIALIST_REFERRAL", specialistPlan.path(0).path("category").asText());
    }

    @Test
    void appointmentRemindersAreIdempotentAndFollowRescheduledAppointments() throws Exception {
        String admin = login("admin@example.com", "admin-password-123");
        register("reminder-patient@example.com");
        String patient = login("reminder-patient@example.com", "patient-password-123");
        long patientId = users.findByEmail("reminder-patient@example.com").orElseThrow().getId();
        long doctorId = body(send(post("/doctors"), admin, Map.of(
                "email", "reminder-doctor@example.com", "password", "doctor-password-123",
                "name", "Reminder Doctor", "specialization", "General")).andExpect(status().isCreated()))
                .get("id").asLong();
        long doctorUserId = users.findByEmail("reminder-doctor@example.com").orElseThrow().getId();
        String doctor = login("reminder-doctor@example.com", "doctor-password-123");
        allowAllWeek(doctor);

        Instant startsAt = Instant.ofEpochSecond((Instant.now().getEpochSecond() / 1800 + 51) * 1800);
        long appointmentId = body(send(post("/appointments"), patient,
                Map.of("doctorId", doctorId, "startsAt", startsAt.toString())).andExpect(status().isCreated()))
                .get("id").asLong();
        Instant reminderAt = startsAt.minusSeconds(24 * 60 * 60L);
        appointmentReminders.dispatchDueReminders(reminderAt);
        appointmentReminders.dispatchDueReminders(reminderAt);
        assertEquals(1, reminderCount(patientId, appointmentId, Notification.Type.APPOINTMENT_REMINDER_24_HOURS));
        assertEquals(1, reminderCount(doctorUserId, appointmentId, Notification.Type.APPOINTMENT_REMINDER_24_HOURS));

        Instant movedStartsAt = startsAt.plusSeconds(3600);
        send(patch("/appointments/" + appointmentId + "/reschedule"), patient,
                Map.of("startsAt", movedStartsAt.toString())).andExpect(status().isOk());
        appointmentReminders.dispatchDueReminders(startsAt.minusSeconds(3600));
        assertEquals(0, reminderCount(patientId, appointmentId, Notification.Type.APPOINTMENT_REMINDER_1_HOUR));
        appointmentReminders.dispatchDueReminders(movedStartsAt.minusSeconds(24 * 60 * 60L));
        appointmentReminders.dispatchDueReminders(movedStartsAt.minusSeconds(3600));
        appointmentReminders.dispatchDueReminders(movedStartsAt.minusSeconds(3600));
        assertEquals(2, reminderCount(patientId, appointmentId, Notification.Type.APPOINTMENT_REMINDER_24_HOURS));
        assertEquals(2, reminderCount(doctorUserId, appointmentId, Notification.Type.APPOINTMENT_REMINDER_24_HOURS));
        assertEquals(1, reminderCount(patientId, appointmentId, Notification.Type.APPOINTMENT_REMINDER_1_HOUR));
        assertEquals(1, reminderCount(doctorUserId, appointmentId, Notification.Type.APPOINTMENT_REMINDER_1_HOUR));

        Instant cancelledStartsAt = startsAt.plusSeconds(7200);
        long cancelledId = body(send(post("/appointments"), patient,
                Map.of("doctorId", doctorId, "startsAt", cancelledStartsAt.toString())).andExpect(status().isCreated()))
                .get("id").asLong();
        send(patch("/appointments/" + cancelledId + "/status"), patient, Map.of("status", "CANCELLED"))
                .andExpect(status().isOk());
        appointmentReminders.dispatchDueReminders(cancelledStartsAt.minusSeconds(24 * 60 * 60L));
        assertEquals(0, reminderCount(patientId, cancelledId, Notification.Type.APPOINTMENT_REMINDER_24_HOURS));
        assertEquals(0, reminderCount(doctorUserId, cancelledId, Notification.Type.APPOINTMENT_REMINDER_24_HOURS));
    }

    @Test
    void notificationPreferencesControlReminderChannelsPerParticipant() throws Exception {
        String admin = login("admin@example.com", "admin-password-123");
        register("preference-patient@example.com");
        String patient = login("preference-patient@example.com", "patient-password-123");
        long patientId = users.findByEmail("preference-patient@example.com").orElseThrow().getId();
        long doctorId = body(send(post("/doctors"), admin, Map.of(
                "email", "preference-doctor@example.com", "password", "doctor-password-123",
                "name", "Preference Doctor", "specialization", "General")).andExpect(status().isCreated()))
                .get("id").asLong();
        invitationTokenFor("preference-doctor@example.com", 1);
        long doctorUserId = users.findByEmail("preference-doctor@example.com").orElseThrow().getId();
        String doctor = login("preference-doctor@example.com", "doctor-password-123");
        allowAllWeek(doctor);

        mvc.perform(get("/notification-preferences").header("Authorization", "Bearer " + patient))
                .andExpect(status().isOk()).andExpect(jsonPath("$.inApp24Hours").value(true))
                .andExpect(jsonPath("$.email24Hours").value(false))
                .andExpect(jsonPath("$.inApp1Hour").value(true))
                .andExpect(jsonPath("$.email1Hour").value(false));
        Map<String, Object> preferences = Map.of("inApp24Hours", false, "email24Hours", true,
                "inApp1Hour", false, "email1Hour", false);
        send(put("/notification-preferences"), patient, preferences).andExpect(status().isOk())
                .andExpect(jsonPath("$.inApp24Hours").value(false))
                .andExpect(jsonPath("$.email24Hours").value(true));
        mvc.perform(get("/notification-preferences").header("Authorization", "Bearer " + patient))
                .andExpect(status().isOk()).andExpect(jsonPath("$.inApp24Hours").value(false))
                .andExpect(jsonPath("$.email24Hours").value(true))
                .andExpect(jsonPath("$.inApp1Hour").value(false));
        send(put("/notification-preferences"), patient, Map.of("inApp24Hours", true))
                .andExpect(status().isBadRequest());

        Instant startsAt = Instant.ofEpochSecond((Instant.now().getEpochSecond() / 1800 + 51) * 1800);
        long appointmentId = body(send(post("/appointments"), patient,
                Map.of("doctorId", doctorId, "startsAt", startsAt.toString())).andExpect(status().isCreated()))
                .get("id").asLong();
        org.mockito.Mockito.clearInvocations(mailSender);
        appointmentReminders.dispatchDueReminders(startsAt.minusSeconds(24 * 60 * 60L));
        assertEquals(0, reminderCount(patientId, appointmentId, Notification.Type.APPOINTMENT_REMINDER_24_HOURS));
        assertEquals(1, reminderCount(doctorUserId, appointmentId, Notification.Type.APPOINTMENT_REMINDER_24_HOURS));
        org.mockito.ArgumentCaptor<SimpleMailMessage> sentEmail =
                org.mockito.ArgumentCaptor.forClass(SimpleMailMessage.class);
        verify(mailSender).send(sentEmail.capture());
        assertEquals("preference-patient@example.com", sentEmail.getValue().getTo()[0]);

        appointmentReminders.dispatchDueReminders(startsAt.minusSeconds(3600));
        assertEquals(0, reminderCount(patientId, appointmentId, Notification.Type.APPOINTMENT_REMINDER_1_HOUR));
        assertEquals(1, reminderCount(doctorUserId, appointmentId, Notification.Type.APPOINTMENT_REMINDER_1_HOUR));
    }

    @Test
    void waitlistNotifiesPatientsAfterCancellationWithoutBookingAutomatically() throws Exception {
        String admin = login("admin@example.com", "admin-password-123");
        register("waitlist-owner@example.com");
        register("waitlist-patient@example.com");
        register("waitlist-second@example.com");
        register("waitlist-withdrawn@example.com");
        String owner = login("waitlist-owner@example.com", "patient-password-123");
        String patient = login("waitlist-patient@example.com", "patient-password-123");
        String second = login("waitlist-second@example.com", "patient-password-123");
        String withdrawn = login("waitlist-withdrawn@example.com", "patient-password-123");
        long doctorId = body(send(post("/doctors"), admin, Map.of(
                "email", "waitlist-doctor@example.com", "password", "doctor-password-123",
                "name", "Waitlist Doctor", "specialization", "General")).andExpect(status().isCreated()))
                .get("id").asLong();
        String doctor = login("waitlist-doctor@example.com", "doctor-password-123");
        allowAllWeek(doctor);
        Instant startsAt = LocalDate.now(ZoneId.of("UTC")).plusDays(2).atTime(10, 0)
                .atZone(ZoneId.of("UTC")).toInstant();
        long appointmentId = body(send(post("/appointments"), owner,
                Map.of("doctorId", doctorId, "startsAt", startsAt.toString())).andExpect(status().isCreated()))
                .get("id").asLong();

        JsonNode availableForWaitlist = body(mvc.perform(get("/doctors/" + doctorId + "/waitlist-slots")
                        .param("date", LocalDate.ofInstant(startsAt, ZoneId.of("UTC")).toString())
                        .header("Authorization", "Bearer " + patient))
                .andExpect(status().isOk()));
        assertEquals(startsAt.toString(), availableForWaitlist.get(0).asText());
        long entryId = body(send(post("/waitlist"), patient,
                Map.of("doctorId", doctorId, "startsAt", startsAt.toString())).andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("WAITING"))
                .andExpect(jsonPath("$.doctorName").value("Waitlist Doctor"))).get("id").asLong();
        long secondEntryId = body(send(post("/waitlist"), second,
                Map.of("doctorId", doctorId, "startsAt", startsAt.toString())).andExpect(status().isCreated()))
                .get("id").asLong();
        long withdrawnId = body(send(post("/waitlist"), withdrawn,
                Map.of("doctorId", doctorId, "startsAt", startsAt.toString())).andExpect(status().isCreated()))
                .get("id").asLong();
        send(post("/waitlist"), patient, Map.of("doctorId", doctorId, "startsAt", startsAt.toString()))
                .andExpect(status().isConflict());
        send(delete("/waitlist/" + entryId), second, Map.of()).andExpect(status().isNotFound());
        send(delete("/waitlist/" + entryId), second, Map.of()).andExpect(status().isNotFound());
        send(delete("/waitlist/" + withdrawnId), withdrawn, Map.of()).andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("WITHDRAWN"));
        mvc.perform(get("/waitlist").header("Authorization", "Bearer " + patient))
                .andExpect(status().isOk()).andExpect(jsonPath("$[0].id").value(entryId));
        mvc.perform(get("/waitlist").header("Authorization", "Bearer " + doctor))
                .andExpect(status().isForbidden());

        send(patch("/appointments/" + appointmentId + "/status"), owner, Map.of("status", "CANCELLED"))
                .andExpect(status().isOk());
        mvc.perform(get("/waitlist").header("Authorization", "Bearer " + patient))
                .andExpect(status().isOk()).andExpect(jsonPath("$[0].status").value("OFFERED"))
                .andExpect(jsonPath("$[0].notifiedAt").isNotEmpty())
                .andExpect(jsonPath("$[0].offerExpiresAt").isNotEmpty());
        mvc.perform(get("/waitlist").header("Authorization", "Bearer " + second))
                .andExpect(status().isOk()).andExpect(jsonPath("$[0].id").value(secondEntryId))
                .andExpect(jsonPath("$[0].status").value("WAITING"));
        mvc.perform(get("/notifications").header("Authorization", "Bearer " + patient))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.type == 'WAITLIST_SLOT_AVAILABLE' && @.resourceId == " + entryId + ")]").isNotEmpty());
        mvc.perform(get("/notifications").header("Authorization", "Bearer " + second))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.type == 'WAITLIST_SLOT_AVAILABLE')]").isEmpty());
        JsonNode slotsDuringOffer = body(mvc.perform(get("/doctors/" + doctorId + "/slots")
                .param("date", LocalDate.ofInstant(startsAt, ZoneId.of("UTC")).toString())
                .header("Authorization", "Bearer " + second)).andExpect(status().isOk()));
        org.junit.jupiter.api.Assertions.assertFalse(slotsDuringOffer.toString().contains(startsAt.toString()));
        mvc.perform(get("/appointments").header("Authorization", "Bearer " + patient))
                .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(0));
        send(post("/appointments"), second, Map.of("doctorId", doctorId, "startsAt", startsAt.toString()))
                .andExpect(status().isConflict());
        long acceptedAppointmentId = body(send(post("/waitlist/" + entryId + "/accept"), patient, Map.of())
                .andExpect(status().isOk()).andExpect(jsonPath("$.waitlistEntry.status").value("BOOKED")))
                .get("appointmentId").asLong();
        mvc.perform(get("/notifications").header("Authorization", "Bearer " + patient))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.type == 'APPOINTMENT_BOOKED' && @.resourceId == "
                        + acceptedAppointmentId + ")]").isNotEmpty());
        mvc.perform(get("/waitlist").header("Authorization", "Bearer " + second))
                .andExpect(status().isOk()).andExpect(jsonPath("$[0].status").value("CLOSED"));
        send(post("/waitlist"), second, Map.of("doctorId", doctorId, "startsAt", startsAt.toString()))
                .andExpect(status().isConflict());
        mvc.perform(get("/notifications").header("Authorization", "Bearer " + owner))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.type == 'WAITLIST_SLOT_AVAILABLE')]").isEmpty());
        JsonNode availableSlots = body(mvc.perform(get("/doctors/" + doctorId + "/slots")
                        .param("date", LocalDate.ofInstant(startsAt, ZoneId.of("UTC")).toString())
                        .header("Authorization", "Bearer " + patient)).andExpect(status().isOk()));
        org.junit.jupiter.api.Assertions.assertFalse(availableSlots.toString().contains(startsAt.toString()));
    }

    @Test
    void expiredWaitlistOfferAdvancesToNextPatient() throws Exception {
        String admin = login("admin@example.com", "admin-password-123");
        register("waitlist-expiry-owner@example.com");
        register("waitlist-expiry-first@example.com");
        register("waitlist-expiry-second@example.com");
        register("waitlist-expiry-third@example.com");
        String owner = login("waitlist-expiry-owner@example.com", "patient-password-123");
        String first = login("waitlist-expiry-first@example.com", "patient-password-123");
        String second = login("waitlist-expiry-second@example.com", "patient-password-123");
        String third = login("waitlist-expiry-third@example.com", "patient-password-123");
        long doctorId = body(send(post("/doctors"), admin, Map.of(
                "email", "waitlist-expiry-doctor@example.com", "password", "doctor-password-123",
                "name", "Waitlist Expiry Doctor", "specialization", "General")).andExpect(status().isCreated()))
                .get("id").asLong();
        allowAllWeek(login("waitlist-expiry-doctor@example.com", "doctor-password-123"));
        Instant startsAt = LocalDate.now(ZoneId.of("UTC")).plusDays(2).atTime(10, 0)
                .atZone(ZoneId.of("UTC")).toInstant();
        long appointmentId = body(send(post("/appointments"), owner,
                Map.of("doctorId", doctorId, "startsAt", startsAt.toString())).andExpect(status().isCreated()))
                .get("id").asLong();
        long firstEntryId = body(send(post("/waitlist"), first,
                Map.of("doctorId", doctorId, "startsAt", startsAt.toString())).andExpect(status().isCreated()))
                .get("id").asLong();
        long secondEntryId = body(send(post("/waitlist"), second,
                Map.of("doctorId", doctorId, "startsAt", startsAt.toString())).andExpect(status().isCreated()))
                .get("id").asLong();
        long thirdEntryId = body(send(post("/waitlist"), third,
                Map.of("doctorId", doctorId, "startsAt", startsAt.toString())).andExpect(status().isCreated()))
                .get("id").asLong();
        send(patch("/appointments/" + appointmentId + "/status"), owner, Map.of("status", "CANCELLED"))
                .andExpect(status().isOk());

        jdbc.update("UPDATE appointment_waitlist SET offer_expires_at=? WHERE id=?",
                java.sql.Timestamp.from(Instant.now().minusSeconds(1)), firstEntryId);
        appointmentWaitlist.dispatchExpiredOffers();

        mvc.perform(get("/waitlist").header("Authorization", "Bearer " + first))
                .andExpect(status().isOk()).andExpect(jsonPath("$[0].status").value("EXPIRED"));
        mvc.perform(get("/waitlist").header("Authorization", "Bearer " + second))
                .andExpect(status().isOk()).andExpect(jsonPath("$[0].id").value(secondEntryId))
                .andExpect(jsonPath("$[0].status").value("OFFERED"))
                .andExpect(jsonPath("$[0].offerExpiresAt").isNotEmpty());
        mvc.perform(get("/notifications").header("Authorization", "Bearer " + second))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.type == 'WAITLIST_SLOT_AVAILABLE' && @.resourceId == " + secondEntryId + ")]").isNotEmpty());
        send(post("/waitlist/" + firstEntryId + "/accept"), first, Map.of()).andExpect(status().isConflict());
        send(delete("/waitlist/" + secondEntryId), second, Map.of())
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("WITHDRAWN"));
        mvc.perform(get("/waitlist").header("Authorization", "Bearer " + third))
                .andExpect(status().isOk()).andExpect(jsonPath("$[0].id").value(thirdEntryId))
                .andExpect(jsonPath("$[0].status").value("OFFERED"));
    }

    @Test
    void appointmentActivityShowsWorkflowEventsOnlyToParticipants() throws Exception {
        String admin = login("admin@example.com", "admin-password-123");
        register("activity-patient@example.com");
        register("activity-outsider@example.com");
        String patient = login("activity-patient@example.com", "patient-password-123");
        String outsider = login("activity-outsider@example.com", "patient-password-123");
        long doctorId = body(send(post("/doctors"), admin, Map.of(
                "email", "activity-doctor@example.com", "password", "doctor-password-123",
                "name", "Activity Doctor", "specialization", "General")).andExpect(status().isCreated()))
                .get("id").asLong();
        String doctor = login("activity-doctor@example.com", "doctor-password-123");
        allowAllWeek(doctor);
        Instant firstSlot = LocalDate.now(ZoneId.of("UTC")).plusDays(3).atTime(10, 0)
                .atZone(ZoneId.of("UTC")).toInstant();
        Instant movedSlot = firstSlot.plusSeconds(3600);
        Instant proposedSlot = firstSlot.plusSeconds(7200);
        long appointmentId = body(send(post("/appointments"), patient,
                Map.of("doctorId", doctorId, "startsAt", firstSlot.toString())).andExpect(status().isCreated()))
                .get("id").asLong();
        send(patch("/appointments/" + appointmentId + "/reschedule"), patient,
                Map.of("startsAt", movedSlot.toString())).andExpect(status().isOk());
        send(patch("/appointments/" + appointmentId + "/status"), doctor, Map.of("status", "CONFIRMED"))
                .andExpect(status().isOk());
        long requestId = body(send(post("/appointments/" + appointmentId + "/reschedule-requests"), patient,
                Map.of("startsAt", proposedSlot.toString())).andExpect(status().isCreated())).get("id").asLong();
        send(post("/appointments/" + appointmentId + "/reschedule-requests/" + requestId + "/decline"), doctor,
                Map.of()).andExpect(status().isOk());
        send(patch("/appointments/" + appointmentId + "/status"), patient, Map.of("status", "CANCELLED"))
                .andExpect(status().isOk());

        JsonNode timeline = body(mvc.perform(get("/appointments/" + appointmentId + "/activity")
                        .header("Authorization", "Bearer " + patient)).andExpect(status().isOk()));
        assertEquals(6, timeline.size());
        assertEquals("APPOINTMENT_BOOKED", timeline.get(0).get("action").asText());
        assertEquals("PATIENT", timeline.get(0).get("actorRole").asText());
        assertEquals("APPOINTMENT_RESCHEDULED", timeline.get(1).get("action").asText());
        assertEquals(firstSlot.toString(), timeline.get(1).get("previousStartsAt").asText());
        assertEquals(movedSlot.toString(), timeline.get(1).get("newStartsAt").asText());
        assertEquals("APPOINTMENT_CONFIRMED", timeline.get(2).get("action").asText());
        assertEquals("RESCHEDULE_REQUESTED", timeline.get(3).get("action").asText());
        assertEquals("PATIENT", timeline.get(3).get("actorRole").asText());
        assertEquals("RESCHEDULE_REQUEST_DECLINED", timeline.get(4).get("action").asText());
        assertEquals("DOCTOR", timeline.get(4).get("actorRole").asText());
        assertEquals("APPOINTMENT_CANCELLED", timeline.get(5).get("action").asText());
        mvc.perform(get("/appointments/" + appointmentId + "/activity")
                        .header("Authorization", "Bearer " + doctor)).andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(6));
        mvc.perform(get("/appointments/" + appointmentId + "/activity")
                        .header("Authorization", "Bearer " + outsider)).andExpect(status().isNotFound());
        mvc.perform(get("/appointments/" + appointmentId + "/activity")
                        .header("Authorization", "Bearer " + admin)).andExpect(status().isForbidden());
    }

    @Test
    void onlyAssignedDoctorCanMarkStartedAppointmentNoShow() throws Exception {
        String admin = login("admin@example.com", "admin-password-123");
        register("no-show-patient@example.com");
        register("no-show-outsider@example.com");
        String patient = login("no-show-patient@example.com", "patient-password-123");
        String outsider = login("no-show-outsider@example.com", "patient-password-123");
        long doctorId = body(send(post("/doctors"), admin, Map.of(
                "email", "no-show-doctor@example.com", "password", "doctor-password-123",
                "name", "No-show Doctor", "specialization", "General")).andExpect(status().isCreated()))
                .get("id").asLong();
        String doctor = login("no-show-doctor@example.com", "doctor-password-123");
        allowAllWeek(doctor);
        Instant startsAt = LocalDate.now(ZoneId.of("UTC")).plusDays(3).atTime(10, 0)
                .atZone(ZoneId.of("UTC")).toInstant();
        long appointmentId = body(send(post("/appointments"), patient,
                Map.of("doctorId", doctorId, "startsAt", startsAt.toString())).andExpect(status().isCreated()))
                .get("id").asLong();
        send(patch("/appointments/" + appointmentId + "/status"), doctor, Map.of("status", "CONFIRMED"))
                .andExpect(status().isOk());
        long requestId = body(send(post("/appointments/" + appointmentId + "/reschedule-requests"), patient,
                Map.of("startsAt", startsAt.plusSeconds(3600).toString())).andExpect(status().isCreated()))
                .get("id").asLong();
        send(patch("/appointments/" + appointmentId + "/status"), doctor, Map.of("status", "NO_SHOW"))
                .andExpect(status().isConflict());
        send(patch("/appointments/" + appointmentId + "/status"), outsider, Map.of("status", "NO_SHOW"))
                .andExpect(status().isNotFound());
        send(patch("/appointments/" + appointmentId + "/status"), patient, Map.of("status", "NO_SHOW"))
                .andExpect(status().isConflict());

        jdbc.update("UPDATE appointments SET starts_at=? WHERE id=?",
                java.sql.Timestamp.from(Instant.now().minusSeconds(60)), appointmentId);
        send(patch("/appointments/" + appointmentId + "/status"), doctor, Map.of("status", "NO_SHOW"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("NO_SHOW"));
        send(patch("/appointments/" + appointmentId + "/status"), doctor, Map.of("status", "NO_SHOW"))
                .andExpect(status().isConflict());
        mvc.perform(get("/appointments/" + appointmentId + "/reschedule-requests")
                        .header("Authorization", "Bearer " + patient))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.id == " + requestId + ")].status").value("CLOSED"));
        JsonNode timeline = body(mvc.perform(get("/appointments/" + appointmentId + "/activity")
                        .header("Authorization", "Bearer " + patient)).andExpect(status().isOk()));
        boolean noShowRecorded = false;
        for (JsonNode event : timeline) {
            if (event.get("action").asText().equals("APPOINTMENT_NO_SHOW")) {
                assertEquals("DOCTOR", event.get("actorRole").asText());
                noShowRecorded = true;
            }
        }
        org.junit.jupiter.api.Assertions.assertTrue(noShowRecorded);
        mvc.perform(get("/appointments").header("Authorization", "Bearer " + patient))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.id == " + appointmentId + ")].status").value("NO_SHOW"));
    }

    @Test
    void reschedulingNotifiesWaitlistForTheReleasedSlot() throws Exception {
        String admin = login("admin@example.com", "admin-password-123");
        register("waitlist-reschedule-owner@example.com");
        register("waitlist-reschedule-patient@example.com");
        String owner = login("waitlist-reschedule-owner@example.com", "patient-password-123");
        String patient = login("waitlist-reschedule-patient@example.com", "patient-password-123");
        long doctorId = body(send(post("/doctors"), admin, Map.of(
                "email", "waitlist-reschedule-doctor@example.com", "password", "doctor-password-123",
                "name", "Waitlist Reschedule Doctor", "specialization", "General")).andExpect(status().isCreated()))
                .get("id").asLong();
        String doctor = login("waitlist-reschedule-doctor@example.com", "doctor-password-123");
        allowAllWeek(doctor);
        LocalDate date = LocalDate.now(ZoneId.of("UTC")).plusDays(2);
        Instant oldStartsAt = date.atTime(10, 0).atZone(ZoneId.of("UTC")).toInstant();
        Instant newStartsAt = oldStartsAt.plusSeconds(3600);
        long appointmentId = body(send(post("/appointments"), owner,
                Map.of("doctorId", doctorId, "startsAt", oldStartsAt.toString())).andExpect(status().isCreated()))
                .get("id").asLong();
        long entryId = body(send(post("/waitlist"), patient,
                Map.of("doctorId", doctorId, "startsAt", oldStartsAt.toString())).andExpect(status().isCreated()))
                .get("id").asLong();
        send(patch("/appointments/" + appointmentId + "/reschedule"), owner,
                Map.of("startsAt", newStartsAt.toString())).andExpect(status().isOk());
        mvc.perform(get("/waitlist").header("Authorization", "Bearer " + patient))
                .andExpect(status().isOk()).andExpect(jsonPath("$[0].id").value(entryId))
                .andExpect(jsonPath("$[0].status").value("OFFERED"))
                .andExpect(jsonPath("$[0].offerExpiresAt").isNotEmpty());
        mvc.perform(get("/notifications").header("Authorization", "Bearer " + patient))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.type == 'WAITLIST_SLOT_AVAILABLE' && @.resourceId == " + entryId + ")]").isNotEmpty());
    }

    @Test
    void weeklyAvailabilityControlsNewBookingsAndLeavesExistingVisitsIntact() throws Exception {
        String admin = login("admin@example.com", "admin-password-123");
        register("availability-patient@example.com");
        String patient = login("availability-patient@example.com", "patient-password-123");
        long doctorId = body(send(post("/doctors"), admin,
                Map.of("email", "availability-doctor@example.com", "password", "doctor-password-123",
                        "name", "Availability Doctor", "specialization", "General"))
                .andExpect(status().isCreated())).get("id").asLong();
        String doctor = login("availability-doctor@example.com", "doctor-password-123");
        var date = java.time.LocalDate.now(java.time.ZoneOffset.UTC).plusDays(2);
        Instant slot = date.atTime(10, 0).toInstant(java.time.ZoneOffset.UTC);
        Map<String, Object> booking = Map.of("doctorId", doctorId, "startsAt", slot.toString());
        send(post("/appointments"), patient, booking).andExpect(status().isConflict());
        Map<String, Object> schedule = Map.of("windows", List.of(
                Map.of("day", date.getDayOfWeek().name(), "startMinute", 600, "endMinute", 660)));
        send(put("/doctors/me/availability"), patient, schedule).andExpect(status().isForbidden());
        send(put("/doctors/me/availability"), admin, schedule).andExpect(status().isForbidden());
        send(put("/doctors/me/availability"), doctor, schedule).andExpect(status().isOk());
        mvc.perform(get("/doctors/me/availability").header("Authorization", "Bearer " + doctor))
                .andExpect(status().isOk()).andExpect(jsonPath("$.windows[0].startMinute").value(600));
        mvc.perform(get("/doctors/" + doctorId + "/slots").param("date", date.toString())
                        .header("Authorization", "Bearer " + patient))
                .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(2));
        mvc.perform(get("/doctors/" + doctorId + "/slots").param("date", "not-a-date")
                        .header("Authorization", "Bearer " + patient)).andExpect(status().isBadRequest());
        mvc.perform(get("/doctors/" + doctorId + "/slots").param("date", "9999-12-31")
                        .header("Authorization", "Bearer " + patient)).andExpect(status().isBadRequest());
        send(post("/appointments"), patient, Map.of("doctorId", doctorId, "startsAt", slot.plusSeconds(3600).toString()))
                .andExpect(status().isConflict());
        long appointment = body(send(post("/appointments"), patient, booking).andExpect(status().isCreated()))
                .get("id").asLong();
        mvc.perform(get("/doctors/" + doctorId + "/slots").param("date", date.toString())
                        .header("Authorization", "Bearer " + patient))
                .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(1));
        send(put("/doctors/me/availability"), doctor, Map.of("windows", List.of(
                Map.of("day", date.getDayOfWeek().name(), "startMinute", 600, "endMinute", 660),
                Map.of("day", date.getDayOfWeek().name(), "startMinute", 630, "endMinute", 690))))
                .andExpect(status().isBadRequest());
        mvc.perform(get("/doctors/me/availability").header("Authorization", "Bearer " + doctor))
                .andExpect(status().isOk()).andExpect(jsonPath("$.windows.length()").value(1));
        send(put("/doctors/me/availability"), doctor, Map.of("windows", List.of(
                Map.of("day", date.getDayOfWeek().name(), "startMinute", 601, "endMinute", 660))))
                .andExpect(status().isBadRequest());
        send(put("/doctors/me/availability"), doctor, Map.of("windows", List.of(
                Map.of("day", date.getDayOfWeek().name(), "startMinute", 600))))
                .andExpect(status().isBadRequest());
        send(put("/doctors/me/availability"), doctor, Map.of("windows", List.of())).andExpect(status().isOk());
        mvc.perform(get("/appointments").header("Authorization", "Bearer " + patient))
                .andExpect(status().isOk()).andExpect(jsonPath("$[?(@.id == " + appointment + ")]").isNotEmpty());
        send(patch("/appointments/" + appointment + "/status"), patient, Map.of("status", "CANCELLED"))
                .andExpect(status().isOk());
        send(post("/appointments"), patient, booking).andExpect(status().isConflict());
        send(put("/doctors/me/availability"), doctor, schedule).andExpect(status().isOk());
        mvc.perform(get("/doctors/" + doctorId + "/slots").param("date", date.toString())
                        .header("Authorization", "Bearer " + patient))
                .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(2));
    }

    @Test
    void doctorTimezoneControlsSlotsBookingAndDaylightSavingTimeOff() throws Exception {
        String admin = login("admin@example.com", "admin-password-123");
        register("timezone-patient@example.com");
        String patient = login("timezone-patient@example.com", "patient-password-123");
        long doctorId = body(send(post("/doctors"), admin, Map.of(
                "email", "timezone-doctor@example.com", "password", "doctor-password-123",
                "name", "Timezone Doctor", "specialization", "General")).andExpect(status().isCreated()))
                .get("id").asLong();
        String doctor = login("timezone-doctor@example.com", "doctor-password-123");
        Map<String, Object> sundayHours = Map.of("timezone", "America/New_York", "windows", List.of(
                Map.of("day", "SUNDAY", "startMinute", 0, "endMinute", 240)));
        send(put("/doctors/me/availability"), doctor, sundayHours).andExpect(status().isOk())
                .andExpect(jsonPath("$.timezone").value("America/New_York"));
        send(put("/doctors/me/availability"), doctor, Map.of("timezone", "Not/A_Zone", "windows", List.of()))
                .andExpect(status().isBadRequest());
        send(put("/doctors/me/availability"), doctor, Map.of("windows", List.of()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.timezone").value("America/New_York"));
        send(put("/doctors/me/availability"), doctor, sundayHours).andExpect(status().isOk());
        mvc.perform(get("/doctors").header("Authorization", "Bearer " + patient))
                .andExpect(status().isOk()).andExpect(jsonPath("$[?(@.id == " + doctorId + ")].timezone")
                        .value(org.hamcrest.Matchers.contains("America/New_York")));

        LocalDate springForward = LocalDate.of(2030, 3, 10);
        mvc.perform(get("/doctors/" + doctorId + "/slots").param("date", springForward.toString())
                        .header("Authorization", "Bearer " + patient))
                .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(6))
                .andExpect(jsonPath("$[2]").value("2030-03-10T06:00:00Z"))
                .andExpect(jsonPath("$[3]").value("2030-03-10T06:30:00Z"))
                .andExpect(jsonPath("$[4]").value("2030-03-10T07:00:00Z"));

        LocalDate fallBack = LocalDate.of(2030, 11, 3);
        mvc.perform(get("/doctors/" + doctorId + "/slots").param("date", fallBack.toString())
                        .header("Authorization", "Bearer " + patient))
                .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(10))
                .andExpect(jsonPath("$[2]").value("2030-11-03T05:00:00Z"))
                .andExpect(jsonPath("$[3]").value("2030-11-03T05:30:00Z"))
                .andExpect(jsonPath("$[4]").value("2030-11-03T06:00:00Z"))
                .andExpect(jsonPath("$[5]").value("2030-11-03T06:30:00Z"));
        long firstFoldAppointment = body(send(post("/appointments"), patient,
                Map.of("doctorId", doctorId, "startsAt", "2030-11-03T05:00:00Z"))
                .andExpect(status().isCreated())).get("id").asLong();
        Map<String, Object> repeatedHour = Map.of("date", fallBack.toString(), "startMinute", 60, "endMinute", 90);
        mvc.perform(post("/doctors/me/time-off/preview").header("Authorization", "Bearer " + doctor)
                        .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsBytes(repeatedHour)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].id").value(firstFoldAppointment));
        confirmTimeOff(doctor, repeatedHour, List.of(ack(firstFoldAppointment,
                Instant.parse("2030-11-03T05:00:00Z"), "SCHEDULED"))).andExpect(status().isCreated());
        mvc.perform(get("/doctors/" + doctorId + "/slots").param("date", fallBack.toString())
                        .header("Authorization", "Bearer " + patient))
                .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(8))
                .andExpect(jsonPath("$[2]").value("2030-11-03T05:30:00Z"))
                .andExpect(jsonPath("$[3]").value("2030-11-03T06:30:00Z"));

        ZoneId kathmandu = ZoneId.of("Asia/Kathmandu");
        LocalDate localDate = LocalDate.now(kathmandu).plusDays(2);
        Map<String, Object> quarterHourOffsetHours = Map.of("timezone", "Asia/Kathmandu", "windows", List.of(
                Map.of("day", localDate.getDayOfWeek().name(), "startMinute", 540, "endMinute", 600)));
        send(put("/doctors/me/availability"), doctor, quarterHourOffsetHours).andExpect(status().isOk());
        mvc.perform(get("/doctors/" + doctorId + "/slots").param("date", localDate.toString())
                        .header("Authorization", "Bearer " + patient))
                .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[0]").value(localDate.atTime(9, 0).atZone(kathmandu).toInstant().toString()));
        send(post("/appointments"), patient, Map.of("doctorId", doctorId,
                "startsAt", localDate.atTime(9, 0).atZone(kathmandu).toInstant().toString()))
                .andExpect(status().isCreated());
    }

    @Test
    void scheduleChangesAndBookingAreSerialized() throws Exception {
        String admin = login("admin@example.com", "admin-password-123");
        register("schedule-race-patient@example.com");
        String patient = login("schedule-race-patient@example.com", "patient-password-123");
        long doctorId = body(send(post("/doctors"), admin,
                Map.of("email", "schedule-race-doctor@example.com", "password", "doctor-password-123",
                        "name", "Race Doctor", "specialization", "General"))
                .andExpect(status().isCreated())).get("id").asLong();
        String doctor = login("schedule-race-doctor@example.com", "doctor-password-123");
        allowAllWeek(doctor);
        Instant slot = Instant.ofEpochSecond((Instant.now().getEpochSecond() / 1800 + 2) * 1800);
        var executor = Executors.newFixedThreadPool(2);
        var start = new CountDownLatch(1);
        try {
            var booking = executor.submit(() -> {
                start.await();
                return send(post("/appointments"), patient, Map.of("doctorId", doctorId, "startsAt", slot.toString()))
                        .andReturn().getResponse().getStatus();
            });
            var close = executor.submit(() -> {
                start.await();
                return send(put("/doctors/me/availability"), doctor, Map.of("windows", List.of()))
                        .andReturn().getResponse().getStatus();
            });
            start.countDown();
            int bookingStatus = booking.get(15, TimeUnit.SECONDS);
            assertEquals(200, close.get(15, TimeUnit.SECONDS));
            org.junit.jupiter.api.Assertions.assertTrue(bookingStatus == 201 || bookingStatus == 409);
            send(post("/appointments"), patient, Map.of("doctorId", doctorId, "startsAt", slot.toString()))
                    .andExpect(status().isConflict());
            mvc.perform(get("/appointments").header("Authorization", "Bearer " + patient))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(bookingStatus == 201 ? 1 : 0));
        } finally {
            executor.shutdownNow();
        }
    }

    @Test
    void timeOffBlocksSlotsWithoutChangingExistingAppointments() throws Exception {
        String admin = login("admin@example.com", "admin-password-123");
        register("timeoff-patient@example.com");
        String patient = login("timeoff-patient@example.com", "patient-password-123");
        long doctorId = body(send(post("/doctors"), admin, Map.of(
                "email", "timeoff-doctor@example.com", "password", "doctor-password-123",
                "name", "Time Off Doctor", "specialization", "General")).andExpect(status().isCreated()))
                .get("id").asLong();
        send(post("/doctors"), admin, Map.of("email", "other-timeoff-doctor@example.com", "password",
                "doctor-password-123", "name", "Other Doctor", "specialization", "General"))
                .andExpect(status().isCreated());
        String doctor = login("timeoff-doctor@example.com", "doctor-password-123");
        String otherDoctor = login("other-timeoff-doctor@example.com", "doctor-password-123");
        allowAllWeek(doctor);
        var date = java.time.LocalDate.now(java.time.ZoneOffset.UTC).plusDays(2);
        Instant nine = date.atTime(9, 0).toInstant(java.time.ZoneOffset.UTC);
        long existing = body(send(post("/appointments"), patient, Map.of("doctorId", doctorId, "startsAt", nine.toString()))
                .andExpect(status().isCreated())).get("id").asLong();
        Map<String, Object> block = Map.of("date", date.toString(), "startMinute", 540, "endMinute", 600);
        send(post("/doctors/me/time-off/preview"), patient, block).andExpect(status().isForbidden());
        send(post("/doctors/me/time-off"), patient, Map.of("block", block, "acknowledged", List.of())).andExpect(status().isForbidden());
        send(post("/doctors/me/time-off"), admin, Map.of("block", block, "acknowledged", List.of())).andExpect(status().isForbidden());
        send(post("/doctors/me/time-off/preview"), doctor, block).andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1)).andExpect(jsonPath("$[0].id").value(existing))
                .andExpect(jsonPath("$[0].status").value("SCHEDULED"));
        confirmTimeOff(doctor, block, List.of()).andExpect(status().isConflict());
        mvc.perform(get("/notifications").header("Authorization", "Bearer " + patient))
                .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].type").value("APPOINTMENT_BOOKED"))
                .andExpect(jsonPath("$[0].resourceId").value(existing));
        long first = body(confirmTimeOff(doctor, block, List.of(ack(existing, nine, "SCHEDULED")))
                .andExpect(status().isCreated()))
                .get("id").asLong();
        mvc.perform(get("/notifications").header("Authorization", "Bearer " + patient))
                .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[0].type").value("APPOINTMENT_TIME_OFF_CONFLICT"))
                .andExpect(jsonPath("$[0].resourceId").value(existing));
        send(delete("/doctors/me/time-off/" + first), otherDoctor, Map.of()).andExpect(status().isNotFound());
        send(delete("/doctors/me/time-off/" + first), patient, Map.of()).andExpect(status().isForbidden());
        long second = body(confirmTimeOff(doctor,
                Map.of("date", date.toString(), "startMinute", 570, "endMinute", 630), List.of())
                .andExpect(status().isCreated())).get("id").asLong();
        confirmTimeOff(doctor, Map.of("date", date.toString(), "startMinute", 541, "endMinute", 600), List.of())
                .andExpect(status().isBadRequest());
        confirmTimeOff(doctor, Map.of("date", date.toString(), "startMinute", 600, "endMinute", 600), List.of())
                .andExpect(status().isBadRequest());
        confirmTimeOff(doctor, Map.of("date", "9999-12-31", "startMinute", 0, "endMinute", 1440), List.of())
                .andExpect(status().isBadRequest());
        confirmTimeOff(doctor, Map.of("startMinute", 0, "endMinute", 1440), List.of())
                .andExpect(status().isBadRequest());
        mvc.perform(get("/doctors/me/time-off").header("Authorization", "Bearer " + doctor))
                .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(2));
        mvc.perform(get("/doctors/" + doctorId + "/slots").param("date", date.toString())
                        .header("Authorization", "Bearer " + patient))
                .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(45));
        mvc.perform(get("/doctors/" + doctorId + "/slots").param("date", date.plusWeeks(1).toString())
                        .header("Authorization", "Bearer " + patient))
                .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(48));
        send(post("/appointments"), patient, Map.of("doctorId", doctorId, "startsAt", nine.plusSeconds(1800).toString()))
                .andExpect(status().isConflict());
        mvc.perform(get("/appointments").header("Authorization", "Bearer " + patient))
                .andExpect(status().isOk()).andExpect(jsonPath("$[?(@.id == " + existing + " && @.status == 'SCHEDULED')]").isNotEmpty());
        send(delete("/doctors/me/time-off/" + first), doctor, Map.of()).andExpect(status().isNoContent());
        send(post("/appointments"), patient, Map.of("doctorId", doctorId, "startsAt", nine.plusSeconds(1800).toString()))
                .andExpect(status().isConflict());
        long adjacent = body(send(post("/appointments"), patient,
                Map.of("doctorId", doctorId, "startsAt", nine.plusSeconds(5400).toString()))
                .andExpect(status().isCreated())).get("id").asLong();
        send(delete("/doctors/me/time-off/" + second), doctor, Map.of()).andExpect(status().isNoContent());
        send(delete("/doctors/me/time-off/" + second), doctor, Map.of()).andExpect(status().isNotFound());
        long reopened = body(send(post("/appointments"), patient,
                Map.of("doctorId", doctorId, "startsAt", nine.plusSeconds(1800).toString()))
                .andExpect(status().isCreated())).get("id").asLong();
        confirmTimeOff(doctor, Map.of("date", date.toString(), "startMinute", 0, "endMinute", 1440),
                List.of(ack(existing, nine, "SCHEDULED"), ack(adjacent, nine.plusSeconds(5400), "SCHEDULED"),
                        ack(reopened, nine.plusSeconds(1800), "SCHEDULED")))
                .andExpect(status().isCreated());
        mvc.perform(get("/doctors/" + doctorId + "/slots").param("date", date.toString())
                        .header("Authorization", "Bearer " + patient))
                .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(0));
        mvc.perform(get("/audit-events").param("action", "TIME_OFF_ADDED")
                        .header("Authorization", "Bearer " + admin))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].action").value("TIME_OFF_ADDED"));
        mvc.perform(get("/audit-events").param("action", "TIME_OFF_REMOVED")
                        .header("Authorization", "Bearer " + admin))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].action").value("TIME_OFF_REMOVED"));
    }

    @Test
    void timeOffAndBookingAreSerialized() throws Exception {
        String admin = login("admin@example.com", "admin-password-123");
        register("timeoff-race-patient@example.com");
        String patient = login("timeoff-race-patient@example.com", "patient-password-123");
        long doctorId = body(send(post("/doctors"), admin, Map.of(
                "email", "timeoff-race-doctor@example.com", "password", "doctor-password-123",
                "name", "Time Off Race Doctor", "specialization", "General")).andExpect(status().isCreated()))
                .get("id").asLong();
        String doctor = login("timeoff-race-doctor@example.com", "doctor-password-123");
        allowAllWeek(doctor);
        var date = java.time.LocalDate.now(java.time.ZoneOffset.UTC).plusDays(2);
        Instant slot = date.atTime(9, 0).toInstant(java.time.ZoneOffset.UTC);
        Map<String, Object> booking = Map.of("doctorId", doctorId, "startsAt", slot.toString());
        var executor = Executors.newFixedThreadPool(2);
        var start = new CountDownLatch(1);
        try {
            var book = executor.submit(() -> {
                start.await();
                return send(post("/appointments"), patient, booking).andReturn().getResponse().getStatus();
            });
            var block = executor.submit(() -> {
                start.await();
                return confirmTimeOff(doctor,
                        Map.of("date", date.toString(), "startMinute", 540, "endMinute", 570), List.of())
                        .andReturn().getResponse().getStatus();
            });
            start.countDown();
            int bookStatus = book.get(15, TimeUnit.SECONDS);
            int blockStatus = block.get(15, TimeUnit.SECONDS);
            org.junit.jupiter.api.Assertions.assertTrue(bookStatus == 201 || bookStatus == 409);
            assertEquals(bookStatus == 201 ? 409 : 201, blockStatus);
            if (bookStatus == 201) {
                JsonNode preview = body(send(post("/doctors/me/time-off/preview"), doctor,
                        Map.of("date", date.toString(), "startMinute", 540, "endMinute", 570))
                        .andExpect(status().isOk()));
                confirmTimeOff(doctor, Map.of("date", date.toString(), "startMinute", 540, "endMinute", 570),
                        List.of(ack(preview.get(0).get("id").asLong(), slot, "SCHEDULED")))
                        .andExpect(status().isCreated());
            }
            send(post("/appointments"), patient, booking).andExpect(status().isConflict());
            mvc.perform(get("/appointments").header("Authorization", "Bearer " + patient))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(bookStatus == 201 ? 1 : 0));
        } finally {
            executor.shutdownNow();
        }
    }

    @Test
    void timeOffRequiresCurrentConflictReviewAndNotifiesOnlyAffectedPatients() throws Exception {
        String admin = login("admin@example.com", "admin-password-123");
        register("conflict-patient@example.com");
        register("unaffected-patient@example.com");
        String patient = login("conflict-patient@example.com", "patient-password-123");
        String other = login("unaffected-patient@example.com", "patient-password-123");
        long doctorId = body(send(post("/doctors"), admin, Map.of(
                "email", "conflict-doctor@example.com", "password", "doctor-password-123",
                "name", "Conflict Doctor", "specialization", "General")).andExpect(status().isCreated()))
                .get("id").asLong();
        String doctor = login("conflict-doctor@example.com", "doctor-password-123");
        allowAllWeek(doctor);
        var date = java.time.LocalDate.now(java.time.ZoneOffset.UTC).plusDays(2);
        Instant start = date.atTime(9, 0).toInstant(java.time.ZoneOffset.UTC);
        long affected = body(send(post("/appointments"), patient, Map.of("doctorId", doctorId, "startsAt", start.toString()))
                .andExpect(status().isCreated())).get("id").asLong();
        long cancelled = body(send(post("/appointments"), other,
                Map.of("doctorId", doctorId, "startsAt", start.plusSeconds(1800).toString()))
                .andExpect(status().isCreated())).get("id").asLong();
        send(patch("/appointments/" + cancelled + "/status"), other, Map.of("status", "CANCELLED"))
                .andExpect(status().isOk());
        long completed = body(send(post("/appointments"), other,
                Map.of("doctorId", doctorId, "startsAt", start.plusSeconds(3600).toString()))
                .andExpect(status().isCreated())).get("id").asLong();
        send(patch("/appointments/" + completed + "/status"), doctor, Map.of("status", "CONFIRMED")).andExpect(status().isOk());
        send(patch("/appointments/" + completed + "/status"), doctor, Map.of("status", "COMPLETED")).andExpect(status().isOk());
        send(post("/appointments"), other, Map.of("doctorId", doctorId, "startsAt", start.plusSeconds(7200).toString()))
                .andExpect(status().isCreated());

        Map<String, Object> block = Map.of("date", date.toString(), "startMinute", 540, "endMinute", 660);
        send(post("/doctors/me/time-off/preview"), doctor, block).andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1)).andExpect(jsonPath("$[0].id").value(affected))
                .andExpect(jsonPath("$[0].status").value("SCHEDULED"));
        send(patch("/appointments/" + affected + "/status"), doctor, Map.of("status", "CONFIRMED"))
                .andExpect(status().isOk());
        confirmTimeOff(doctor, block, List.of(ack(affected, start, "SCHEDULED")))
                .andExpect(status().isConflict());
        mvc.perform(get("/doctors/me/time-off").header("Authorization", "Bearer " + doctor))
                .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(0));
        mvc.perform(get("/notifications").header("Authorization", "Bearer " + patient))
                .andExpect(status().isOk()).andExpect(jsonPath("$[?(@.type == 'APPOINTMENT_TIME_OFF_CONFLICT')]").isEmpty());
        confirmTimeOff(doctor, block, List.of(ack(affected, start, "CONFIRMED")))
                .andExpect(status().isCreated());
        mvc.perform(get("/notifications").header("Authorization", "Bearer " + patient))
                .andExpect(status().isOk()).andExpect(jsonPath("$[?(@.type == 'APPOINTMENT_TIME_OFF_CONFLICT' && @.resourceId == "
                        + affected + ")]").isNotEmpty());
        mvc.perform(get("/notifications").header("Authorization", "Bearer " + other))
                .andExpect(status().isOk()).andExpect(jsonPath("$[?(@.type == 'APPOINTMENT_TIME_OFF_CONFLICT')]").isEmpty());
        mvc.perform(get("/appointments").header("Authorization", "Bearer " + patient))
                .andExpect(status().isOk()).andExpect(jsonPath("$[?(@.id == " + affected + " && @.status == 'CONFIRMED')]").isNotEmpty());
    }

    @Test
    void patientReschedulesOnlyOwnedScheduledAppointmentsAndNotifiesDoctor() throws Exception {
        String admin = login("admin@example.com", "admin-password-123");
        register("reschedule-patient@example.com");
        register("reschedule-other@example.com");
        String patient = login("reschedule-patient@example.com", "patient-password-123");
        String other = login("reschedule-other@example.com", "patient-password-123");
        long doctorId = body(send(post("/doctors"), admin, Map.of(
                "email", "reschedule-doctor@example.com", "password", "doctor-password-123",
                "name", "Reschedule Doctor", "specialization", "General")).andExpect(status().isCreated()))
                .get("id").asLong();
        String doctor = login("reschedule-doctor@example.com", "doctor-password-123");
        allowAllWeek(doctor);
        var date = java.time.LocalDate.now(java.time.ZoneOffset.UTC).plusDays(2);
        Instant original = date.atTime(9, 0).toInstant(java.time.ZoneOffset.UTC);
        Instant target = original.plusSeconds(1800);
        Instant occupied = original.plusSeconds(3600);
        long appointment = body(send(post("/appointments"), patient,
                Map.of("doctorId", doctorId, "startsAt", original.toString())).andExpect(status().isCreated()))
                .get("id").asLong();
        send(post("/appointments"), other, Map.of("doctorId", doctorId, "startsAt", occupied.toString()))
                .andExpect(status().isCreated());
        String path = "/appointments/" + appointment + "/reschedule";
        send(patch(path), other, Map.of("startsAt", target.toString())).andExpect(status().isNotFound());
        send(patch(path), doctor, Map.of("startsAt", target.toString())).andExpect(status().isForbidden());
        send(patch(path), admin, Map.of("startsAt", target.toString())).andExpect(status().isForbidden());
        send(patch(path), patient, Map.of()).andExpect(status().isBadRequest());
        send(patch(path), patient, Map.of("startsAt", target.plusSeconds(1).toString())).andExpect(status().isBadRequest());
        send(patch(path), patient, Map.of("startsAt", "2000-01-01T00:00:00Z")).andExpect(status().isBadRequest());
        send(patch(path), patient, Map.of("startsAt", occupied.toString())).andExpect(status().isConflict());
        confirmTimeOff(doctor, Map.of("date", date.toString(), "startMinute", 660, "endMinute", 690), List.of())
                .andExpect(status().isCreated());
        send(patch(path), patient, Map.of("startsAt", original.plusSeconds(7200).toString())).andExpect(status().isConflict());
        send(put("/doctors/me/availability"), doctor, Map.of("windows", List.of())).andExpect(status().isOk());
        send(patch(path), patient, Map.of("startsAt", target.toString())).andExpect(status().isConflict());
        allowAllWeek(doctor);
        mvc.perform(get("/appointments").header("Authorization", "Bearer " + patient))
                .andExpect(status().isOk()).andExpect(jsonPath("$[0].startsAt").value(original.toString()));
        mvc.perform(get("/notifications").header("Authorization", "Bearer " + doctor))
                .andExpect(status().isOk()).andExpect(jsonPath("$[?(@.type == 'APPOINTMENT_RESCHEDULED')]").isEmpty());
        send(patch(path), patient, Map.of("startsAt", target.toString())).andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(appointment)).andExpect(jsonPath("$.doctorId").value(doctorId))
                .andExpect(jsonPath("$.startsAt").value(target.toString())).andExpect(jsonPath("$.status").value("SCHEDULED"));
        mvc.perform(get("/notifications").header("Authorization", "Bearer " + doctor))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.type == 'APPOINTMENT_RESCHEDULED' && @.resourceId == " + appointment + ")]").isNotEmpty());
        mvc.perform(get("/notifications").header("Authorization", "Bearer " + patient))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.type == 'APPOINTMENT_RESCHEDULED' && @.resourceId == " + appointment + ")]").isNotEmpty());
        mvc.perform(get("/audit-events").param("action", "APPOINTMENT_RESCHEDULED")
                        .param("resourceId", String.valueOf(appointment))
                        .header("Authorization", "Bearer " + admin))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].action").value("APPOINTMENT_RESCHEDULED"));
        send(post("/appointments"), other, Map.of("doctorId", doctorId, "startsAt", original.toString()))
                .andExpect(status().isCreated());
        send(patch("/appointments/" + appointment + "/status"), doctor, Map.of("status", "CONFIRMED"))
                .andExpect(status().isOk());
        send(patch(path), patient, Map.of("startsAt", target.plusSeconds(7200).toString())).andExpect(status().isConflict());
        send(patch("/appointments/" + appointment + "/status"), doctor, Map.of("status", "COMPLETED"))
                .andExpect(status().isOk());
        send(patch(path), patient, Map.of("startsAt", target.plusSeconds(7200).toString())).andExpect(status().isConflict());
        long cancelled = body(send(post("/appointments"), patient,
                Map.of("doctorId", doctorId, "startsAt", target.plusSeconds(7200).toString()))
                .andExpect(status().isCreated())).get("id").asLong();
        send(patch("/appointments/" + cancelled + "/status"), patient, Map.of("status", "CANCELLED"))
                .andExpect(status().isOk());
        send(patch("/appointments/" + cancelled + "/reschedule"), patient,
                Map.of("startsAt", target.plusSeconds(9000).toString())).andExpect(status().isConflict());
    }

    @Test
    void reschedulingAndBookingTheSameSlotAreSerialized() throws Exception {
        String admin = login("admin@example.com", "admin-password-123");
        register("move-race-patient@example.com");
        register("move-race-other@example.com");
        String patient = login("move-race-patient@example.com", "patient-password-123");
        String other = login("move-race-other@example.com", "patient-password-123");
        long doctorId = body(send(post("/doctors"), admin, Map.of(
                "email", "move-race-doctor@example.com", "password", "doctor-password-123",
                "name", "Move Race Doctor", "specialization", "General")).andExpect(status().isCreated()))
                .get("id").asLong();
        String doctor = login("move-race-doctor@example.com", "doctor-password-123");
        allowAllWeek(doctor);
        Instant original = Instant.ofEpochSecond((Instant.now().getEpochSecond() / 1800 + 2) * 1800);
        Instant target = original.plusSeconds(1800);
        long appointment = body(send(post("/appointments"), patient,
                Map.of("doctorId", doctorId, "startsAt", original.toString())).andExpect(status().isCreated()))
                .get("id").asLong();
        var executor = Executors.newFixedThreadPool(2);
        var start = new CountDownLatch(1);
        try {
            var move = executor.submit(() -> {
                start.await();
                return send(patch("/appointments/" + appointment + "/reschedule"), patient,
                        Map.of("startsAt", target.toString())).andReturn().getResponse().getStatus();
            });
            var book = executor.submit(() -> {
                start.await();
                return send(post("/appointments"), other, Map.of("doctorId", doctorId, "startsAt", target.toString()))
                        .andReturn().getResponse().getStatus();
            });
            start.countDown();
            int moveStatus = move.get(15, TimeUnit.SECONDS);
            int bookStatus = book.get(15, TimeUnit.SECONDS);
            org.junit.jupiter.api.Assertions.assertTrue(moveStatus == 200 || moveStatus == 409);
            assertEquals(moveStatus == 200 ? 409 : 201, bookStatus);
            mvc.perform(get("/appointments").header("Authorization", "Bearer " + patient))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$[0].startsAt").value((moveStatus == 200 ? target : original).toString()));
        } finally {
            executor.shutdownNow();
        }
    }

    @Test
    void movedConflictRequiresAnotherTimeOffReview() throws Exception {
        String admin = login("admin@example.com", "admin-password-123");
        register("move-conflict-patient@example.com");
        String patient = login("move-conflict-patient@example.com", "patient-password-123");
        long doctorId = body(send(post("/doctors"), admin, Map.of(
                "email", "move-conflict-doctor@example.com", "password", "doctor-password-123",
                "name", "Move Conflict Doctor", "specialization", "General")).andExpect(status().isCreated()))
                .get("id").asLong();
        String doctor = login("move-conflict-doctor@example.com", "doctor-password-123");
        allowAllWeek(doctor);
        var date = java.time.LocalDate.now(java.time.ZoneOffset.UTC).plusDays(2);
        Instant original = date.atTime(9, 0).toInstant(java.time.ZoneOffset.UTC);
        Instant target = original.plusSeconds(1800);
        long appointment = body(send(post("/appointments"), patient,
                Map.of("doctorId", doctorId, "startsAt", original.toString())).andExpect(status().isCreated()))
                .get("id").asLong();
        Map<String, Object> block = Map.of("date", date.toString(), "startMinute", 540, "endMinute", 600);
        send(post("/doctors/me/time-off/preview"), doctor, block).andExpect(status().isOk())
                .andExpect(jsonPath("$[0].startsAt").value(original.toString()));
        send(patch("/appointments/" + appointment + "/reschedule"), patient, Map.of("startsAt", target.toString()))
                .andExpect(status().isOk());
        confirmTimeOff(doctor, block, List.of(ack(appointment, original, "SCHEDULED"))).andExpect(status().isConflict());
        confirmTimeOff(doctor, block, List.of(ack(appointment, target, "SCHEDULED"))).andExpect(status().isCreated());
    }

    @Test
    void reschedulingHistoryIsOrderedAndAvailableOnlyToParticipants() throws Exception {
        String admin = login("admin@example.com", "admin-password-123");
        register("history-patient@example.com");
        register("history-other@example.com");
        String patient = login("history-patient@example.com", "patient-password-123");
        String other = login("history-other@example.com", "patient-password-123");
        long patientId = users.findByEmail("history-patient@example.com").orElseThrow().getId();
        long doctorId = body(send(post("/doctors"), admin, Map.of(
                "email", "history-doctor@example.com", "password", "doctor-password-123",
                "name", "History Doctor", "specialization", "General")).andExpect(status().isCreated()))
                .get("id").asLong();
        send(post("/doctors"), admin, Map.of("email", "history-other-doctor@example.com", "password",
                "doctor-password-123", "name", "Other Doctor", "specialization", "General"))
                .andExpect(status().isCreated());
        String doctor = login("history-doctor@example.com", "doctor-password-123");
        String otherDoctor = login("history-other-doctor@example.com", "doctor-password-123");
        allowAllWeek(doctor);
        Instant original = Instant.ofEpochSecond((Instant.now().getEpochSecond() / 1800 + 2) * 1800);
        Instant first = original.plusSeconds(1800);
        Instant second = first.plusSeconds(1800);
        long appointment = body(send(post("/appointments"), patient,
                Map.of("doctorId", doctorId, "startsAt", original.toString())).andExpect(status().isCreated()))
                .get("id").asLong();
        String historyPath = "/appointments/" + appointment + "/reschedule-history";
        mvc.perform(get(historyPath).header("Authorization", "Bearer " + patient))
                .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(0));
        mvc.perform(get(historyPath)).andExpect(status().isUnauthorized());
        mvc.perform(get(historyPath).header("Authorization", "Bearer " + other)).andExpect(status().isNotFound());
        mvc.perform(get(historyPath).header("Authorization", "Bearer " + otherDoctor)).andExpect(status().isNotFound());
        mvc.perform(get(historyPath).header("Authorization", "Bearer " + admin)).andExpect(status().isForbidden());
        mvc.perform(get("/appointments/999999999/reschedule-history").header("Authorization", "Bearer " + patient))
                .andExpect(status().isNotFound());
        send(patch("/appointments/" + appointment + "/reschedule"), patient, Map.of("startsAt", original.toString()))
                .andExpect(status().isConflict());
        mvc.perform(get(historyPath).header("Authorization", "Bearer " + doctor))
                .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(0));
        send(patch("/appointments/" + appointment + "/reschedule"), patient, Map.of("startsAt", first.toString()))
                .andExpect(status().isOk());
        send(patch("/appointments/" + appointment + "/reschedule"), patient, Map.of("startsAt", second.toString()))
                .andExpect(status().isOk());
        for (String token : List.of(patient, doctor)) {
            mvc.perform(get(historyPath).header("Authorization", "Bearer " + token))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(2))
                    .andExpect(jsonPath("$[0].actorId").value(patientId))
                    .andExpect(jsonPath("$[0].actorRole").value("PATIENT"))
                    .andExpect(jsonPath("$[0].previousStartsAt").value(first.toString()))
                    .andExpect(jsonPath("$[0].newStartsAt").value(second.toString()))
                    .andExpect(jsonPath("$[0].changedAt").isNotEmpty())
                    .andExpect(jsonPath("$[1].previousStartsAt").value(original.toString()))
                    .andExpect(jsonPath("$[1].newStartsAt").value(first.toString()));
        }
        send(patch("/appointments/" + appointment + "/status"), patient, Map.of("status", "CANCELLED"))
                .andExpect(status().isOk());
        mvc.perform(get(historyPath).header("Authorization", "Bearer " + doctor))
                .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(2));
    }

    @Test
    void rescheduleHistoryAndAppointmentRollBackIfNotificationFails() throws Exception {
        String admin = login("admin@example.com", "admin-password-123");
        register("history-rollback@example.com");
        String patient = login("history-rollback@example.com", "patient-password-123");
        long doctorId = body(send(post("/doctors"), admin, Map.of(
                "email", "history-rollback-doctor@example.com", "password", "doctor-password-123",
                "name", "Rollback Doctor", "specialization", "General")).andExpect(status().isCreated()))
                .get("id").asLong();
        allowAllWeek(login("history-rollback-doctor@example.com", "doctor-password-123"));
        Instant original = Instant.ofEpochSecond((Instant.now().getEpochSecond() / 1800 + 2) * 1800);
        Instant target = original.plusSeconds(1800);
        long appointment = body(send(post("/appointments"), patient,
                Map.of("doctorId", doctorId, "startsAt", original.toString())).andExpect(status().isCreated()))
                .get("id").asLong();
        jdbc.execute("ALTER TABLE notifications ADD CONSTRAINT test_reject_reschedule CHECK " +
                "(type <> 'APPOINTMENT_RESCHEDULED' OR resource_id <> " + appointment + ")");
        try {
            Long patientId = users.findByEmail("history-rollback@example.com").orElseThrow().getId();
            var failure = assertThrows(DataAccessException.class,
                    () -> appointmentService.reschedule(appointment, patientId, target));
            SQLException databaseError = assertInstanceOf(SQLException.class, NestedExceptionUtils.getMostSpecificCause(failure));
            org.junit.jupiter.api.Assertions.assertTrue(databaseError.getErrorCode() == 23513 || databaseError.getErrorCode() == 3819);
        } finally {
            jdbc.execute("ALTER TABLE notifications DROP CONSTRAINT test_reject_reschedule");
        }
        mvc.perform(get("/appointments").header("Authorization", "Bearer " + patient))
                .andExpect(status().isOk()).andExpect(jsonPath("$[0].startsAt").value(original.toString()));
        mvc.perform(get("/appointments/" + appointment + "/reschedule-history").header("Authorization", "Bearer " + patient))
                .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(0));
        mvc.perform(get("/audit-events").param("action", "APPOINTMENT_RESCHEDULED")
                        .param("resourceId", String.valueOf(appointment))
                        .header("Authorization", "Bearer " + admin))
                .andExpect(status().isOk()).andExpect(jsonPath("$.content.length()").value(0));
        mvc.perform(get("/audit-events").param("action", "APPOINTMENT_RESCHEDULE_HISTORY_READ")
                        .param("resourceId", String.valueOf(appointment))
                        .header("Authorization", "Bearer " + admin))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].action").value("APPOINTMENT_RESCHEDULE_HISTORY_READ"));
    }

    @Test
    void confirmedVisitRequestRequiresDoctorApprovalAndRetainsClinicalDetails() throws Exception {
        String admin = login("admin@example.com", "admin-password-123");
        register("request-patient@example.com");
        register("request-other@example.com");
        String patient = login("request-patient@example.com", "patient-password-123");
        String other = login("request-other@example.com", "patient-password-123");
        long doctorId = body(send(post("/doctors"), admin, Map.of(
                "email", "request-doctor@example.com", "password", "doctor-password-123",
                "name", "Request Doctor", "specialization", "General")).andExpect(status().isCreated()))
                .get("id").asLong();
        send(post("/doctors"), admin, Map.of("email", "request-other-doctor@example.com", "password",
                "doctor-password-123", "name", "Other Request Doctor", "specialization", "General"))
                .andExpect(status().isCreated());
        String doctor = login("request-doctor@example.com", "doctor-password-123");
        String otherDoctor = login("request-other-doctor@example.com", "doctor-password-123");
        long doctorUserId = users.findByEmail("request-doctor@example.com").orElseThrow().getId();
        allowAllWeek(doctor);
        Instant original = Instant.ofEpochSecond((Instant.now().getEpochSecond() / 1800 + 2) * 1800);
        Instant target = original.plusSeconds(1800);
        long appointment = body(send(post("/appointments"), patient,
                Map.of("doctorId", doctorId, "startsAt", original.toString())).andExpect(status().isCreated()))
                .get("id").asLong();
        String requestsPath = "/appointments/" + appointment + "/reschedule-requests";
        send(post(requestsPath), patient, Map.of("startsAt", target.toString())).andExpect(status().isConflict());
        send(patch("/appointments/" + appointment + "/status"), doctor, Map.of("status", "CONFIRMED"))
                .andExpect(status().isOk());
        send(post("/appointments/" + appointment + "/notes"), doctor, Map.of("content", "Synthetic pre-visit note"))
                .andExpect(status().isCreated());
        send(post("/appointments/" + appointment + "/prescriptions"), doctor,
                Map.of("medication", "Demo", "dosage", "Demo", "instructions", "Synthetic"))
                .andExpect(status().isCreated());
        send(post(requestsPath), other, Map.of("startsAt", target.toString())).andExpect(status().isNotFound());
        send(post(requestsPath), doctor, Map.of("startsAt", target.toString())).andExpect(status().isForbidden());
        send(post(requestsPath), patient, Map.of()).andExpect(status().isBadRequest());
        send(post(requestsPath), patient, Map.of("startsAt", "2000-01-01T00:00:00Z")).andExpect(status().isBadRequest());
        send(post(requestsPath), patient, Map.of("startsAt", target.plusSeconds(1).toString())).andExpect(status().isBadRequest());
        send(post(requestsPath), patient, Map.of("startsAt", original.toString())).andExpect(status().isConflict());
        long requestId = body(send(post(requestsPath), patient, Map.of("startsAt", target.toString()))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.status").value("PENDING"))
                .andExpect(jsonPath("$.resolvedAt").isEmpty())).get("id").asLong();
        send(post(requestsPath), patient, Map.of("startsAt", target.plusSeconds(1800).toString()))
                .andExpect(status().isConflict());
        mvc.perform(get("/appointments").header("Authorization", "Bearer " + patient))
                .andExpect(status().isOk()).andExpect(jsonPath("$[0].startsAt").value(original.toString()));
        mvc.perform(get("/notifications").header("Authorization", "Bearer " + doctor))
                .andExpect(status().isOk()).andExpect(jsonPath("$[?(@.type == 'RESCHEDULE_REQUESTED' && @.resourceId == "
                        + appointment + ")]").isNotEmpty());
        mvc.perform(get(requestsPath).header("Authorization", "Bearer " + patient))
                .andExpect(status().isOk()).andExpect(jsonPath("$[0].proposedStartsAt").value(target.toString()));
        mvc.perform(get(requestsPath).header("Authorization", "Bearer " + doctor))
                .andExpect(status().isOk()).andExpect(jsonPath("$[0].status").value("PENDING"));
        mvc.perform(get(requestsPath).header("Authorization", "Bearer " + other)).andExpect(status().isNotFound());
        mvc.perform(get(requestsPath).header("Authorization", "Bearer " + otherDoctor)).andExpect(status().isNotFound());
        mvc.perform(get(requestsPath).header("Authorization", "Bearer " + admin)).andExpect(status().isForbidden());
        String accept = requestsPath + "/" + requestId + "/accept";
        send(post(accept), patient, Map.of()).andExpect(status().isForbidden());
        send(post(accept), otherDoctor, Map.of()).andExpect(status().isNotFound());
        send(post(requestsPath + "/" + requestId + "/withdraw"), other, Map.of()).andExpect(status().isNotFound());
        send(post(accept), doctor, Map.of()).andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ACCEPTED")).andExpect(jsonPath("$.resolvedAt").isNotEmpty());
        send(post(accept), doctor, Map.of()).andExpect(status().isConflict());
        mvc.perform(get("/appointments").header("Authorization", "Bearer " + patient))
                .andExpect(status().isOk()).andExpect(jsonPath("$[0].startsAt").value(target.toString()))
                .andExpect(jsonPath("$[0].status").value("CONFIRMED"));
        mvc.perform(get("/appointments/" + appointment + "/reschedule-history").header("Authorization", "Bearer " + patient))
                .andExpect(status().isOk()).andExpect(jsonPath("$[0].actorId").value(doctorUserId))
                .andExpect(jsonPath("$[0].actorRole").value("DOCTOR"))
                .andExpect(jsonPath("$[0].previousStartsAt").value(original.toString()))
                .andExpect(jsonPath("$[0].newStartsAt").value(target.toString()));
        mvc.perform(get("/appointments/" + appointment + "/notes").header("Authorization", "Bearer " + patient))
                .andExpect(status().isOk()).andExpect(jsonPath("$[0].content").value("Synthetic pre-visit note"));
        mvc.perform(get("/appointments/" + appointment + "/prescriptions").header("Authorization", "Bearer " + patient))
                .andExpect(status().isOk()).andExpect(jsonPath("$[0].medication").value("Demo"));
        mvc.perform(get("/notifications").header("Authorization", "Bearer " + patient))
                .andExpect(status().isOk()).andExpect(jsonPath("$[?(@.type == 'RESCHEDULE_REQUEST_ACCEPTED' && @.resourceId == "
                        + appointment + ")]").isNotEmpty());
        send(post("/appointments"), other, Map.of("doctorId", doctorId, "startsAt", original.toString()))
                .andExpect(status().isCreated());
    }

    @Test
    void unavailableRequestsRemainPendingAndCanBeWithdrawnDeclinedOrClosed() throws Exception {
        String admin = login("admin@example.com", "admin-password-123");
        register("request-state-patient@example.com");
        register("request-state-other@example.com");
        String patient = login("request-state-patient@example.com", "patient-password-123");
        String other = login("request-state-other@example.com", "patient-password-123");
        long doctorId = body(send(post("/doctors"), admin, Map.of(
                "email", "request-state-doctor@example.com", "password", "doctor-password-123",
                "name", "Request State Doctor", "specialization", "General")).andExpect(status().isCreated()))
                .get("id").asLong();
        String doctor = login("request-state-doctor@example.com", "doctor-password-123");
        allowAllWeek(doctor);
        var date = java.time.LocalDate.now(java.time.ZoneOffset.UTC).plusDays(2);
        Instant original = date.atTime(9, 0).toInstant(java.time.ZoneOffset.UTC);
        Instant target = original.plusSeconds(1800);
        long appointment = body(send(post("/appointments"), patient,
                Map.of("doctorId", doctorId, "startsAt", original.toString())).andExpect(status().isCreated()))
                .get("id").asLong();
        send(patch("/appointments/" + appointment + "/status"), doctor, Map.of("status", "CONFIRMED"))
                .andExpect(status().isOk());
        String path = "/appointments/" + appointment + "/reschedule-requests";
        long first = body(send(post(path), patient, Map.of("startsAt", target.toString()))
                .andExpect(status().isCreated())).get("id").asLong();
        send(post("/appointments"), other, Map.of("doctorId", doctorId, "startsAt", target.toString()))
                .andExpect(status().isCreated());
        send(post(path + "/" + first + "/accept"), doctor, Map.of()).andExpect(status().isConflict());
        mvc.perform(get(path).header("Authorization", "Bearer " + patient))
                .andExpect(status().isOk()).andExpect(jsonPath("$[0].status").value("PENDING"));
        mvc.perform(get("/appointments").header("Authorization", "Bearer " + patient))
                .andExpect(status().isOk()).andExpect(jsonPath("$[0].startsAt").value(original.toString()));
        send(post(path + "/" + first + "/withdraw"), patient, Map.of())
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("WITHDRAWN"));
        mvc.perform(get("/notifications").header("Authorization", "Bearer " + doctor))
                .andExpect(status().isOk()).andExpect(jsonPath("$[?(@.type == 'RESCHEDULE_REQUEST_WITHDRAWN')]").isNotEmpty());
        long second = body(send(post(path), patient, Map.of("startsAt", original.plusSeconds(3600).toString()))
                .andExpect(status().isCreated())).get("id").asLong();
        send(post(path + "/" + second + "/decline"), doctor, Map.of())
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("DECLINED"));
        mvc.perform(get("/notifications").header("Authorization", "Bearer " + patient))
                .andExpect(status().isOk()).andExpect(jsonPath("$[?(@.type == 'RESCHEDULE_REQUEST_DECLINED')]").isNotEmpty());
        long expired = body(send(post(path), patient, Map.of("startsAt", original.plusSeconds(5400).toString()))
                .andExpect(status().isCreated())).get("id").asLong();
        jdbc.update("UPDATE appointment_reschedule_requests SET proposed_starts_at = ? WHERE id = ?",
                java.sql.Timestamp.from(Instant.parse("2000-01-01T00:00:00Z")), expired);
        send(post(path + "/" + expired + "/accept"), doctor, Map.of()).andExpect(status().isConflict());
        mvc.perform(get(path).header("Authorization", "Bearer " + patient))
                .andExpect(status().isOk()).andExpect(jsonPath("$[0].status").value("PENDING"));
        send(post(path + "/" + expired + "/withdraw"), patient, Map.of()).andExpect(status().isOk());
        long third = body(send(post(path), patient, Map.of("startsAt", original.plusSeconds(7200).toString()))
                .andExpect(status().isCreated())).get("id").asLong();
        send(put("/doctors/me/availability"), doctor, Map.of("windows", List.of())).andExpect(status().isOk());
        send(post(path + "/" + third + "/accept"), doctor, Map.of()).andExpect(status().isConflict());
        allowAllWeek(doctor);
        confirmTimeOff(doctor, Map.of("date", date.toString(), "startMinute", 660, "endMinute", 690), List.of())
                .andExpect(status().isCreated());
        send(post(path + "/" + third + "/accept"), doctor, Map.of()).andExpect(status().isConflict());
        mvc.perform(get(path).header("Authorization", "Bearer " + patient))
                .andExpect(status().isOk()).andExpect(jsonPath("$[0].status").value("PENDING"));
        send(patch("/appointments/" + appointment + "/status"), patient, Map.of("status", "CANCELLED"))
                .andExpect(status().isOk());
        mvc.perform(get(path).header("Authorization", "Bearer " + doctor))
                .andExpect(status().isOk()).andExpect(jsonPath("$[0].status").value("CLOSED"))
                .andExpect(jsonPath("$[0].resolvedAt").isNotEmpty());
        send(post(path + "/" + third + "/accept"), doctor, Map.of()).andExpect(status().isConflict());
        long completed = body(send(post("/appointments"), patient,
                Map.of("doctorId", doctorId, "startsAt", original.plusSeconds(10800).toString()))
                .andExpect(status().isCreated())).get("id").asLong();
        send(patch("/appointments/" + completed + "/status"), doctor, Map.of("status", "CONFIRMED"))
                .andExpect(status().isOk());
        String completedPath = "/appointments/" + completed + "/reschedule-requests";
        send(post(completedPath), patient, Map.of("startsAt", original.plusSeconds(12600).toString()))
                .andExpect(status().isCreated());
        send(patch("/appointments/" + completed + "/status"), doctor, Map.of("status", "COMPLETED"))
                .andExpect(status().isOk());
        mvc.perform(get(completedPath).header("Authorization", "Bearer " + patient))
                .andExpect(status().isOk()).andExpect(jsonPath("$[0].status").value("CLOSED"));
    }

    @Test
    void concurrentRequestsAndCompetingBookingsAreSerialized() throws Exception {
        String admin = login("admin@example.com", "admin-password-123");
        register("request-race-patient@example.com");
        register("request-race-other@example.com");
        String patient = login("request-race-patient@example.com", "patient-password-123");
        String other = login("request-race-other@example.com", "patient-password-123");
        long doctorId = body(send(post("/doctors"), admin, Map.of(
                "email", "request-race-doctor@example.com", "password", "doctor-password-123",
                "name", "Request Race Doctor", "specialization", "General")).andExpect(status().isCreated()))
                .get("id").asLong();
        String doctor = login("request-race-doctor@example.com", "doctor-password-123");
        allowAllWeek(doctor);
        Instant original = Instant.ofEpochSecond((Instant.now().getEpochSecond() / 1800 + 2) * 1800);
        Instant target = original.plusSeconds(1800);
        long appointment = body(send(post("/appointments"), patient,
                Map.of("doctorId", doctorId, "startsAt", original.toString())).andExpect(status().isCreated()))
                .get("id").asLong();
        send(patch("/appointments/" + appointment + "/status"), doctor, Map.of("status", "CONFIRMED"))
                .andExpect(status().isOk());
        String path = "/appointments/" + appointment + "/reschedule-requests";
        var executor = Executors.newFixedThreadPool(2);
        try {
            var start = new CountDownLatch(1);
            var first = executor.submit(() -> {
                start.await();
                return send(post(path), patient, Map.of("startsAt", target.toString())).andReturn().getResponse().getStatus();
            });
            var second = executor.submit(() -> {
                start.await();
                return send(post(path), patient, Map.of("startsAt", target.toString())).andReturn().getResponse().getStatus();
            });
            start.countDown();
            assertEquals(List.of(201, 409),
                    java.util.stream.Stream.of(first.get(15, TimeUnit.SECONDS), second.get(15, TimeUnit.SECONDS)).sorted().toList());
            JsonNode requests = body(mvc.perform(get(path).header("Authorization", "Bearer " + patient)).andExpect(status().isOk()));
            assertEquals(1, requests.size());
            long request = requests.get(0).get("id").asLong();
            var race = new CountDownLatch(1);
            var accept = executor.submit(() -> {
                race.await();
                return send(post(path + "/" + request + "/accept"), doctor, Map.of()).andReturn().getResponse().getStatus();
            });
            var book = executor.submit(() -> {
                race.await();
                return send(post("/appointments"), other, Map.of("doctorId", doctorId, "startsAt", target.toString()))
                        .andReturn().getResponse().getStatus();
            });
            race.countDown();
            int acceptStatus = accept.get(15, TimeUnit.SECONDS);
            int bookingStatus = book.get(15, TimeUnit.SECONDS);
            org.junit.jupiter.api.Assertions.assertTrue(acceptStatus == 200 || acceptStatus == 409);
            assertEquals(acceptStatus == 200 ? 409 : 201, bookingStatus);
            mvc.perform(get(path).header("Authorization", "Bearer " + patient))
                    .andExpect(status().isOk()).andExpect(jsonPath("$[0].status").value(acceptStatus == 200 ? "ACCEPTED" : "PENDING"));
            mvc.perform(get("/appointments").header("Authorization", "Bearer " + patient))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$[0].startsAt").value((acceptStatus == 200 ? target : original).toString()));
        } finally {
            executor.shutdownNow();
        }
    }

    @Test
    void approvingARequestAndAddingTimeOffAreSerialized() throws Exception {
        String admin = login("admin@example.com", "admin-password-123");
        register("request-timeoff-patient@example.com");
        String patient = login("request-timeoff-patient@example.com", "patient-password-123");
        long doctorId = body(send(post("/doctors"), admin, Map.of(
                "email", "request-timeoff-doctor@example.com", "password", "doctor-password-123",
                "name", "Request Time Off Doctor", "specialization", "General")).andExpect(status().isCreated()))
                .get("id").asLong();
        String doctor = login("request-timeoff-doctor@example.com", "doctor-password-123");
        allowAllWeek(doctor);
        var date = java.time.LocalDate.now(java.time.ZoneOffset.UTC).plusDays(2);
        Instant original = date.atTime(9, 0).toInstant(java.time.ZoneOffset.UTC);
        Instant target = original.plusSeconds(3600);
        long appointment = body(send(post("/appointments"), patient,
                Map.of("doctorId", doctorId, "startsAt", original.toString())).andExpect(status().isCreated()))
                .get("id").asLong();
        send(patch("/appointments/" + appointment + "/status"), doctor, Map.of("status", "CONFIRMED"))
                .andExpect(status().isOk());
        String path = "/appointments/" + appointment + "/reschedule-requests";
        long request = body(send(post(path), patient, Map.of("startsAt", target.toString()))
                .andExpect(status().isCreated())).get("id").asLong();
        Map<String, Object> block = Map.of("date", date.toString(), "startMinute", 600, "endMinute", 630);
        var executor = Executors.newFixedThreadPool(2);
        var start = new CountDownLatch(1);
        try {
            var accept = executor.submit(() -> {
                start.await();
                return send(post(path + "/" + request + "/accept"), doctor, Map.of()).andReturn().getResponse().getStatus();
            });
            var timeOff = executor.submit(() -> {
                start.await();
                return confirmTimeOff(doctor, block, List.of()).andReturn().getResponse().getStatus();
            });
            start.countDown();
            int acceptStatus = accept.get(15, TimeUnit.SECONDS);
            int timeOffStatus = timeOff.get(15, TimeUnit.SECONDS);
            org.junit.jupiter.api.Assertions.assertTrue(acceptStatus == 200 || acceptStatus == 409);
            assertEquals(acceptStatus == 200 ? 409 : 201, timeOffStatus);
            mvc.perform(get(path).header("Authorization", "Bearer " + patient))
                    .andExpect(status().isOk()).andExpect(jsonPath("$[0].status").value(acceptStatus == 200 ? "ACCEPTED" : "PENDING"));
        } finally {
            executor.shutdownNow();
        }
    }

    @Test
    void creatingARequestAndCancellingTheAppointmentAreSerialized() throws Exception {
        String admin = login("admin@example.com", "admin-password-123");
        register("request-cancel-race@example.com");
        String patient = login("request-cancel-race@example.com", "patient-password-123");
        long doctorId = body(send(post("/doctors"), admin, Map.of(
                "email", "request-cancel-doctor@example.com", "password", "doctor-password-123",
                "name", "Request Cancel Doctor", "specialization", "General")).andExpect(status().isCreated()))
                .get("id").asLong();
        String doctor = login("request-cancel-doctor@example.com", "doctor-password-123");
        allowAllWeek(doctor);
        Instant original = Instant.ofEpochSecond((Instant.now().getEpochSecond() / 1800 + 2) * 1800);
        long appointment = body(send(post("/appointments"), patient,
                Map.of("doctorId", doctorId, "startsAt", original.toString())).andExpect(status().isCreated()))
                .get("id").asLong();
        send(patch("/appointments/" + appointment + "/status"), doctor, Map.of("status", "CONFIRMED"))
                .andExpect(status().isOk());
        String path = "/appointments/" + appointment + "/reschedule-requests";
        var executor = Executors.newFixedThreadPool(2);
        var start = new CountDownLatch(1);
        try {
            var request = executor.submit(() -> {
                start.await();
                return send(post(path), patient, Map.of("startsAt", original.plusSeconds(1800).toString()))
                        .andReturn().getResponse().getStatus();
            });
            var cancel = executor.submit(() -> {
                start.await();
                return send(patch("/appointments/" + appointment + "/status"), patient, Map.of("status", "CANCELLED"))
                        .andReturn().getResponse().getStatus();
            });
            start.countDown();
            int requestStatus = request.get(15, TimeUnit.SECONDS);
            assertEquals(200, cancel.get(15, TimeUnit.SECONDS));
            org.junit.jupiter.api.Assertions.assertTrue(requestStatus == 201 || requestStatus == 409);
            JsonNode results = body(mvc.perform(get(path).header("Authorization", "Bearer " + patient)).andExpect(status().isOk()));
            assertEquals(requestStatus == 201 ? 1 : 0, results.size());
            if (requestStatus == 201) assertEquals("CLOSED", results.get(0).get("status").asText());
        } finally {
            executor.shutdownNow();
        }
    }

    @Test
    void acceptingRequestRollsBackWhenPatientNotificationFails() throws Exception {
        String admin = login("admin@example.com", "admin-password-123");
        register("request-rollback-patient@example.com");
        String patient = login("request-rollback-patient@example.com", "patient-password-123");
        long doctorId = body(send(post("/doctors"), admin, Map.of(
                "email", "request-rollback-doctor@example.com", "password", "doctor-password-123",
                "name", "Request Rollback Doctor", "specialization", "General")).andExpect(status().isCreated()))
                .get("id").asLong();
        String doctor = login("request-rollback-doctor@example.com", "doctor-password-123");
        long doctorUserId = users.findByEmail("request-rollback-doctor@example.com").orElseThrow().getId();
        allowAllWeek(doctor);
        Instant original = Instant.ofEpochSecond((Instant.now().getEpochSecond() / 1800 + 2) * 1800);
        Instant target = original.plusSeconds(1800);
        long appointment = body(send(post("/appointments"), patient,
                Map.of("doctorId", doctorId, "startsAt", original.toString())).andExpect(status().isCreated()))
                .get("id").asLong();
        send(patch("/appointments/" + appointment + "/status"), doctor, Map.of("status", "CONFIRMED"))
                .andExpect(status().isOk());
        String path = "/appointments/" + appointment + "/reschedule-requests";
        long request = body(send(post(path), patient, Map.of("startsAt", target.toString()))
                .andExpect(status().isCreated())).get("id").asLong();
        jdbc.execute("ALTER TABLE notifications ADD CONSTRAINT test_reject_approval CHECK " +
                "(type <> 'RESCHEDULE_REQUEST_ACCEPTED' OR resource_id <> " + appointment + ")");
        try {
            var failure = assertThrows(DataAccessException.class,
                    () -> appointmentService.acceptRescheduleRequest(appointment, request, doctorUserId));
            SQLException databaseError = assertInstanceOf(SQLException.class, NestedExceptionUtils.getMostSpecificCause(failure));
            org.junit.jupiter.api.Assertions.assertTrue(databaseError.getErrorCode() == 23513 || databaseError.getErrorCode() == 3819);
        } finally {
            jdbc.execute("ALTER TABLE notifications DROP CONSTRAINT test_reject_approval");
        }
        mvc.perform(get(path).header("Authorization", "Bearer " + patient))
                .andExpect(status().isOk()).andExpect(jsonPath("$[0].status").value("PENDING"));
        mvc.perform(get("/appointments").header("Authorization", "Bearer " + patient))
                .andExpect(status().isOk()).andExpect(jsonPath("$[0].startsAt").value(original.toString()));
        mvc.perform(get("/appointments/" + appointment + "/reschedule-history").header("Authorization", "Bearer " + patient))
                .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(0));
    }

    private Map<String, Object> ack(long id, Instant startsAt, String status) {
        return Map.of("id", id, "startsAt", startsAt.toString(), "status", status);
    }

    private long reminderCount(Long userId, Long appointmentId, Notification.Type type) {
        return notifications.findTop100ByUserIdOrderByIdDesc(userId).stream()
                .filter(notification -> notification.getResourceId().equals(appointmentId) && notification.getType() == type)
                .count();
    }

    private void allowAllWeek(String doctor) throws Exception {
        var windows = java.util.Arrays.stream(java.time.DayOfWeek.values())
                .map(day -> Map.of("day", day.name(), "startMinute", 0, "endMinute", 1440)).toList();
        send(put("/doctors/me/availability"), doctor, Map.of("windows", windows)).andExpect(status().isOk());
    }

    @Test
    void patientsCanSubmitAndUpdatePreVisitIntakeForTheirAssignedDoctor() throws Exception {
        String admin = login("admin@example.com", "admin-password-123");
        register("intake-patient@example.com");
        register("intake-other-patient@example.com");
        String patient = login("intake-patient@example.com", "patient-password-123");
        String otherPatient = login("intake-other-patient@example.com", "patient-password-123");
        long doctorId = body(send(post("/doctors"), admin, Map.of(
                "email", "intake-doctor@example.com", "password", "intake-doctor-password-123",
                "name", "Intake Doctor", "specialization", "General")).andExpect(status().isCreated()))
                .get("id").asLong();
        String doctor = login("intake-doctor@example.com", "intake-doctor-password-123");
        body(send(post("/doctors"), admin, Map.of(
                "email", "intake-other-doctor@example.com", "password", "intake-other-doctor-password-123",
                "name", "Other Intake Doctor", "specialization", "General")).andExpect(status().isCreated()));
        String otherDoctor = login("intake-other-doctor@example.com", "intake-other-doctor-password-123");
        allowAllWeek(doctor);

        Instant startsAt = Instant.ofEpochSecond((Instant.now().getEpochSecond() / 1800 + 2) * 1800);
        long appointmentId = body(send(post("/appointments"), patient,
                Map.of("doctorId", doctorId, "startsAt", startsAt.toString())).andExpect(status().isCreated()))
                .get("id").asLong();
        String intakePath = "/appointments/" + appointmentId + "/pre-visit-intake";
        mvc.perform(get(intakePath).header("Authorization", "Bearer " + patient))
                .andExpect(status().isNoContent());
        mvc.perform(get(intakePath).header("Authorization", "Bearer " + otherPatient))
                .andExpect(status().isNotFound());
        mvc.perform(get(intakePath).header("Authorization", "Bearer " + otherDoctor))
                .andExpect(status().isNotFound());
        send(put(intakePath), doctor, Map.of("visitReason", "Synthetic visit reason"))
                .andExpect(status().isForbidden());
        send(put(intakePath), patient, Map.of("visitReason", "  "))
                .andExpect(status().isBadRequest());

        send(put(intakePath), patient, Map.of(
                "visitReason", "  Synthetic visit reason  ",
                "recentUpdates", "  Synthetic recent update  ",
                "accessibilityNeeds", "  Synthetic accessibility request  "))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.visitReason").value("Synthetic visit reason"))
                .andExpect(jsonPath("$.recentUpdates").value("Synthetic recent update"))
                .andExpect(jsonPath("$.accessibilityNeeds").value("Synthetic accessibility request"));
        send(put(intakePath), patient, Map.of(
                "visitReason", "Updated synthetic reason",
                "recentUpdates", "",
                "accessibilityNeeds", ""))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.visitReason").value("Updated synthetic reason"))
                .andExpect(jsonPath("$.recentUpdates").value(org.hamcrest.Matchers.nullValue()));
        mvc.perform(get(intakePath).header("Authorization", "Bearer " + doctor))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.visitReason").value("Updated synthetic reason"));
        mvc.perform(get("/notifications").header("Authorization", "Bearer " + doctor))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.type == 'PRE_VISIT_INTAKE_AVAILABLE' && @.resourceId == "
                        + appointmentId + ")]").isNotEmpty());
        assertEquals(1, jdbc.queryForObject("SELECT COUNT(*) FROM audit_events WHERE action='PRE_VISIT_INTAKE_SUBMITTED'",
                Integer.class));
        assertEquals(1, jdbc.queryForObject("SELECT COUNT(*) FROM audit_events WHERE action='PRE_VISIT_INTAKE_UPDATED'",
                Integer.class));

        send(patch("/appointments/" + appointmentId + "/status"), doctor, Map.of("status", "CONFIRMED"))
                .andExpect(status().isOk());
        send(patch("/appointments/" + appointmentId + "/status"), doctor, Map.of("status", "COMPLETED"))
                .andExpect(status().isOk());
        send(put(intakePath), patient, Map.of("visitReason", "Too late to edit"))
                .andExpect(status().isConflict());
    }

    private ResultActions confirmTimeOff(String doctor, Map<String, Object> block, List<?> acknowledged) throws Exception {
        return send(post("/doctors/me/time-off"), doctor, Map.of("block", block, "acknowledged", acknowledged));
    }

    private SimpleMailMessage verificationEmailFor(String email) {
        verify(mailSender, org.mockito.Mockito.timeout(5000).atLeastOnce()).send(org.mockito.ArgumentMatchers.argThat(
                (SimpleMailMessage message) -> message.getTo() != null
                        && email.equals(message.getTo()[0])
                        && "Verify your healthcare demo email".equals(message.getSubject())));
        org.mockito.ArgumentCaptor<SimpleMailMessage> messages =
                org.mockito.ArgumentCaptor.forClass(SimpleMailMessage.class);
        verify(mailSender, org.mockito.Mockito.atLeastOnce()).send(messages.capture());
        return messages.getAllValues().stream().filter(message -> message.getTo() != null
                && email.equals(message.getTo()[0])
                && "Verify your healthcare demo email".equals(message.getSubject())).findFirst().orElseThrow();
    }

    private String invitationTokenFor(String email, int count) {
        verify(mailSender, org.mockito.Mockito.timeout(5000).atLeast(count)).send(org.mockito.ArgumentMatchers.argThat(
                (SimpleMailMessage message) -> message.getTo() != null
                        && email.equals(message.getTo()[0])
                        && "Activate your healthcare demo doctor account".equals(message.getSubject())));
        org.mockito.ArgumentCaptor<SimpleMailMessage> messages =
                org.mockito.ArgumentCaptor.forClass(SimpleMailMessage.class);
        verify(mailSender, org.mockito.Mockito.atLeastOnce()).send(messages.capture());
        List<SimpleMailMessage> matching = messages.getAllValues().stream().filter(message -> message.getTo() != null
                && email.equals(message.getTo()[0])
                && "Activate your healthcare demo doctor account".equals(message.getSubject())).toList();
        String link = matching.get(matching.size() - 1).getText().lines()
                .filter(line -> line.startsWith("http://")).findFirst().orElseThrow();
        return java.net.URI.create(link).getFragment().substring("token=".length());
    }

    private void register(String email) throws Exception {
        UserAccount patient = users.saveAndFlush(
                new UserAccount(email, passwords.encode("patient-password-123")));
        users.markEmailVerified(patient.getId());
    }

    private String login(String email, String password) throws Exception {
        var account = users.findByEmail(email).orElseThrow();
        if ("DOCTOR".equals(account.getRole()) && !account.isAccountActive()) {
            send(post("/auth/doctor-invitations/accept"), null,
                    Map.of("token", invitationTokenFor(email, 1), "password", password))
                    .andExpect(status().isNoContent());
        }
        return body(send(post("/auth/login"), null, Map.of("email", email, "password", password))
                .andExpect(status().isOk())).get("accessToken").asText();
    }

    private ResultActions send(org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder request,
                               String token, Object content) throws Exception {
        request.contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(content));
        if (token != null) {
            request.header("Authorization", "Bearer " + token);
        }
        return mvc.perform(request);
    }

    private JsonNode body(ResultActions result) throws Exception {
        return json.readTree(result.andReturn().getResponse().getContentAsString());
    }
}
