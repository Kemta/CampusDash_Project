package com.example.user_service.service;

import com.example.campusdashcommon.Atomic;
import com.example.campusdashcommon.AuditedAction;
import com.example.campusdashcommon.ApiException;
import com.example.campusdashcommon.RequiresRole;
import com.example.campusdashcommon.Role;
import com.example.user_service.dto.Contracts.ChangeRoleRequest;
import com.example.user_service.dto.Contracts.CreateUserRequest;
import com.example.user_service.dto.Contracts.UserResponse;
import com.example.user_service.model.CustomerType;
import com.example.user_service.model.User;
import com.example.user_service.repository.UserRepository;

import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Objects;

/**
 * User management for the admin (FR-31, VR-A1). The role check is not written here: every method carries
 * {@link RequiresRole}, and SecurityAspect checks it before the method runs.
 */
@Service
public class AdminUserService {

    private final UserRepository users;
    private final PasswordEncoder passwords;

    public AdminUserService(UserRepository users, PasswordEncoder passwords) {
        this.users = users;
        this.passwords = passwords;
    }

    /** @param role only users with this role, or all users when {@code null} */
    @RequiresRole(Role.ADMIN)
    public List<UserResponse> list(Role role) {

        List<User> found = role == null
                ? users.findAllByDeletedAtIsNullOrderByIdAsc()
                : users.findByRoleAndDeletedAtIsNullOrderByIdAsc(role);

        return found.stream()
                .map(UserResponse::from)
                .toList();
    }

    @RequiresRole(Role.ADMIN)
    public UserResponse get(Long userId) {
        return UserResponse.from(find(userId));
    }

    @RequiresRole(Role.ADMIN)
    @Atomic
    @AuditedAction(action = "USER_CREATED", target = "USER", id = "#result.id()")
    public UserResponse create(CreateUserRequest request) {
        checkRoleDetails(request.role(), request.customerType(), request.restaurantId());
        String campusId = AuthService.campusId(request.campusId());
        String email = AuthService.email(request.email());
        AuthService.checkNewAccount(users, campusId, email, request.password());
        User user = User.create(campusId, request.name().trim(), email, passwords.encode(request.password()),
                request.role(), request.customerType(), request.restaurantId());
        return UserResponse.from(users.save(user));
    }

    /** The new role is in the user's token from their next login. */
    @RequiresRole(Role.ADMIN)
    @Atomic
    @AuditedAction(action = "USER_ROLE_CHANGED", target = "USER", id = "#userId",
            before = "@profileService.summary(#userId)", after = "@profileService.summary(#userId)")
    public UserResponse changeRole(Long adminId, Long userId, ChangeRoleRequest request) {
        checkNotSelf(adminId, userId);
        checkRoleDetails(request.role(), request.customerType(), request.restaurantId());
        User user = find(userId);
        user.assignRole(request.role(), request.customerType(), request.restaurantId());
        return UserResponse.from(users.save(user));
    }

    /** Deactivated users cannot log in. Accounts are never deleted, because orders refer to them. */
    @RequiresRole(Role.ADMIN)
    @Atomic
    @AuditedAction(action = "USER_STATUS_CHANGED", target = "USER", id = "#userId",
            before = "@profileService.summary(#userId)", after = "@profileService.summary(#userId)")
    public UserResponse setActive(Long adminId, Long userId, boolean active) {
        checkNotSelf(adminId, userId);
        User user = find(userId);
        user.setActive(active);
        return UserResponse.from(users.save(user));
    }
    @RequiresRole(Role.ADMIN)
    @Atomic
    @AuditedAction(
            action = "USER_DELETED",
            target = "USER",
            id = "#userId",
            before = "@profileService.summary(#userId)"
    )
    public void deleteUser(Long adminId, Long userId) {

        checkNotSelf(adminId, userId);

        User user = find(userId);

        user.markAsDeleted();

        users.save(user);
    }

    private User find(Long userId) {
        return users.findById(userId)
                .filter(user -> !user.isDeleted())
                .orElseThrow(ProfileService::notFound);
    }

    /** So an admin cannot lock everyone out by demoting or deactivating themselves. */
    private static void checkNotSelf(Long adminId, Long userId) {
        if (Objects.equals(adminId, userId)) {
            throw new ApiException(HttpStatus.CONFLICT, "OWN_ACCOUNT",
                    "You cannot change your own role or status. Ask another admin.");
        }
    }

    private static void checkRoleDetails(Role role, CustomerType customerType, Long restaurantId) {
        if (role == Role.CUSTOMER && customerType == null) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "ROLE_DETAILS_MISSING",
                    "A customer needs customerType STUDENT or STAFF.");
        }
        if (role == Role.RESTAURANT_STAFF && restaurantId == null) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "ROLE_DETAILS_MISSING",
                    "Restaurant staff need a restaurantId.");
        }
    }
}
