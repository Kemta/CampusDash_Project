package com.example.user_service.service;

import com.example.campusdashcommon.Role;
import com.example.user_service.model.User;
import com.example.user_service.repository.UserRepository;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

import java.util.Locale;

/**
 * Creates the first admin at startup when there is no active admin. Without it nobody could create staff,
 * couriers or admins, because registration only creates customers.
 */
@Component
public class AdminBootstrap implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(AdminBootstrap.class);

    private final UserRepository users;
    private final PasswordEncoder passwords;
    private final String campusId;
    private final String password;

    public AdminBootstrap(UserRepository users, PasswordEncoder passwords,
                          @Value("${campusdash.admin.campus-id}") String campusId,
                          @Value("${campusdash.admin.password}") String password) {
        this.users = users;
        this.passwords = passwords;
        this.campusId = AuthService.campusId(campusId);
        this.password = password;
    }

    @Override
    public void run(ApplicationArguments args) {
        if (users.existsByRoleAndActiveTrue(Role.ADMIN) || users.existsByCampusId(campusId)) {
            return;
        }
        String email = campusId.toLowerCase(Locale.ROOT) + "@campusdash.local";
        users.save(User.create(campusId, "Administrator", email, passwords.encode(password), Role.ADMIN, null, null));
        log.warn("Created the first admin account '{}'. Log in and change its password with PUT /api/users/me/password.",
                campusId);
    }
}
