package com.healthcare.service;

public record DoctorInvitationEmailRequested(Long doctorId, String tokenHash, String recipient, String invitationLink) { }
