package com.healthcare.service;

public record PasswordResetEmailRequested(String recipient, String resetLink) { }
