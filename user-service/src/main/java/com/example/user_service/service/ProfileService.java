package com.example.user_service.service;

import com.example.campusdashcommon.ApiException;
import com.example.user_service.dto.Contracts.UpdateProfileRequest;
import com.example.user_service.dto.Contracts.UserResponse;
import com.example.user_service.model.User;
import com.example.user_service.repository.UserRepository;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

/** A user's own profile (FR-04). */
@Service
public class ProfileService {

    private final UserRepository users;

    public ProfileService(UserRepository users) {
        this.users = users;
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

    private User activeUser(Long userId) {
        User user = users.findById(userId).orElseThrow(() ->
                new ApiException(HttpStatus.NOT_FOUND, "USER_NOT_FOUND", "This user does not exist."));
        if (!user.isActive()) {
            throw AuthService.accountDisabled(); // the token can still be valid after the account was deactivated
        }
        return user;
    }
}
