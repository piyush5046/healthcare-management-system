package com.healthcare.entity;

import jakarta.persistence.*;
import java.time.DayOfWeek;

@Entity
@Table(name = "doctor_availability", indexes = @Index(name = "idx_availability_doctor_day", columnList = "doctor_id,day_of_week"))
public class DoctorAvailability {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "doctor_id", nullable = false)
    private Doctor doctor;
    @Enumerated(EnumType.STRING)
    @Column(name = "day_of_week", nullable = false, length = 9)
    private DayOfWeek day;
    @Column(name = "start_minute", nullable = false)
    private int startMinute;
    @Column(name = "end_minute", nullable = false)
    private int endMinute;

    protected DoctorAvailability() { }

    public DoctorAvailability(Doctor doctor, DayOfWeek day, int startMinute, int endMinute) {
        this.doctor = doctor;
        this.day = day;
        this.startMinute = startMinute;
        this.endMinute = endMinute;
    }

    public DayOfWeek getDay() { return day; }
    public int getStartMinute() { return startMinute; }
    public int getEndMinute() { return endMinute; }
}
