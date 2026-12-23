package com.example.restaurant_service;

import com.example.restaurant_service.model.MenuItem;
import com.example.restaurant_service.model.Restaurant;
import com.example.restaurant_service.repository.MenuItemRepository;
import com.example.restaurant_service.repository.RestaurantRepository;
import org.springframework.boot.CommandLineRunner;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;

/** Sample data. Restaurant 1 and items 101-103 match order-service's mock menu. */
@Component
public class DataSeeder implements CommandLineRunner {

    private final RestaurantRepository restaurantRepository;
    private final MenuItemRepository menuItemRepository;

    public DataSeeder(RestaurantRepository restaurantRepository,
                      MenuItemRepository menuItemRepository) {
        this.restaurantRepository = restaurantRepository;
        this.menuItemRepository = menuItemRepository;
    }

    @Override
    public void run(String... args) {

        if (restaurantRepository.count() > 0) {
            return;
        }

        Restaurant cafeteria = new Restaurant();
        cafeteria.name = "Campus Cafeteria";
        cafeteria.description = "Sandwiches, snacks and drinks";
        cafeteria.location = "Student Center, ground floor";
        cafeteria.open = true;
        cafeteria.active = true;
        cafeteria = restaurantRepository.save(cafeteria);

        // saved in this order, so the ids are 101, 102, 103
        menuItemRepository.save(item(cafeteria.id, "Chicken Sandwich", "Sandwiches", "60.00"));
        menuItemRepository.save(item(cafeteria.id, "French Fries", "Sides", "25.00"));
        menuItemRepository.save(item(cafeteria.id, "Orange Juice", "Drinks", "20.00"));
    }

    private MenuItem item(Long restaurantId, String name, String category, String price) {
        MenuItem menuItem = new MenuItem();
        menuItem.restaurantId = restaurantId;
        menuItem.name = name;
        menuItem.category = category;
        menuItem.price = new BigDecimal(price);
        menuItem.available = true;
        return menuItem;
    }
}