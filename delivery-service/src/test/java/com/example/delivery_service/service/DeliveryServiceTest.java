package com.example.delivery_service.service;

import com.example.campusdashcommon.ApiException;
import com.example.delivery_service.client.OrderServiceAdapter;
import com.example.delivery_service.dto.Contracts.CreateDeliveryRequest;
import com.example.delivery_service.dto.Contracts.DeliveryResponse;
import com.example.delivery_service.dto.Contracts.OrderNotice;
import com.example.delivery_service.model.CampusLocation;
import com.example.delivery_service.model.Delivery;
import com.example.delivery_service.model.DeliveryStatus;
import com.example.delivery_service.model.LocationType;
import com.example.delivery_service.model.OrderStatus;
import com.example.delivery_service.repository.DeliveryRepository;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.PlatformTransactionManager;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class DeliveryServiceTest {

    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-12-13T12:00:00Z"), ZoneOffset.UTC);
    private static final CampusLocation LIBRARY = new CampusLocation("Central Library", LocationType.LIBRARY, true);

    @Mock
    private DeliveryRepository deliveries;
    @Mock
    private CampusLocationService locations;
    @Mock
    private NotificationService notifications;
    @Mock
    private OrderServiceAdapter orderService;
    @Mock
    private PlatformTransactionManager transactionManager;

    private DeliveryService service;

    @BeforeEach
    void setUp() {
        service = new DeliveryService(deliveries, locations, notifications, orderService, CLOCK, transactionManager);
    }

    @Test
    void createsAPendingDeliveryForAReadyOrder() {
        when(deliveries.findByOrderReference("ref-100")).thenReturn(Optional.empty());
        when(locations.require(5L)).thenReturn(LIBRARY);
        when(deliveries.save(any(Delivery.class))).thenAnswer(call -> call.getArgument(0));

        DeliveryResponse created = service.create(new CreateDeliveryRequest(100L, "ref-100", 1L, 2L, 5L, null));

        assertThat(created.status()).isEqualTo(DeliveryStatus.PENDING);
        assertThat(created.location().name()).isEqualTo("Central Library");
        assertThat(created.createdAt()).isEqualTo(LocalDateTime.of(2026, 12, 13, 12, 0));
        verify(notifications).notifyCouriers(100L, "ref-100", "Central Library");
    }

    @Test
    void repeatedCreateReturnsTheExistingDelivery() {
        Delivery existing = delivery(7L);
        when(deliveries.findByOrderReference("ref-100")).thenReturn(Optional.of(existing));

        assertThat(service.create(new CreateDeliveryRequest(100L, "ref-100", 1L, 2L, 5L, null)).id()).isEqualTo(7L);
        verify(deliveries, never()).save(any());
        verifyNoInteractions(locations);
    }

    @Test
    void acceptCommitsTheAssignmentThenUpdatesTheOrderThenNotifies() {
        when(deliveries.findWithLocationById(7L)).thenReturn(Optional.of(delivery(7L)));

        DeliveryResponse accepted = service.accept(7L, 30L);

        assertThat(accepted.status()).isEqualTo(DeliveryStatus.ASSIGNED);
        assertThat(accepted.courierId()).isEqualTo(30L);
        InOrder order = inOrder(deliveries, orderService, notifications);
        order.verify(deliveries).flush();
        order.verify(orderService).updateOrderStatus(100L, OrderStatus.OUT_FOR_DELIVERY, 30L);
        order.verify(notifications).notifyOrderStatus(new OrderNotice(100L, "ref-100", 1L, 2L, 30L, OrderStatus.OUT_FOR_DELIVERY));
    }

    @Test
    void aConcurrentAcceptLosesWith409() {
        when(deliveries.findWithLocationById(7L)).thenReturn(Optional.of(delivery(7L)));
        doThrow(new ObjectOptimisticLockingFailureException(Delivery.class, 7L)).when(deliveries).flush();

        assertThatThrownBy(() -> service.accept(7L, 30L)).hasFieldOrPropertyWithValue("code",
                "DELIVERY_ALREADY_ASSIGNED");
        verifyNoInteractions(orderService, notifications);
    }

    @Test
    void whenOrderServiceFailsTheDeliveryIsReleased() {
        Delivery assignedCopy = delivery(7L);
        when(deliveries.findWithLocationById(7L)).thenReturn(Optional.of(delivery(7L)), Optional.of(assignedCopy));
        ApiException down = new ApiException(org.springframework.http.HttpStatus.SERVICE_UNAVAILABLE, "X", "down");
        doThrow(down).when(orderService).updateOrderStatus(100L, OrderStatus.OUT_FOR_DELIVERY, 30L);
        assignedCopy.assignCourier(30L, LocalDateTime.now(CLOCK));

        assertThatThrownBy(() -> service.accept(7L, 30L)).isSameAs(down);
        assertThat(assignedCopy.getStatus()).isEqualTo(DeliveryStatus.PENDING);
        assertThat(assignedCopy.getCourierId()).isNull();
        verifyNoInteractions(notifications);
    }

    @Test
    void repeatingAnAcceptNeverReleasesTheCouriersOwnDelivery() {
        Delivery mine = assigned(7L, 30L);
        when(deliveries.findWithLocationById(7L)).thenReturn(Optional.of(mine));
        doThrow(new IllegalStateException("down")).when(orderService)
                .updateOrderStatus(100L, OrderStatus.OUT_FOR_DELIVERY, 30L);

        assertThatThrownBy(() -> service.accept(7L, 30L)).hasMessage("down");
        assertThat(mine.isAssignedTo(30L)).isTrue();
    }

    @Test
    void onlyDeliveredCanBeSetThroughTheStatusUpdate() {
        assertThatThrownBy(() -> service.updateStatus(7L, DeliveryStatus.ASSIGNED, 30L))
                .hasFieldOrPropertyWithValue("code", "UNSUPPORTED_STATUS_UPDATE");
        verifyNoInteractions(deliveries, orderService);
    }

    @Test
    void deliverTellsOrderServiceBeforeSavingAndNotifies() {
        when(deliveries.findWithLocationById(7L)).thenReturn(Optional.of(assigned(7L, 30L)),
                Optional.of(assigned(7L, 30L)));

        DeliveryResponse delivered = service.updateStatus(7L, DeliveryStatus.DELIVERED, 30L);

        assertThat(delivered.status()).isEqualTo(DeliveryStatus.DELIVERED);
        InOrder order = inOrder(orderService, transactionManager, notifications);
        order.verify(orderService).updateOrderStatus(100L, OrderStatus.DELIVERED, 30L);
        order.verify(transactionManager).commit(any());
        order.verify(notifications).notifyOrderStatus(new OrderNotice(100L, "ref-100", 1L, 2L, 30L, OrderStatus.DELIVERED));
    }

    @Test
    void anotherCourierCannotDeliverAndOrderServiceIsNotCalled() {
        when(deliveries.findWithLocationById(7L)).thenReturn(Optional.of(assigned(7L, 30L)));

        assertThatThrownBy(() -> service.updateStatus(7L, DeliveryStatus.DELIVERED, 31L))
                .hasFieldOrPropertyWithValue("code", "NOT_ASSIGNED_COURIER");
        verifyNoInteractions(orderService, notifications);
    }

    @Test
    void ifOrderServiceRejectsDeliveryNothingIsSaved() {
        when(deliveries.findWithLocationById(7L)).thenReturn(Optional.of(assigned(7L, 30L)));
        doThrow(new IllegalStateException("rejected")).when(orderService)
                .updateOrderStatus(100L, OrderStatus.DELIVERED, 30L);

        assertThatThrownBy(() -> service.updateStatus(7L, DeliveryStatus.DELIVERED, 30L)).hasMessage("rejected");
        verify(deliveries, times(1)).findWithLocationById(7L);
        verifyNoInteractions(transactionManager, notifications);
    }

    @Test
    void unknownDeliveryIs404() {
        when(deliveries.findWithLocationById(7L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.accept(7L, 30L)).hasFieldOrPropertyWithValue("code", "DELIVERY_NOT_FOUND");
    }

    private static Delivery delivery(Long id) {
        Delivery delivery = new Delivery(100L, "ref-100", 1L, 2L, LIBRARY, null, LocalDateTime.now(CLOCK));
        ReflectionTestUtils.setField(delivery, "id", id);
        return delivery;
    }

    private static Delivery assigned(Long id, Long courierId) {
        Delivery delivery = delivery(id);
        delivery.assignCourier(courierId, LocalDateTime.now(CLOCK));
        return delivery;
    }
}
