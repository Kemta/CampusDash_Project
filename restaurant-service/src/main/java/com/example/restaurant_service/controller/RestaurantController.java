package com.example.restaurant_service.controller;

import com.example.restaurant_service.dto.RestaurantRequests.RestaurantRequest;
import com.example.restaurant_service.model.Restaurant;
import com.example.restaurant_service.security.Actor;
import com.example.restaurant_service.security.Role;
import com.example.restaurant_service.service.RestaurantService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/restaurants")
public class RestaurantController {

    private final RestaurantService restaurantService;

    public RestaurantController(RestaurantService restaurantService) {
        this.restaurantService = restaurantService;
    }

    @GetMapping
    public List<Restaurant> list() {
        return restaurantService.list();
    }

    @GetMapping("/{id}")
    public Restaurant get(@PathVariable("id") Long id) {
        return restaurantService.get(id);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public Restaurant create(
            @RequestHeader("X-User-Id") Long userId,
            @RequestHeader("X-Role") String role,
            @Valid @RequestBody RestaurantRequest body) {
        Actor.of(userId, role, null).requireRole(Role.ADMIN);
        return restaurantService.create(body);
    }

    @PutMapping("/{id}")
    public Restaurant update(
            @RequestHeader("X-User-Id") Long userId,
            @RequestHeader("X-Role") String role,
            @PathVariable("id") Long id,
            @Valid @RequestBody RestaurantRequest body) {
        Actor.of(userId, role, null).requireRole(Role.ADMIN);
        return restaurantService.update(id, body);
    }

    /** Deactivates the restaurant (it is not deleted). */
    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deactivate(
            @RequestHeader("X-User-Id") Long userId,
            @RequestHeader("X-Role") String role,
            @PathVariable("id") Long id) {
        Actor.of(userId, role, null).requireRole(Role.ADMIN);
        restaurantService.deactivate(id);
    }

    @PatchMapping("/{id}/open")
    public Restaurant open(
            @RequestHeader("X-User-Id") Long userId,
            @RequestHeader("X-Role") String role,
            @RequestHeader(value = "X-Restaurant-Id", required = false) Long staffRestaurantId,
            @PathVariable("id") Long id) {
        Actor.of(userId, role, staffRestaurantId).requireManagerOf(id);
        return restaurantService.setOpen(id, true);
    }

    @PatchMapping("/{id}/close")
    public Restaurant close(
            @RequestHeader("X-User-Id") Long userId,
            @RequestHeader("X-Role") String role,
            @RequestHeader(value = "X-Restaurant-Id", required = false) Long staffRestaurantId,
            @PathVariable("id") Long id) {
        Actor.of(userId, role, staffRestaurantId).requireManagerOf(id);
        return restaurantService.setOpen(id, false);
    }
}