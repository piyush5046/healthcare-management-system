package com.healthcare.entity;

import jakarta.persistence.*;

@Entity
@Table(name = "patient_profiles")
public class PatientProfile {
    @Id
    private Long id;

    @OneToOne(fetch = FetchType.LAZY, optional = false)
    @MapsId
    @JoinColumn(name = "user_id")
    private UserAccount user;

    @Column(nullable = false, length = 120)
    private String name;

    @Column(length = 30)
    private String phone;

    protected PatientProfile() { }

    public PatientProfile(UserAccount user) {
        this.user = user;
    }

    public Long getId() { return id; }
    public String getName() { return name; }
    public String getPhone() { return phone; }
    public void update(String name, String phone) {
        this.name = name;
        this.phone = phone;
    }
}
