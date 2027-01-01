package com.healthcare.config;

import com.healthcare.controller.AuthController.Credentials;
import com.healthcare.entity.UserAccount;
import com.healthcare.repository.UserAccountRepository;
import com.healthcare.service.AccountService;
import jakarta.validation.Validator;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class DemoAdminBootstrap {
    @Bean
    @ConditionalOnProperty(name = "app.demo-admin.enabled", havingValue = "true")
    ApplicationRunner demoAdmin(AccountService accounts, UserAccountRepository users, Validator validator,
                                @Value("${app.demo-admin.email}") String email,
                                @Value("${app.demo-admin.password}") String password) {
        return args -> {
            if (!validator.validate(new Credentials(email, password)).isEmpty()) {
                throw new IllegalStateException("Invalid demo administrator credentials");
            }
            AccountService.validatePassword(password);
            var existing = users.findByEmail(AccountService.normalize(email));
            if (existing.isEmpty()) {
                accounts.create(email, password, UserAccount.Role.ADMIN);
            } else if (!existing.get().getRole().equals("ADMIN")) {
                throw new IllegalStateException("Demo administrator email belongs to a non-admin account");
            }
        };
    }
}
