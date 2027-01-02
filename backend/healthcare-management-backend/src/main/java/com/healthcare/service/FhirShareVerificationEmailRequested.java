package com.healthcare.service;

import java.time.Instant;

public record FhirShareVerificationEmailRequested(String recipient, String code, Instant expiresAt) { }
