package com.healthcare.service;

import com.healthcare.entity.UserAccount;
import com.healthcare.repository.UserAccountRepository;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

@Service
public class AccountService {
    private final UserAccountRepository users;
    private final PasswordEncoder passwords;

    public AccountService(UserAccountRepository users, PasswordEncoder passwords) {
        this.users = users;
        this.passwords = passwords;
    }

    public UserAccount create(String email, String password, UserAccount.Role role) {
        validatePassword(password);
        String normalized = normalize(email);
        if (users.existsByEmail(normalized)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Account already exists");
        }
        return users.saveAndFlush(new UserAccount(normalized, passwords.encode(password), role));
    }

    public UserAccount createInvitedDoctor(String email) {
        UserAccount user = create(email, UUID.randomUUID().toString(), UserAccount.Role.DOCTOR);
        user.markInvitationPending();
        return user;
    }

    public static String normalize(String email) {
        return email.trim().toLowerCase(Locale.ROOT);
    }

    public static void validatePassword(String password) {
        if (password.getBytes(StandardCharsets.UTF_8).length > 72) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Password exceeds 72 UTF-8 bytes");
        }
    }
}
