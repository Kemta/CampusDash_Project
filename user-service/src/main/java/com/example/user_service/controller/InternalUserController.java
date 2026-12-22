package com.example.user_service.controller;

import com.example.user_service.dto.Contracts.UserSummary;
import com.example.user_service.service.ProfileService;

import io.swagger.v3.oas.annotations.Operation;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * For other CampusDash services only. The API Gateway does not route {@code /api/internal/**}, so outside
 * clients cannot call it.
 */
@RestController
@RequestMapping("/api/internal/users")
public class InternalUserController {

    private final ProfileService profiles;

    public InternalUserController(ProfileService profiles) {
        this.profiles = profiles;
    }

    @GetMapping("/{id}")
    @Operation(summary = "Role and student status of a user (internal)",
            description = "For example for the student discount (FR-22): \"student\" is true for a STUDENT customer.")
    public UserSummary summary(@PathVariable("id") Long id) {
        return profiles.summary(id);
    }
}
