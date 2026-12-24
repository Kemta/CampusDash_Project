package com.example.user_service.service;

import com.example.campusdashcommon.Atomic;
import com.example.campusdashcommon.AuditedAction;
import com.example.campusdashcommon.ApiException;
import com.example.user_service.dto.Contracts.ChangePasswordRequest;
import com.example.user_service.dto.Contracts.UpdateProfileRequest;
import com.example.user_service.dto.Contracts.UserResponse;
import com.example.user_service.dto.Contracts.UserSummary;
import com.example.user_service.model.User;
import com.example.user_service.repository.UserRepository;

import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

/** A user's own profile (FR-04), and the summary other services read. */
@Service
public class ProfileService {

    private final UserRepository users;
    private final PasswordEncoder passwords;

    public ProfileService(UserRepository users, PasswordEncoder passwords) {
        this.users = users;
        this.passwords = passwords;
    }

    public UserResponse get(Long userId) {
        return UserResponse.from(activeUser(userId));
    }

    /** Only name and email: the campus ID is fixed, and only an admin changes the role (FR-31). */
    public UserResponse update(Long userId, UpdateProfileRequest request) {
        User user = activeUser(userId);
        String email = AuthService.email(request.email());
        if (users.existsByEmailAndIdNot(email, userId)) {
            throw AuthService.emailTaken();
        }
        user.updateProfile(request.name().trim(), email);
        return UserResponse.from(users.save(user));
    }

    /** The current password is asked again, so a forgotten open session cannot be used to take the account. */
    @Atomic
    @AuditedAction(action = "PASSWORD_CHANGED", target = "USER", id = "#userId", after = "")
    public void changePassword(Long userId, ChangePasswordRequest request) {
        User user = activeUser(userId);
        if (!passwords.matches(request.currentPassword(), user.getPasswordHash())) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "WRONG_PASSWORD", "The current password is wrong.");
        }
        AuthService.checkPasswordLength(request.newPassword());
        user.changePasswordHash(passwords.encode(request.newPassword()));
        users.save(user);
    }

    /** For other services, e.g. whether a customer gets the student discount. Works for inactive users too. */
    public UserSummary summary(Long userId) {
        return UserSummary.from(users.findById(userId).orElseThrow(ProfileService::notFound));
    }

    private User activeUser(Long userId) {
        User user = users.findById(userId).orElseThrow(ProfileService::notFound);
        if (!user.isActive()) {
            throw AuthService.accountDisabled(); // the token can still be valid after the account was deactivated
        }
        return user;
    }

    static ApiException notFound() {
        return new ApiException(HttpStatus.NOT_FOUND, "USER_NOT_FOUND", "This user does not exist.");
    }
}
