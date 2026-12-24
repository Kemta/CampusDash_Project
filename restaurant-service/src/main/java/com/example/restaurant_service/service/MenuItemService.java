package com.example.restaurant_service.service;

import com.example.campusdashcommon.Atomic;
import com.example.campusdashcommon.AuditedAction;
import com.example.campusdashcommon.ApiException;
import com.example.restaurant_service.dto.RestaurantRequests.MenuItemRequest;
import com.example.restaurant_service.model.MenuItem;
import com.example.restaurant_service.model.Restaurant;
import com.example.restaurant_service.repository.MenuItemRepository;
import com.example.restaurant_service.repository.RestaurantRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import java.util.List;

@Service
public class MenuItemService {

    private static final String DESCRIBE = "@menuItemRepository.findById(#itemId).orElse(null)?.describe()";

    private final RestaurantRepository restaurantRepository;
    private final MenuItemRepository menuItemRepository;

    public MenuItemService(RestaurantRepository restaurantRepository,
                           MenuItemRepository menuItemRepository) {
        this.restaurantRepository = restaurantRepository;
        this.menuItemRepository = menuItemRepository;
    }

    /** FR-07: the menu with optional search (name) and category filter. */
    public List<MenuItem> list(Long restaurantId, String search, String category) {
        requireRestaurant(restaurantId);

        return menuItemRepository.findByRestaurantId(restaurantId).stream()
                .filter(item -> search == null || search.isBlank()
                        || item.name.toLowerCase().contains(search.trim().toLowerCase()))
                .filter(item -> category == null || category.isBlank()
                        || (item.category != null && item.category.equalsIgnoreCase(category.trim())))
                .toList();
    }

    /** FR-08 */
    @Atomic
    @AuditedAction(action = "MENU_ITEM_ADDED", target = "MENU_ITEM", id = "#result.id", after = "#result.describe()")
    public MenuItem add(Long restaurantId, MenuItemRequest request) {
        requireRestaurant(restaurantId);

        MenuItem item = new MenuItem();
        item.restaurantId = restaurantId;
        item.name = request.name().trim();
        item.category = request.category();
        item.price = request.price();
        item.available = request.available() == null || request.available();
        return menuItemRepository.save(item);
    }

    /** FR-08 */
    @Atomic
    @AuditedAction(action = "MENU_ITEM_UPDATED", target = "MENU_ITEM", id = "#itemId", before = DESCRIBE, after = "#result.describe()")
    public MenuItem update(Long restaurantId, Long itemId, MenuItemRequest request) {
        MenuItem item = requireItem(restaurantId, itemId);
        item.name = request.name().trim();
        item.category = request.category();
        item.price = request.price();
        if (request.available() != null) {
            item.available = request.available();
        }
        return menuItemRepository.save(item);
    }

    /** FR-08 */
    @Atomic
    @AuditedAction(action = "MENU_ITEM_REMOVED", target = "MENU_ITEM", id = "#itemId", before = DESCRIBE, after = "")
    public void delete(Long restaurantId, Long itemId) {
        menuItemRepository.delete(requireItem(restaurantId, itemId));
    }

    /** FR-09 */
    @Atomic
    @AuditedAction(action = "MENU_ITEM_AVAILABILITY_CHANGED", target = "MENU_ITEM", id = "#itemId", before = DESCRIBE, after = "#result.describe()")
    public MenuItem setAvailability(Long restaurantId, Long itemId, boolean available) {
        MenuItem item = requireItem(restaurantId, itemId);
        item.available = available;
        return menuItemRepository.save(item);
    }

    private Restaurant requireRestaurant(Long restaurantId) {
        return restaurantRepository.findById(restaurantId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND,
                        "RESTAURANT_NOT_FOUND", "Restaurant not found: " + restaurantId));
    }

    private MenuItem requireItem(Long restaurantId, Long itemId) {
        requireRestaurant(restaurantId);
        return menuItemRepository.findByIdAndRestaurantId(itemId, restaurantId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND,
                        "MENU_ITEM_NOT_FOUND", "Menu item not found: " + itemId));
    }
}