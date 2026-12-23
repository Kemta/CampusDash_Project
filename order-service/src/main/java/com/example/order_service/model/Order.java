package com.example.order_service.model;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

@Entity(name = "FoodOrder")
@Table(name = "customer_orders")
public class Order {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    public Long id;

    // Identifies the order in the other services. Unlike the id, it can never
    // be given to a second order, even if a database is deleted.
    @Column(nullable = false, unique = true, updatable = false, length = 36)
    public String reference = UUID.randomUUID().toString();

    @Version
    public Long version;

    public Long customerId;

    public Long restaurantId;

    public Long locationId;

    public Long courierId;

    public String couponCode;

    public String pricingMessage;

    // one payment belongs to one order
    @Column(unique = true)
    public String paymentId;

    public String rejectionReason;

    @Column(precision = 14, scale = 2)
    public BigDecimal subtotal;

    @Column(precision = 14, scale = 2)
    public BigDecimal discount;

    @Column(precision = 14, scale = 2)
    public BigDecimal deliveryFee;

    @Column(precision = 14, scale = 2)
    public BigDecimal total;

    @Enumerated(EnumType.STRING)
    public OrderStatus status;

    public LocalDateTime scheduledTime;

    public LocalDateTime createdAt;

    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(
            name = "order_items",
            joinColumns = @JoinColumn(name = "order_id")
    )
    @OrderColumn(name = "item_position")
    public List<OrderItem> items = new ArrayList<>();

    public Order() {
    }
}
