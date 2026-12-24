package com.example.order_service.service;

import com.example.campusdashcommon.RecentOrders;
import com.example.order_service.model.OrderStatus;
import com.example.order_service.repository.OrderRepository;

import org.springframework.stereotype.Component;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;

/** Lets ThrottlingAspect count the accepted orders in the database, shared by all instances (NFR-04). */
@Component
public class DatabaseRecentOrders implements RecentOrders {

    private final OrderRepository orders;

    public DatabaseRecentOrders(OrderRepository orders) {
        this.orders = orders;
    }

    @Override
    public long countSince(String restaurantId, Instant since) {
        return orders.countByRestaurantIdAndCreatedAtAfterAndStatusNot(
                Long.valueOf(restaurantId),
                LocalDateTime.ofInstant(since, ZoneId.systemDefault()),
                OrderStatus.PENDING_PAYMENT
        );
    }
}
