package com.example.restaurant_service.model;

import jakarta.persistence.*;

import java.math.BigDecimal;

@Entity
@Table(name = "menu_items")
public class MenuItem {

    // ids start at 101 so they match the mock menu in order-service (101, 102, 103)
    @Id
    @GeneratedValue(strategy = GenerationType.SEQUENCE, generator = "menu_item_seq")
    @SequenceGenerator(name = "menu_item_seq", sequenceName = "menu_item_seq",
            initialValue = 101, allocationSize = 1)
    public Long id;

    @Column(name = "restaurant_id", nullable = false)
    public Long restaurantId;

    @Column(nullable = false)
    public String name;

    public String category;

    @Column(nullable = false, precision = 10, scale = 2)
    public BigDecimal price;

    // FR-09
    @Column(nullable = false)
    public boolean available;

    /** For the audit log. */
    public String describe() {
        return "restaurantId=" + restaurantId + ", name=" + name + ", category=" + category
                + ", price=" + price + ", available=" + available;
    }
}
