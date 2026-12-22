package com.example.user_service.dto;

import com.example.campusdashcommon.Role;
import com.example.user_service.model.CustomerType;
import com.example.user_service.model.User;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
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

    public record ChangePasswordRequest(
            @NotBlank String currentPassword,
            @NotBlank @Size(min = 8, max = 72) String newPassword
    ) {
    }

    /**
     * An account created by the admin (FR-31). {@code customerType} is needed for CUSTOMER, {@code restaurantId}
     * for RESTAURANT_STAFF; for other roles they are ignored.
     */
    public record CreateUserRequest(
            @NotBlank @Pattern(regexp = "[A-Za-z0-9]{4,20}", message = "must be 4 to 20 letters and digits")
            String campusId,
            @NotBlank @Size(max = 100) String name,
            @NotBlank @Email @Size(max = 150) String email,
            @NotBlank @Size(min = 8, max = 72) String password,
            @NotNull Role role,
            CustomerType customerType,
            @Positive Long restaurantId
    ) {
    }

    /** Same rules for customerType and restaurantId as {@link CreateUserRequest}. */
    public record ChangeRoleRequest(@NotNull Role role, CustomerType customerType, @Positive Long restaurantId) {
    }

    public record StatusRequest(@NotNull Boolean active) {
    }

    /** What other services need to know about a user, e.g. Member 3's student discount (FR-22). */
    public record UserSummary(Long id, Role role, CustomerType customerType, boolean student, boolean active) {
        public static UserSummary from(User user) {
            return new UserSummary(user.getId(), user.getRole(), user.getCustomerType(),
                    user.getRole() == Role.CUSTOMER && user.getCustomerType() == CustomerType.STUDENT,
                    user.isActive());
        }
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
