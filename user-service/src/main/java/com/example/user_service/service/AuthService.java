package com.example.user_service.service;

import com.example.campusdashcommon.ApiException;
import com.example.user_service.dto.Contracts.LoginRequest;
import com.example.user_service.dto.Contracts.LoginResponse;
import com.example.user_service.dto.Contracts.RegisterRequest;
import com.example.user_service.dto.Contracts.UserResponse;
import com.example.user_service.model.User;
import com.example.user_service.repository.UserRepository;

import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.util.Locale;

/** Registration and login (UC-01, FR-01 to FR-03). */
@Service
public class AuthService {

    /** BCrypt only uses the first 72 bytes; a non-English letter can take more than one byte. */
    private static final int MAX_PASSWORD_BYTES = 72;

    private final UserRepository users;
    private final PasswordEncoder passwords;
    private final TokenService tokens;
    private final String hashOfNobody;

    public AuthService(UserRepository users, PasswordEncoder passwords, TokenService tokens) {
        this.users = users;
        this.passwords = passwords;
        this.tokens = tokens;
        this.hashOfNobody = passwords.encode("no user has this password");
    }

    /** Everyone who registers is a CUSTOMER. Staff, couriers and admins are created by an admin (FR-31). */
    public UserResponse register(RegisterRequest request) {
        String campusId = campusId(request.campusId());
        String email = email(request.email());
        checkNewAccount(users, campusId, email, request.password());
        // Two simultaneous registrations: the unique columns stop the second one, which gets 409 CONFLICT.
        User saved = users.save(User.customer(campusId, request.name().trim(), email,
                passwords.encode(request.password()), request.customerType()));
        return UserResponse.from(saved);
    }

    public LoginResponse login(LoginRequest request) {
        User user = users.findByCampusId(campusId(request.campusId())).orElse(null);
        // The password is compared even for an unknown campus ID, and both cases give the same error, so nobody
        // can find out which campus IDs have an account.
        boolean correct = passwords.matches(request.password(), user == null ? hashOfNobody : user.getPasswordHash());
        if (user == null || !correct) {
            throw new ApiException(HttpStatus.UNAUTHORIZED, "INVALID_CREDENTIALS", "Wrong campus ID or password.");
        }
        if (!user.isActive()) {
            throw accountDisabled();
        }
        return new LoginResponse(tokens.issueToken(user), tokens.expiresInSeconds(), UserResponse.from(user));
    }

    /** The checks every new account passes, whether the user registers or the admin creates it. */
    static void checkNewAccount(UserRepository users, String campusId, String email, String password) {
        checkPasswordLength(password);
        if (users.existsByCampusId(campusId)) {
            throw new ApiException(HttpStatus.CONFLICT, "CAMPUS_ID_TAKEN",
                    "An account with this campus ID already exists.");
        }
        if (users.existsByEmail(email)) {
            throw emailTaken();
        }
    }

    static void checkPasswordLength(String password) {
        if (password.getBytes(StandardCharsets.UTF_8).length > MAX_PASSWORD_BYTES) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "PASSWORD_TOO_LONG", "The password is too long.");
        }
    }

    static ApiException emailTaken() {
        return new ApiException(HttpStatus.CONFLICT, "EMAIL_TAKEN", "An account with this email already exists.");
    }

    static ApiException accountDisabled() {
        return new ApiException(HttpStatus.FORBIDDEN, "ACCOUNT_DISABLED",
                "This account is deactivated. Please contact the administrator.");
    }

    /** 23p0001 and 23P0001 are the same campus ID. */
    static String campusId(String text) {
        return text.trim().toUpperCase(Locale.ROOT);
    }

    static String email(String text) {
        return text.trim().toLowerCase(Locale.ROOT);
    }
}
