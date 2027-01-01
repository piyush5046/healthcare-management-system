package com.healthcare.service;

public record EmailVerificationEmailRequested(String recipient, String verificationLink) { }
