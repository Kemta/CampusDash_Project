package com.example.order_service.model;

import jakarta.persistence.Embeddable;

@Embeddable
public class CartItem {

    public Long menuItemId;
    public int quantity;

    public CartItem() {
    }

    public CartItem(Long menuItemId, int quantity) {
        this.menuItemId = menuItemId;
        this.quantity = quantity;
    }
}
