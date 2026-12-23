package com.example.restaurant_service.controller;

import com.example.campusdashcommon.RequiresRole;
import com.example.campusdashcommon.Role;
import com.example.restaurant_service.dto.RestaurantRequests.AvailabilityRequest;
import com.example.restaurant_service.dto.RestaurantRequests.MenuItemRequest;
import com.example.restaurant_service.model.MenuItem;
import com.example.restaurant_service.security.Actor;
import com.example.restaurant_service.service.MenuItemService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/restaurants/{restaurantId}/menu")
public class MenuItemController {

    private final MenuItemService menuItemService;

    public MenuItemController(MenuItemService menuItemService) {
        this.menuItemService = menuItemService;
    }

    @GetMapping
    public List<MenuItem> list(
            @PathVariable("restaurantId") Long restaurantId,
            @RequestParam(name = "search", required = false) String search,
            @RequestParam(name = "category", required = false) String category) {
        return menuItemService.list(restaurantId, search, category);
    }

    @RequiresRole({Role.RESTAURANT_STAFF, Role.ADMIN})
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public MenuItem add(
            @RequestHeader("X-User-Id") Long userId,
            @RequestHeader("X-Role") String role,
            @RequestHeader(value = "X-Restaurant-Id", required = false) Long staffRestaurantId,
            @PathVariable("restaurantId") Long restaurantId,
            @Valid @RequestBody MenuItemRequest body) {
        Actor.of(userId, role, staffRestaurantId).requireManagerOf(restaurantId);
        return menuItemService.add(restaurantId, body);
    }

    @RequiresRole({Role.RESTAURANT_STAFF, Role.ADMIN})
    @PutMapping("/{itemId}")
    public MenuItem update(
            @RequestHeader("X-User-Id") Long userId,
            @RequestHeader("X-Role") String role,
            @RequestHeader(value = "X-Restaurant-Id", required = false) Long staffRestaurantId,
            @PathVariable("restaurantId") Long restaurantId,
            @PathVariable("itemId") Long itemId,
            @Valid @RequestBody MenuItemRequest body) {
        Actor.of(userId, role, staffRestaurantId).requireManagerOf(restaurantId);
        return menuItemService.update(restaurantId, itemId, body);
    }

    @RequiresRole({Role.RESTAURANT_STAFF, Role.ADMIN})
    @DeleteMapping("/{itemId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(
            @RequestHeader("X-User-Id") Long userId,
            @RequestHeader("X-Role") String role,
            @RequestHeader(value = "X-Restaurant-Id", required = false) Long staffRestaurantId,
            @PathVariable("restaurantId") Long restaurantId,
            @PathVariable("itemId") Long itemId) {
        Actor.of(userId, role, staffRestaurantId).requireManagerOf(restaurantId);
        menuItemService.delete(restaurantId, itemId);
    }

    @RequiresRole({Role.RESTAURANT_STAFF, Role.ADMIN})
    @PatchMapping("/{itemId}/availability")
    public MenuItem setAvailability(
            @RequestHeader("X-User-Id") Long userId,
            @RequestHeader("X-Role") String role,
            @RequestHeader(value = "X-Restaurant-Id", required = false) Long staffRestaurantId,
            @PathVariable("restaurantId") Long restaurantId,
            @PathVariable("itemId") Long itemId,
            @RequestBody AvailabilityRequest body) {
        Actor.of(userId, role, staffRestaurantId).requireManagerOf(restaurantId);
        return menuItemService.setAvailability(restaurantId, itemId, body.available());
    }
}