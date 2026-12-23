package com.example.restaurant_service.service;

import com.example.campusdashcommon.Atomic;
import com.example.campusdashcommon.AuditedAction;
import com.example.campusdashcommon.ApiException;
import com.example.restaurant_service.dto.RestaurantRequests.RestaurantRequest;
import com.example.restaurant_service.model.Restaurant;
import com.example.restaurant_service.repository.RestaurantRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import java.util.List;

@Service
public class RestaurantService {

    private static final String DESCRIBE = "@restaurantRepository.findById(#id).orElse(null)?.describe()";

    private final RestaurantRepository restaurantRepository;

    public RestaurantService(RestaurantRepository restaurantRepository) {
        this.restaurantRepository = restaurantRepository;
    }

    /** FR-06: active restaurants, each with its open flag. */
    public List<Restaurant> list() {
        return restaurantRepository.findByActiveTrue();
    }

    public Restaurant get(Long id) {
        return restaurantRepository.findById(id)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND,
                        "RESTAURANT_NOT_FOUND", "Restaurant not found: " + id));
    }

    /** FR-11: a new restaurant starts closed until its staff open it. */
    @Atomic
    @AuditedAction(action = "RESTAURANT_CREATED", target = "RESTAURANT", id = "#result.id", after = "#result.describe()")
    public Restaurant create(RestaurantRequest request) {
        Restaurant restaurant = new Restaurant();
        restaurant.name = request.name().trim();
        restaurant.description = request.description();
        restaurant.location = request.location();
        restaurant.open = false;
        restaurant.active = true;
        return restaurantRepository.save(restaurant);
    }

    @Atomic
    @AuditedAction(action = "RESTAURANT_UPDATED", target = "RESTAURANT", id = "#id", before = DESCRIBE,
            after = "#result.describe()")
    public Restaurant update(Long id, RestaurantRequest request) {
        Restaurant restaurant = get(id);
        restaurant.name = request.name().trim();
        restaurant.description = request.description();
        if (request.location() != null) {
            restaurant.location = request.location();
        }
        return restaurantRepository.save(restaurant);
    }

    /** FR-11: deactivate, the restaurant is not deleted. */
    @Atomic
    @AuditedAction(action = "RESTAURANT_DEACTIVATED", target = "RESTAURANT", id = "#id", before = DESCRIBE,
            after = DESCRIBE)
    public void deactivate(Long id) {
        Restaurant restaurant = get(id);
        restaurant.active = false;
        restaurant.open = false;
        restaurantRepository.save(restaurant);
    }

    /** FR-10 */
    @Atomic
    @AuditedAction(action = "RESTAURANT_OPEN_CHANGED", target = "RESTAURANT", id = "#id", before = DESCRIBE,
            after = "#result.describe()")
    public Restaurant setOpen(Long id, boolean open) {
        Restaurant restaurant = get(id);
        if (open && !restaurant.active) {
            throw new ApiException(HttpStatus.CONFLICT, "RESTAURANT_INACTIVE",
                    "A deactivated restaurant cannot be opened.");
        }
        restaurant.open = open;
        return restaurantRepository.save(restaurant);
    }
}