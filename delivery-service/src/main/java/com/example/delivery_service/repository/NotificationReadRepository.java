package com.example.delivery_service.repository;

import com.example.delivery_service.model.NotificationRead;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface NotificationReadRepository extends JpaRepository<NotificationRead, Long> {

    List<NotificationRead> findByUserId(Long userId);

    boolean existsByNotificationIdAndUserId(Long notificationId, Long userId);
}
