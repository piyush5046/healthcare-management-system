package com.healthcare.service;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.Base64;
import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Component
public class InvitationTokenEncryption {
    private static final SecureRandom RANDOM = new SecureRandom();
    private static final int NONCE_BYTES = 12;
    private final SecretKeySpec key;

    public InvitationTokenEncryption(@Value("${app.invitation-outbox.encryption-key}") String encodedKey) {
        byte[] decoded;
        try {
            decoded = Base64.getDecoder().decode(encodedKey);
        } catch (IllegalArgumentException ex) {
            throw new IllegalStateException("Invitation outbox key must be Base64 encoded", ex);
        }
        if (decoded.length != 32) {
            throw new IllegalStateException("Invitation outbox key must contain 32 bytes");
        }
        this.key = new SecretKeySpec(decoded, "AES");
    }

    public String encrypt(String token, Long doctorId, String tokenHash) {
        try {
            byte[] nonce = new byte[NONCE_BYTES];
            RANDOM.nextBytes(nonce);
            Cipher cipher = cipher(Cipher.ENCRYPT_MODE, nonce, doctorId, tokenHash);
            byte[] ciphertext = cipher.doFinal(token.getBytes(StandardCharsets.UTF_8));
            return Base64.getEncoder().encodeToString(ByteBuffer.allocate(nonce.length + ciphertext.length)
                    .put(nonce).put(ciphertext).array());
        } catch (GeneralSecurityException ex) {
            throw new IllegalStateException("Cannot encrypt invitation outbox token", ex);
        }
    }

    public String decrypt(String encrypted, Long doctorId, String tokenHash) throws GeneralSecurityException {
        final byte[] payload;
        try {
            payload = Base64.getDecoder().decode(encrypted);
        } catch (IllegalArgumentException ex) {
            throw new GeneralSecurityException("Invalid invitation outbox payload", ex);
        }
        if (payload.length < NONCE_BYTES + 16) {
            throw new GeneralSecurityException("Invalid invitation outbox payload");
        }
        ByteBuffer data = ByteBuffer.wrap(payload);
        byte[] nonce = new byte[NONCE_BYTES];
        data.get(nonce);
        byte[] ciphertext = new byte[data.remaining()];
        data.get(ciphertext);
        return new String(cipher(Cipher.DECRYPT_MODE, nonce, doctorId, tokenHash).doFinal(ciphertext),
                StandardCharsets.UTF_8);
    }

    private Cipher cipher(int mode, byte[] nonce, Long doctorId, String tokenHash) throws GeneralSecurityException {
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(mode, key, new GCMParameterSpec(128, nonce));
        cipher.updateAAD((doctorId + ":" + tokenHash).getBytes(StandardCharsets.UTF_8));
        return cipher;
    }
}
