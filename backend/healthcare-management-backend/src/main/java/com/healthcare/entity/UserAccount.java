package com.healthcare.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "user_accounts")
public class UserAccount {
    public enum Role { PATIENT, DOCTOR, ADMIN }
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, unique = true, length = 254)
    private String email;

    @Column(name = "password_hash", nullable = false)
    private String passwordHash;

    @Column(nullable = false, length = 20)
    private String role;

    @Column(name = "token_version", nullable = false)
    private long tokenVersion;

    @Column(name = "email_verified", nullable = false)
    private boolean emailVerified;

    @Column(name = "account_active", nullable = false)
    private boolean accountActive = true;

    @Column(name = "reminder_in_app_24_hours", nullable = false)
    private boolean reminderInApp24Hours = true;

    @Column(name = "reminder_email_24_hours", nullable = false)
    private boolean reminderEmail24Hours;

    @Column(name = "reminder_in_app_1_hour", nullable = false)
    private boolean reminderInApp1Hour = true;

    @Column(name = "reminder_email_1_hour", nullable = false)
    private boolean reminderEmail1Hour;

    protected UserAccount() {
    }

    public UserAccount(String email, String passwordHash) {
        this(email, passwordHash, Role.PATIENT);
    }

    public UserAccount(String email, String passwordHash, Role role) {
        this.email = email;
        this.passwordHash = passwordHash;
        this.role = role.name();
        this.emailVerified = role == Role.ADMIN;
    }

    public Long getId() {
        return id;
    }

    public String getEmail() {
        return email;
    }

    public String getPasswordHash() {
        return passwordHash;
    }

    public String getRole() {
        return role;
    }

    public long getTokenVersion() {
        return tokenVersion;
    }

    public boolean isEmailVerified() { return emailVerified; }

    public void markEmailVerified() { this.emailVerified = true; }

    public boolean isAccountActive() { return accountActive; }

    public void markInvitationPending() { this.accountActive = false; }

    public void activateInvitation(String passwordHash) {
        this.passwordHash = passwordHash;
        this.emailVerified = true;
        this.accountActive = true;
        this.tokenVersion++;
    }

    public boolean isReminderInApp24Hours() { return reminderInApp24Hours; }
    public boolean isReminderEmail24Hours() { return reminderEmail24Hours; }
    public boolean isReminderInApp1Hour() { return reminderInApp1Hour; }
    public boolean isReminderEmail1Hour() { return reminderEmail1Hour; }

    public void setReminderPreferences(boolean inApp24Hours, boolean email24Hours,
                                       boolean inApp1Hour, boolean email1Hour) {
        this.reminderInApp24Hours = inApp24Hours;
        this.reminderEmail24Hours = email24Hours;
        this.reminderInApp1Hour = inApp1Hour;
        this.reminderEmail1Hour = email1Hour;
    }
}
