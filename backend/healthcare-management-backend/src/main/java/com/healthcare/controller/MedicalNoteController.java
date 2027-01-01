package com.healthcare.controller;

import com.healthcare.entity.MedicalNote;
import com.healthcare.entity.Notification;
import com.healthcare.repository.MedicalNoteRepository;
import com.healthcare.service.AppointmentAccess;
import com.healthcare.service.AuditService;
import com.healthcare.service.NotificationService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/appointments/{appointmentId}/notes")
@PreAuthorize("hasAnyRole('PATIENT', 'DOCTOR')")
public class MedicalNoteController {
    private final AppointmentAccess access;
    private final MedicalNoteRepository notes;
    private final AuditService audit;
    private final NotificationService notifications;

    public MedicalNoteController(AppointmentAccess access, MedicalNoteRepository notes,
                                 AuditService audit, NotificationService notifications) {
        this.access = access;
        this.notes = notes;
        this.audit = audit;
        this.notifications = notifications;
    }

    public record NoteRequest(@NotBlank @Size(max = 2000) String content) { }
    public record NoteResponse(Long id, String content, Instant createdAt) {
        static NoteResponse from(MedicalNote note) {
            return new NoteResponse(note.getId(), note.getContent(), note.getCreatedAt());
        }
    }

    @PostMapping
    @PreAuthorize("hasRole('DOCTOR')")
    @ResponseStatus(HttpStatus.CREATED)
    @Transactional
    public NoteResponse create(@PathVariable Long appointmentId, @Valid @RequestBody NoteRequest request,
                               Authentication auth) {
        var appointment = access.forDoctorWrite(appointmentId, auth);
        MedicalNote note = notes.save(new MedicalNote(appointment, request.content().trim()));
        audit.record((Long) auth.getPrincipal(), "NOTE_CREATED", "NOTE", note.getId());
        notifications.send(appointment.getPatient().getId(), Notification.Type.NOTE_ADDED, appointmentId);
        return NoteResponse.from(note);
    }

    @GetMapping
    @Transactional
    public List<NoteResponse> list(@PathVariable Long appointmentId, Authentication auth) {
        access.forParticipant(appointmentId, auth);
        audit.record((Long) auth.getPrincipal(), "NOTES_READ", "APPOINTMENT", appointmentId);
        return notes.findByAppointmentIdOrderByCreatedAtAsc(appointmentId).stream().map(NoteResponse::from).toList();
    }
}
