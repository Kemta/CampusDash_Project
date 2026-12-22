package com.example.user_service.controller;

import com.example.campusdashcommon.CurrentUser;
import com.example.user_service.dto.Contracts.ChangePasswordRequest;
import com.example.user_service.dto.Contracts.UpdateProfileRequest;
import com.example.user_service.dto.Contracts.UserResponse;
import com.example.user_service.service.ProfileService;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.enums.ParameterIn;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** The logged-in user's own profile (FR-04). The user is always taken from the token, never from the URL. */
@RestController
@RequestMapping("/api/users/me")
public class ProfileController {

    private final ProfileService profiles;

    public ProfileController(ProfileService profiles) {
        this.profiles = profiles;
    }

    @GetMapping
    @Operation(summary = "My profile (FR-04)")
    @Parameter(in = ParameterIn.HEADER, name = CurrentUser.USER_ID_HEADER, required = true, example = "1")
    @Parameter(in = ParameterIn.HEADER, name = CurrentUser.ROLE_HEADER, required = true, example = "CUSTOMER")
    public UserResponse get(HttpServletRequest request) {
        return profiles.get(CurrentUser.from(request).userId());
    }

    @PutMapping
    @Operation(summary = "Change my name and email (FR-04)")
    @Parameter(in = ParameterIn.HEADER, name = CurrentUser.USER_ID_HEADER, required = true, example = "1")
    @Parameter(in = ParameterIn.HEADER, name = CurrentUser.ROLE_HEADER, required = true, example = "CUSTOMER")
    public UserResponse update(@Valid @RequestBody UpdateProfileRequest body, HttpServletRequest request) {
        return profiles.update(CurrentUser.from(request).userId(), body);
    }

    @PutMapping("/password")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Change my password", description = "400 WRONG_PASSWORD when currentPassword is wrong.")
    @Parameter(in = ParameterIn.HEADER, name = CurrentUser.USER_ID_HEADER, required = true, example = "1")
    @Parameter(in = ParameterIn.HEADER, name = CurrentUser.ROLE_HEADER, required = true, example = "CUSTOMER")
    public void changePassword(@Valid @RequestBody ChangePasswordRequest body, HttpServletRequest request) {
        profiles.changePassword(CurrentUser.from(request).userId(), body);
    }
}
