package com.example.delivery_service.service;

import com.example.campusdashcommon.CurrentUser;
import com.example.campusdashcommon.Role;
import com.example.delivery_service.repository.NotificationReadRepository;
import com.example.delivery_service.dto.Contracts.NotificationResponse;
import com.example.delivery_service.dto.Contracts.OrderNotice;
import com.example.delivery_service.model.CampusLocation;
import com.example.delivery_service.model.Delivery;
import com.example.delivery_service.model.LocationType;
import com.example.delivery_service.model.OrderStatus;
import com.example.delivery_service.model.RecipientType;
import com.example.delivery_service.repository.DeliveryRepository;
import com.example.delivery_service.repository.NotificationRepository;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import org.springframework.transaction.PlatformTransactionManager;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class NotificationServiceTest {

    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-12-13T12:00:00Z"), ZoneOffset.UTC);

    @Mock
    private NotificationRepository notifications;
    @Mock
    private NotificationReadRepository reads;
    @Mock
    private DeliveryRepository deliveries;

    private NotificationService service;

    @BeforeEach
    void setUp() {
        service = new NotificationService(notifications, reads, deliveries, CLOCK,
                mock(PlatformTransactionManager.class));
    }

    @Test
    void customerRestaurantAndCourierAreNotified() {
        when(deliveries.findByOrderReference("ref-100")).thenReturn(Optional.of(new Delivery(100L, "ref-100", 1L, 2L,
                new CampusLocation("Central Library", LocationType.LIBRARY, true), null, LocalDateTime.now(CLOCK))));
        when(notifications.saveAll(anyList())).thenAnswer(call -> call.getArgument(0));

        List<NotificationResponse> sent = service.notifyOrderStatus(
                new OrderNotice(100L, "ref-100", 1L, 2L, 30L, OrderStatus.OUT_FOR_DELIVERY));

        assertThat(sent).extracting(NotificationResponse::recipientType, NotificationResponse::recipientId)
                .containsExactly(tuple(RecipientType.USER, 1L), tuple(RecipientType.RESTAURANT, 2L),
                        tuple(RecipientType.USER, 30L));
        assertThat(sent).allSatisfy(notification -> {
            assertThat(notification.message()).isEqualTo("Order #100 is on the way to Central Library.");
            assertThat(notification.orderStatus()).isEqualTo(OrderStatus.OUT_FOR_DELIVERY);
        });
    }

    @Test
    void withoutACourierOnlyCustomerAndRestaurantAreNotified() {
        when(notifications.saveAll(anyList())).thenAnswer(call -> call.getArgument(0));

        List<NotificationResponse> sent = service.notifyOrderStatus(
                new OrderNotice(100L, "ref-100", 1L, 2L, null, OrderStatus.PLACED));

        assertThat(sent).hasSize(2).first().extracting(NotificationResponse::message)
                .isEqualTo("Order #100 has been placed.");
    }

    @Test
    void theSameStatusChangeIsNotifiedOnlyOnce() {
        when(notifications.existsByOrderReferenceAndOrderStatusAndRecipientTypeNot("ref-100", OrderStatus.DELIVERED,
                RecipientType.COURIERS)).thenReturn(true);

        assertThat(service.notifyOrderStatus(new OrderNotice(100L, "ref-100", 1L, 2L, 30L, OrderStatus.DELIVERED))).isEmpty();
        verify(notifications, never()).saveAll(any());
    }

    @Test
    void restaurantNotificationsAreOnlyForStaffOfThatRestaurant() {
        service.listFor(new CurrentUser(40L, Role.RESTAURANT_STAFF, 2L));
        service.listFor(new CurrentUser(1L, Role.CUSTOMER, null));

        verify(notifications).findVisibleTo(40L, 2L, false);
        verify(notifications).findVisibleTo(1L, null, false);
    }
}
