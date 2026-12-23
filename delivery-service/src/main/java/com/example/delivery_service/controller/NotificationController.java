package com.example.delivery_service.controller;

import com.example.campusdashcommon.CurrentUser;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import com.example.delivery_service.dto.Contracts.NotificationResponse;
import com.example.delivery_service.dto.Contracts.OrderNotice;
import com.example.delivery_service.service.NotificationService;

import io.swagger.v3.oas.annotations.Operation;

import jakarta.validation.Valid;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/notifications")
public class NotificationController {

    private final NotificationService notifications;

    public NotificationController(NotificationService notifications) {
        this.notifications = notifications;
    }

    @PostMapping
    @Operation(summary = "Send the notifications of an order status change (FR-28, UC-17)",
            description = "Called by order-service on every status change. Notifies the customer, the restaurant "
                    + "and the courier, and returns the notifications created (empty if already notified).")
    public List<NotificationResponse> send(@Valid @RequestBody OrderNotice notice) {
        return notifications.notifyOrderStatus(notice);
    }

    @GetMapping
    @Operation(summary = "The caller's notifications, newest first (FR-30)")
    public List<NotificationResponse> list() {
        return notifications.listFor(CurrentUser.current());
    }

    @PutMapping("/{id}/read")
    @Operation(summary = "Mark one of the caller's notifications as read (FR-30)",
            description = "404 NOTIFICATION_NOT_FOUND when it does not exist or is not visible to the caller.")
    public NotificationResponse markRead(@PathVariable("id") Long id) {
        return notifications.markRead(id, CurrentUser.current());
    }
}
