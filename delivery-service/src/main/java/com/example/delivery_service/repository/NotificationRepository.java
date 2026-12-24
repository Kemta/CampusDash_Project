package com.example.delivery_service.repository;

import com.example.delivery_service.model.RecipientType;
import com.example.delivery_service.model.Notification;
import com.example.delivery_service.model.OrderStatus;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface NotificationRepository extends JpaRepository<Notification, Long> {

    /** {@code other}: COURIERS, whose notice of a READY order is not the notification of the status change. */
    boolean existsByOrderReferenceAndOrderStatusAndRecipientTypeNot(String orderReference, OrderStatus orderStatus,
                                                                    RecipientType other);

    /** A user's own notifications plus those of their restaurant (staff) or for all couriers; newest first. */
    @Query("""
            select n from Notification n
            where (n.recipientType = com.example.delivery_service.model.RecipientType.USER
                   and n.recipientId = :userId)
               or (n.recipientType = com.example.delivery_service.model.RecipientType.RESTAURANT
                   and n.recipientId = :restaurantId)
               or (n.recipientType = com.example.delivery_service.model.RecipientType.COURIERS
                   and :courier = true)
            order by n.sentAt desc, n.id desc""")
    List<Notification> findVisibleTo(@Param("userId") Long userId, @Param("restaurantId") Long restaurantId,
                                     @Param("courier") boolean courier);
}
