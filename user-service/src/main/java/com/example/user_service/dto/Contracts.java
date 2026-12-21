package com.example.user_service.dto;

import com.example.campusdashcommon.Role;
import com.example.user_service.model.CustomerType;
import com.example.user_service.model.User;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** The request and response bodies of this service. */
public final class Contracts {

    private Contracts() {
    }

    public record RegisterRequest(
            @NotBlank @Pattern(regexp = "[A-Za-z0-9]{4,20}", message = "must be 4 to 20 letters and digits")
            String campusId,
            @NotBlank @Size(max = 100) String name,
            @NotBlank @Email @Size(max = 150) String email,
            @NotBlank @Size(min = 8, max = 72) String password,
            @NotNull CustomerType customerType
    ) {
    }

    public record LoginRequest(@NotBlank String campusId, @NotBlank String password) {
    }

    /** The token is sent back as {@code Authorization: Bearer <token>}. */
    public record LoginResponse(String token, long expiresInSeconds, UserResponse user) {
    }

    public record UpdateProfileRequest(
            @NotBlank @Size(max = 100) String name,
            @NotBlank @Email @Size(max = 150) String email
    ) {
    }

    /** A user as clients see it: never with the password hash. */
    public record UserResponse(
            Long id,
            String campusId,
            String name,
            String email,
            Role role,
            CustomerType customerType,
            Long restaurantId,
            boolean active
    ) {
        public static UserResponse from(User user) {
            return new UserResponse(user.getId(), user.getCampusId(), user.getName(), user.getEmail(),
                    user.getRole(), user.getCustomerType(), user.getRestaurantId(), user.isActive());
        }
    }
}
