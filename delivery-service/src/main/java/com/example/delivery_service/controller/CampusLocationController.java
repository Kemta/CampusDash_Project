package com.example.delivery_service.controller;

import com.example.delivery_service.dto.Contracts.LocationRequest;
import com.example.delivery_service.dto.Contracts.LocationResponse;
import com.example.delivery_service.security.Actor;
import com.example.delivery_service.security.Role;
import com.example.delivery_service.service.CampusLocationService;

import io.swagger.v3.oas.annotations.Operation;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/** Campus delivery locations (FR-29): everyone can read them, only the admin changes them. */
@RestController
@RequestMapping("/api/locations")
public class CampusLocationController {

    private final CampusLocationService locations;

    public CampusLocationController(CampusLocationService locations) {
        this.locations = locations;
    }

    @GetMapping
    @Operation(summary = "All campus delivery locations, by name (check 'active' before offering one)")
    public List<LocationResponse> list() {
        return locations.list();
    }

    @GetMapping("/{id}")
    @Operation(summary = "One campus location", description = "Used by order-service to validate an order's "
            + "delivery location.")
    public LocationResponse get(@PathVariable("id") Long id) {
        return locations.get(id);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Add a campus location. ADMIN.")
    public LocationResponse create(@Valid @RequestBody LocationRequest body, HttpServletRequest request) {
        Actor.from(request).requireRole(Role.ADMIN);
        return locations.create(body);
    }

    @PutMapping("/{id}")
    @Operation(summary = "Change a campus location. ADMIN.",
            description = "\"active\": false takes the location out of use for new deliveries.")
    public LocationResponse update(@PathVariable("id") Long id, @Valid @RequestBody LocationRequest body,
                                   HttpServletRequest request) {
        Actor.from(request).requireRole(Role.ADMIN);
        return locations.update(id, body);
    }
}
