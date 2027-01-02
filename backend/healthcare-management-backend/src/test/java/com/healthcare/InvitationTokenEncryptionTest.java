package com.healthcare;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.healthcare.service.InvitationTokenEncryption;
import java.security.GeneralSecurityException;
import java.util.Base64;
import org.junit.jupiter.api.Test;

class InvitationTokenEncryptionTest {
    @Test
    void encryptsAndAuthenticatesTheTokenAndItsInvitation() throws Exception {
        var encryption = new InvitationTokenEncryption(Base64.getEncoder().encodeToString(new byte[32]));
        String ciphertext = encryption.encrypt("invitation-token", 7L, "token-hash");
        assertNotEquals("invitation-token", ciphertext);
        assertEquals("invitation-token", encryption.decrypt(ciphertext, 7L, "token-hash"));
        assertThrows(GeneralSecurityException.class, () -> encryption.decrypt(ciphertext, 8L, "token-hash"));
        assertThrows(GeneralSecurityException.class, () -> encryption.decrypt(ciphertext, 7L, "other-hash"));
        byte[] otherKey = new byte[32];
        otherKey[0] = 1;
        var differentKey = new InvitationTokenEncryption(Base64.getEncoder().encodeToString(otherKey));
        assertThrows(GeneralSecurityException.class, () -> differentKey.decrypt(ciphertext, 7L, "token-hash"));
        byte[] modified = Base64.getDecoder().decode(ciphertext);
        modified[modified.length - 1] ^= 1;
        String altered = Base64.getEncoder().encodeToString(modified);
        assertThrows(GeneralSecurityException.class, () -> encryption.decrypt(altered, 7L, "token-hash"));
    }

    @Test
    void rejectsMissingOrInvalidKeyMaterial() {
        assertThrows(IllegalStateException.class, () -> new InvitationTokenEncryption(""));
        assertThrows(IllegalStateException.class, () -> new InvitationTokenEncryption("not base64"));
    }
}
