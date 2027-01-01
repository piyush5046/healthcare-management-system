package com.healthcare.entity;

import jakarta.persistence.*;
import java.time.Instant;

@Entity
@Table(name = "doctor_reviews", uniqueConstraints = {
        @UniqueConstraint(name = "uq_doctor_review_appointment", columnNames = "appointment_id")
})
public class DoctorReview {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @OneToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "appointment_id", nullable = false, unique = true)
    private Appointment appointment;
    @Column(nullable = false)
    private int rating;
    @Column(length = 1000)
    private String comment;
    @Column(name = "hidden", nullable = false)
    private boolean hidden;
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected DoctorReview() { }

    public DoctorReview(Appointment appointment, int rating, String comment) {
        this.appointment = appointment;
        this.rating = rating;
        this.comment = comment;
        this.createdAt = Instant.now();
    }

    public Long getId() { return id; }
    public Appointment getAppointment() { return appointment; }
    public int getRating() { return rating; }
    public String getComment() { return comment; }
    public boolean isHidden() { return hidden; }
    public Instant getCreatedAt() { return createdAt; }
    public void setHidden(boolean hidden) { this.hidden = hidden; }
}
