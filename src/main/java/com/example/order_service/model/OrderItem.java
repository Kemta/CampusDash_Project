package com.example.order_service.model;

import jakarta.persistence.*;
import java.math.BigDecimal;

@Embeddable
public class OrderItem {

    public Long menuItemId;
    public String itemName;
    public int quantity;

    @Column(precision = 14, scale = 2)
    public BigDecimal unitPrice;

    public OrderItem() {
    }

    public OrderItem(
            Long menuItemId,
            String itemName,
            int quantity,
            BigDecimal unitPrice
    ) {
        this.menuItemId = menuItemId;
        this.itemName = itemName;
        this.quantity = quantity;
        this.unitPrice = unitPrice;
    }
}
