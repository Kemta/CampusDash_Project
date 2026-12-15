package com.example.delivery_service.repository;

import com.example.delivery_service.model.Notification;
import com.example.delivery_service.model.OrderStatus;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface NotificationRepository extends JpaRepository<Notification, Long> {

    boolean existsByOrderIdAndOrderStatus(Long orderId, OrderStatus orderStatus);

    /** A user's own notifications plus, for restaurant staff, those of their restaurant; newest first. */
    @Query("""
            select n from Notification n
            where (n.recipientType = com.example.delivery_service.model.RecipientType.USER
                   and n.recipientId = :userId)
               or (n.recipientType = com.example.delivery_service.model.RecipientType.RESTAURANT
                   and n.recipientId = :restaurantId)
            order by n.sentAt desc, n.id desc""")
    List<Notification> findVisibleTo(@Param("userId") Long userId, @Param("restaurantId") Long restaurantId);
}
