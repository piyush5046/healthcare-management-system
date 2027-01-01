package com.healthcare.entity;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.Instant;

@Entity
@Table(name = "invoices")
public class Invoice {
    public enum Status { OPEN, PAID }
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @OneToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "appointment_id", nullable = false, unique = true)
    private Appointment appointment;
    @Column(nullable = false, precision = 10, scale = 2)
    private BigDecimal amount;
    @Column(nullable = false, length = 3)
    private String currency;
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10)
    private Status status;
    @Column(nullable = false, updatable = false)
    private Instant createdAt;
    private Instant paidAt;

    protected Invoice() { }
    public Invoice(Appointment appointment, BigDecimal amount, String currency) {
        this.appointment = appointment;
        this.amount = amount;
        this.currency = currency;
        this.status = Status.OPEN;
        this.createdAt = Instant.now();
    }
    public Long getId() { return id; }
    public Appointment getAppointment() { return appointment; }
    public BigDecimal getAmount() { return amount; }
    public String getCurrency() { return currency; }
    public Status getStatus() { return status; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getPaidAt() { return paidAt; }
    public void markPaid() { status = Status.PAID; paidAt = Instant.now(); }
}
