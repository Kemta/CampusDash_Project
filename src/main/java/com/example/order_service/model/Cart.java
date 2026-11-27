package com.example.order_service.model;

import jakarta.persistence.*;
import java.util.ArrayList;
import java.util.List;

@Entity
@Table(name = "carts")
public class Cart {

    @Id
    public Long customerId;

    public Long restaurantId;

    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(
            name = "cart_items",
            joinColumns = @JoinColumn(name = "customer_id")
    )
    @OrderColumn(name = "item_position")
    public List<CartItem> items = new ArrayList<>();

    public Cart() {
    }

    public Cart(Long customerId) {
        this.customerId = customerId;
    }
}
