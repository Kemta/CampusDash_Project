package com.example.restaurant_service.service;

import com.example.restaurant_service.dto.Contracts.ItemQuantity;
import com.example.restaurant_service.dto.Contracts.MenuValidationRequest;
import com.example.restaurant_service.dto.Contracts.MenuValidationResponse;
import com.example.restaurant_service.model.MenuItem;
import com.example.restaurant_service.model.Restaurant;
import com.example.restaurant_service.repository.MenuItemRepository;
import com.example.restaurant_service.repository.RestaurantRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class MenuServiceTest {

    private RestaurantRepository restaurantRepository;
    private MenuItemRepository menuItemRepository;
    private MenuService service;

    @BeforeEach
    void setUp() {
        restaurantRepository = mock(RestaurantRepository.class);
        menuItemRepository = mock(MenuItemRepository.class);
        service = new MenuService(restaurantRepository, menuItemRepository);
    }

    private Restaurant restaurant(boolean open, boolean active) {
        Restaurant restaurant = new Restaurant();
        restaurant.id = 1L;
        restaurant.name = "Campus Cafeteria";
        restaurant.open = open;
        restaurant.active = active;
        when(restaurantRepository.findById(1L)).thenReturn(Optional.of(restaurant));
        return restaurant;
    }

    private void menuItem(long id, String name, String price, boolean available) {
        MenuItem item = new MenuItem();
        item.id = id;
        item.restaurantId = 1L;
        item.name = name;
        item.price = new BigDecimal(price);
        item.available = available;
        when(menuItemRepository.findByIdAndRestaurantId(id, 1L)).thenReturn(Optional.of(item));
    }

    private MenuValidationRequest request(long... itemIds) {
        List<ItemQuantity> items = new java.util.ArrayList<>();
        for (long id : itemIds) {
            items.add(new ItemQuantity(id, 1));
        }
        return new MenuValidationRequest(1L, items);
    }

    @Test
    void availableItemsAreValidAndPriced() {
        restaurant(true, true);
        menuItem(101, "Chicken Sandwich", "60.00", true);
        menuItem(103, "Orange Juice", "20.00", true);

        MenuValidationResponse result = service.validate(request(101, 103));

        assertThat(result.valid()).isTrue();
        assertThat(result.items()).hasSize(2);
        assertThat(result.items().get(0).name()).isEqualTo("Chicken Sandwich");
        assertThat(result.items().get(0).unitPrice()).isEqualByComparingTo("60.00");
    }

    @Test
    void closedRestaurantIsNotValid() {
        restaurant(false, true);

        MenuValidationResponse result = service.validate(request(101));

        assertThat(result.valid()).isFalse();
        assertThat(result.message()).isEqualTo("Restaurant is closed or unavailable");
    }

    @Test
    void deactivatedRestaurantIsNotValid() {
        restaurant(true, false);

        assertThat(service.validate(request(101)).valid()).isFalse();
    }

    @Test
    void unknownRestaurantIsNotValid() {
        when(restaurantRepository.findById(1L)).thenReturn(Optional.empty());

        MenuValidationResponse result = service.validate(request(101));

        assertThat(result.valid()).isFalse();
        assertThat(result.message()).isEqualTo("Restaurant is closed or unavailable");
    }

    @Test
    void unavailableItemIsNotValid() {
        restaurant(true, true);
        menuItem(104, "Burger", "75.50", false);

        MenuValidationResponse result = service.validate(request(104));

        assertThat(result.valid()).isFalse();
        assertThat(result.message()).isEqualTo("Menu item is unavailable: 104");
    }

    @Test
    void unknownItemIsNotValid() {
        restaurant(true, true);

        MenuValidationResponse result = service.validate(request(999));

        assertThat(result.valid()).isFalse();
        assertThat(result.message()).isEqualTo("Menu item is unavailable: 999");
    }

    @Test
    void emptyItemListIsNotValid() {
        MenuValidationResponse result =
                service.validate(new MenuValidationRequest(1L, List.of()));

        assertThat(result.valid()).isFalse();
        assertThat(result.message()).isEqualTo("Restaurant and items are required");
    }
}