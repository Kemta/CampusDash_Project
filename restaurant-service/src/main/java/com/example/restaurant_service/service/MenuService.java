package com.example.restaurant_service.service;

import com.example.restaurant_service.dto.Contracts.*;
import com.example.restaurant_service.model.MenuItem;
import com.example.restaurant_service.model.Restaurant;
import com.example.restaurant_service.repository.MenuItemRepository;
import com.example.restaurant_service.repository.RestaurantRepository;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;

@Service
public class MenuService {

    private final RestaurantRepository restaurantRepository;
    private final MenuItemRepository menuItemRepository;

    public MenuService(RestaurantRepository restaurantRepository,
                       MenuItemRepository menuItemRepository) {
        this.restaurantRepository = restaurantRepository;
        this.menuItemRepository = menuItemRepository;
    }

    /** FR-13: called by order-service before an order is placed. */
    public MenuValidationResponse validate(MenuValidationRequest request) {

        if (request.restaurantId() == null
                || request.items() == null
                || request.items().isEmpty()) {
            return new MenuValidationResponse(
                    false, List.of(), "Restaurant and items are required");
        }

        Restaurant restaurant =
                restaurantRepository.findById(request.restaurantId()).orElse(null);

        if (restaurant == null || !restaurant.active || !restaurant.open) {
            return new MenuValidationResponse(
                    false, List.of(), "Restaurant is closed or unavailable");
        }

        List<MenuPrice> prices = new ArrayList<>();

        for (ItemQuantity item : request.items()) {

            MenuItem menuItem = menuItemRepository
                    .findByIdAndRestaurantId(item.menuItemId(), restaurant.id)
                    .orElse(null);

            if (menuItem == null || !menuItem.available) {
                return new MenuValidationResponse(
                        false, List.of(),
                        "Menu item is unavailable: " + item.menuItemId());
            }

            prices.add(new MenuPrice(menuItem.id, menuItem.name, menuItem.price));
        }

        return new MenuValidationResponse(true, prices, "Items are available");
    }
}