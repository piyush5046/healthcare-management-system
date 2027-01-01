package com.healthcare.service;

import com.healthcare.entity.UserAccount;
import com.healthcare.repository.UserAccountRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class NotificationPreferenceService {
    public record Preferences(boolean inApp24Hours, boolean email24Hours,
                              boolean inApp1Hour, boolean email1Hour) {
        static Preferences from(UserAccount account) {
            return new Preferences(account.isReminderInApp24Hours(), account.isReminderEmail24Hours(),
                    account.isReminderInApp1Hour(), account.isReminderEmail1Hour());
        }
    }

    public record UpdateRequest(Boolean inApp24Hours, Boolean email24Hours,
                                Boolean inApp1Hour, Boolean email1Hour) {
        public UpdateRequest {
            if (inApp24Hours == null || email24Hours == null || inApp1Hour == null || email1Hour == null) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Set every reminder delivery preference");
            }
        }
    }

    private final UserAccountRepository users;

    public NotificationPreferenceService(UserAccountRepository users) {
        this.users = users;
    }

    @Transactional(readOnly = true)
    public Preferences get(Long userId) {
        return Preferences.from(account(userId));
    }

    @Transactional
    public Preferences update(Long userId, UpdateRequest request) {
        UserAccount account = account(userId);
        account.setReminderPreferences(request.inApp24Hours(), request.email24Hours(),
                request.inApp1Hour(), request.email1Hour());
        return Preferences.from(account);
    }

    private UserAccount account(Long userId) {
        return users.findById(userId).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
    }
}
