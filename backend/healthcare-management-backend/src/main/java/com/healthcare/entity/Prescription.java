package com.healthcare.entity;

import jakarta.persistence.*;

@Entity
@Table(name = "prescriptions")
public class Prescription {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "appointment_id", nullable = false)
    private Appointment appointment;
    @Column(nullable = false, length = 200)
    private String medication;
    @Column(nullable = false, length = 200)
    private String dosage;
    @Column(nullable = false, length = 1000)
    private String instructions;

    protected Prescription() { }
    public Prescription(Appointment appointment, String medication, String dosage, String instructions) {
        this.appointment = appointment;
        this.medication = medication;
        this.dosage = dosage;
        this.instructions = instructions;
    }
    public Long getId() { return id; }
    public Appointment getAppointment() { return appointment; }
    public String getMedication() { return medication; }
    public String getDosage() { return dosage; }
    public String getInstructions() { return instructions; }
}
