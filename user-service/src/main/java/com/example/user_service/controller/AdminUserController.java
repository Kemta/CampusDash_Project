package com.example.user_service.controller;

import com.example.campusdashcommon.CurrentUser;
import com.example.campusdashcommon.Role;
import com.example.user_service.dto.Contracts.ChangeRoleRequest;
import com.example.user_service.dto.Contracts.CreateUserRequest;
import com.example.user_service.dto.Contracts.StatusRequest;
import com.example.user_service.dto.Contracts.UserResponse;
import com.example.user_service.service.AdminUserService;
import org.springframework.web.bind.annotation.DeleteMapping;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.enums.ParameterIn;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/** User management (FR-31). ADMIN only: checked by SecurityAspect through @RequiresRole in AdminUserService. */
@RestController
@RequestMapping("/api/admin/users")
public class AdminUserController {

    private final AdminUserService admin;

    public AdminUserController(AdminUserService admin) {
        this.admin = admin;
    }

    @GetMapping
    @Operation(summary = "All users, or only those with ?role=. ADMIN.")
    @Parameter(in = ParameterIn.HEADER, name = CurrentUser.USER_ID_HEADER, required = true, example = "1")
    @Parameter(in = ParameterIn.HEADER, name = CurrentUser.ROLE_HEADER, required = true, example = "ADMIN")
    public List<UserResponse> list(@RequestParam(name = "role", required = false) Role role) {
        return admin.list(role);
    }

    @GetMapping("/{id}")
    @Operation(summary = "One user. ADMIN.")
    @Parameter(in = ParameterIn.HEADER, name = CurrentUser.USER_ID_HEADER, required = true, example = "1")
    @Parameter(in = ParameterIn.HEADER, name = CurrentUser.ROLE_HEADER, required = true, example = "ADMIN")
    public UserResponse get(@PathVariable("id") Long id) {
        return admin.get(id);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Create a user with any role. ADMIN.",
            description = "customerType is needed for CUSTOMER, restaurantId for RESTAURANT_STAFF.")
    @Parameter(in = ParameterIn.HEADER, name = CurrentUser.USER_ID_HEADER, required = true, example = "1")
    @Parameter(in = ParameterIn.HEADER, name = CurrentUser.ROLE_HEADER, required = true, example = "ADMIN")
    public UserResponse create(@Valid @RequestBody CreateUserRequest body) {
        return admin.create(body);
    }

    @PutMapping("/{id}/role")
    @Operation(summary = "Change a user's role. ADMIN.",
            description = "Takes effect at the user's next login. 409 OWN_ACCOUNT for your own account.")
    @Parameter(in = ParameterIn.HEADER, name = CurrentUser.USER_ID_HEADER, required = true, example = "1")
    @Parameter(in = ParameterIn.HEADER, name = CurrentUser.ROLE_HEADER, required = true, example = "ADMIN")
    public UserResponse changeRole(@PathVariable("id") Long id, @Valid @RequestBody ChangeRoleRequest body,
                                   HttpServletRequest request) {
        return admin.changeRole(CurrentUser.from(request).userId(), id, body);
    }

    @PutMapping("/{id}/status")
    @Operation(summary = "Deactivate or reactivate a user. ADMIN.",
            description = "Body {\"active\": false}. A deactivated user cannot log in.")
    @Parameter(in = ParameterIn.HEADER, name = CurrentUser.USER_ID_HEADER, required = true, example = "1")
    @Parameter(in = ParameterIn.HEADER, name = CurrentUser.ROLE_HEADER, required = true, example = "ADMIN")
    public UserResponse setStatus(@PathVariable("id") Long id, @Valid @RequestBody StatusRequest body,
                                  HttpServletRequest request) {
        return admin.setActive(CurrentUser.from(request).userId(), id, body.active());
    }
    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(
            summary = "Delete a user account. ADMIN only."
    )
    @Parameter(
            in = ParameterIn.HEADER,
            name = CurrentUser.USER_ID_HEADER,
            required = true,
            example = "1"
    )
    @Parameter(
            in = ParameterIn.HEADER,
            name = CurrentUser.ROLE_HEADER,
            required = true,
            example = "ADMIN"
    )
    public void deleteUser(
            @PathVariable("id") Long id,
            HttpServletRequest request) {

        admin.deleteUser(CurrentUser.from(request).userId(), id);
    }
}
