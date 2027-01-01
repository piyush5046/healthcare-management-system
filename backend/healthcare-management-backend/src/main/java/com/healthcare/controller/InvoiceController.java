package com.healthcare.controller;

import com.healthcare.entity.Appointment;
import com.healthcare.entity.Invoice;
import com.healthcare.entity.Notification;
import com.healthcare.repository.AppointmentRepository;
import com.healthcare.repository.InvoiceRepository;
import com.healthcare.service.AuditService;
import com.healthcare.service.NotificationService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/invoices")
@PreAuthorize("hasAnyRole('ADMIN', 'PATIENT')")
public class InvoiceController {
    private final AppointmentRepository appointments;
    private final InvoiceRepository invoices;
    private final AuditService audit;
    private final NotificationService notifications;

    public InvoiceController(AppointmentRepository appointments, InvoiceRepository invoices,
                             AuditService audit, NotificationService notifications) {
        this.appointments = appointments;
        this.invoices = invoices;
        this.audit = audit;
        this.notifications = notifications;
    }

    public record CreateInvoice(@NotNull Long appointmentId,
                                @NotNull @Positive @Digits(integer = 8, fraction = 2) BigDecimal amount,
                                @NotNull @Pattern(regexp = "[A-Z]{3}") String currency) { }
    public record InvoiceResponse(Long id, Long appointmentId, BigDecimal amount, String currency,
                                  Invoice.Status status, Instant createdAt, Instant paidAt) {
        static InvoiceResponse from(Invoice invoice) {
            return new InvoiceResponse(invoice.getId(), invoice.getAppointment().getId(), invoice.getAmount(),
                    invoice.getCurrency(), invoice.getStatus(), invoice.getCreatedAt(), invoice.getPaidAt());
        }
    }

    @PostMapping
    @PreAuthorize("hasRole('ADMIN')")
    @ResponseStatus(HttpStatus.CREATED)
    @Transactional
    public InvoiceResponse create(@Valid @RequestBody CreateInvoice request, Authentication auth) {
        Appointment appointment = appointments.findByIdForUpdate(request.appointmentId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        if (appointment.getStatus() != Appointment.Status.COMPLETED) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Appointment must be completed");
        }
        if (invoices.existsByAppointmentId(request.appointmentId())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Invoice already exists");
        }
        Invoice invoice = invoices.save(new Invoice(appointment, request.amount(), request.currency()));
        audit.record((Long) auth.getPrincipal(), "INVOICE_ISSUED", "INVOICE", invoice.getId());
        notifications.send(appointment.getPatient().getId(), Notification.Type.INVOICE_ISSUED, invoice.getId());
        return InvoiceResponse.from(invoice);
    }

    @GetMapping
    @Transactional
    public List<InvoiceResponse> list(Authentication auth) {
        boolean admin = auth.getAuthorities().stream().anyMatch(a -> a.getAuthority().equals("ROLE_ADMIN"));
        List<Invoice> result = admin ? invoices.findAll() : invoices.findByAppointmentPatientId((Long) auth.getPrincipal());
        Long actorId = (Long) auth.getPrincipal();
        result.forEach(invoice -> audit.record(actorId, "INVOICE_READ", "INVOICE", invoice.getId()));
        return result.stream().map(InvoiceResponse::from).toList();
    }

    @PatchMapping("/{id}/mark-paid")
    @PreAuthorize("hasRole('ADMIN')")
    @Transactional
    public InvoiceResponse markPaid(@PathVariable Long id, Authentication auth) {
        Invoice invoice = invoices.findByIdForUpdate(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        if (invoice.getStatus() != Invoice.Status.OPEN) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Invoice is already paid");
        }
        invoice.markPaid();
        audit.record((Long) auth.getPrincipal(), "INVOICE_MARKED_PAID", "INVOICE", id);
        notifications.send(invoice.getAppointment().getPatient().getId(), Notification.Type.INVOICE_MARKED_PAID, id);
        return InvoiceResponse.from(invoice);
    }
}
