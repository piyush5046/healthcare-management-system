package com.healthcare.entity;

import jakarta.persistence.*;
import java.time.LocalDate;

@Entity
@Table(name = "doctor_time_off", indexes = @Index(name = "idx_time_off_doctor_date", columnList = "doctor_id,blocked_date"))
public class DoctorTimeOff {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "doctor_id", nullable = false)
    private Doctor doctor;
    @Column(name = "blocked_date", nullable = false)
    private LocalDate date;
    @Column(name = "start_minute", nullable = false)
    private int startMinute;
    @Column(name = "end_minute", nullable = false)
    private int endMinute;

    protected DoctorTimeOff() { }

    public DoctorTimeOff(Doctor doctor, LocalDate date, int startMinute, int endMinute) {
        this.doctor = doctor;
        this.date = date;
        this.startMinute = startMinute;
        this.endMinute = endMinute;
    }

    public Long getId() { return id; }
    public LocalDate getDate() { return date; }
    public int getStartMinute() { return startMinute; }
    public int getEndMinute() { return endMinute; }
}
