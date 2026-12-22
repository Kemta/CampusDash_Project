package com.example.user_service.controller;

import com.example.user_service.dto.Contracts.LoginRequest;
import com.example.user_service.dto.Contracts.LoginResponse;
import com.example.user_service.dto.Contracts.RegisterRequest;
import com.example.user_service.dto.Contracts.UserResponse;
import com.example.user_service.service.AuthService;

import io.swagger.v3.oas.annotations.Operation;

import jakarta.validation.Valid;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** The only endpoints that work without a token. */
@RestController
@RequestMapping("/api/auth")
public class AuthController {

    private final AuthService auth;

    public AuthController(AuthService auth) {
        this.auth = auth;
    }

    @PostMapping("/register")
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Create a customer account (FR-01)",
            description = "409 CAMPUS_ID_TAKEN or EMAIL_TAKEN when the account already exists.")
    public UserResponse register(@Valid @RequestBody RegisterRequest request) {
        return auth.register(request);
    }

    @PostMapping("/login")
    @Operation(summary = "Log in and get a token (FR-02)",
            description = "401 INVALID_CREDENTIALS for a wrong campus ID or password.")
    public LoginResponse login(@Valid @RequestBody LoginRequest request) {
        return auth.login(request);
    }
}
