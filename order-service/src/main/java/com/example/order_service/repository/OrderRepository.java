package com.example.order_service.repository;

import java.time.LocalDateTime;
import com.example.order_service.model.Order;
import com.example.order_service.model.OrderStatus;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface OrderRepository
        extends JpaRepository<Order, Long> {

    List<Order> findByCustomerIdOrderByCreatedAtDesc(
            Long customerId
    );

    List<Order> findByRestaurantIdOrderByCreatedAtDesc(
            Long restaurantId
    );

    Optional<Order> findFirstByCustomerIdAndStatus(
            Long customerId,
            OrderStatus status
    );

    long countByRestaurantIdAndCreatedAtAfterAndStatusNot(
            Long restaurantId,
            LocalDateTime createdAt,
            OrderStatus status
    );
}
