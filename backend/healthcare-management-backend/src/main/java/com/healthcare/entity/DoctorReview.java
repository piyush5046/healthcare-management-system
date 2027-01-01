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
    @Column(name = "doctor_response", length = 1000)
    private String doctorResponse;
    @Column(name = "doctor_response_at")
    private Instant doctorResponseAt;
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
    public String getDoctorResponse() { return doctorResponse; }
    public Instant getDoctorResponseAt() { return doctorResponseAt; }
    public Instant getCreatedAt() { return createdAt; }
    public void setHidden(boolean hidden) { this.hidden = hidden; }
    public void setDoctorResponse(String doctorResponse) {
        this.doctorResponse = doctorResponse;
        this.doctorResponseAt = doctorResponse == null ? null : Instant.now();
    }
}
