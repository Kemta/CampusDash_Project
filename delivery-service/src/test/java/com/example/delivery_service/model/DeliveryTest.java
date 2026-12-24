package com.example.delivery_service.model;

import com.example.campusdashcommon.ApiException;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class DeliveryTest {

    private static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 13, 12, 0);

    @Test
    void goesFromPendingToAssignedToDelivered() {
        Delivery delivery = newDelivery();
        assertThat(delivery.getStatus()).isEqualTo(DeliveryStatus.PENDING);

        delivery.assignCourier(30L, NOW);
        assertThat(delivery.getStatus()).isEqualTo(DeliveryStatus.ASSIGNED);
        assertThat(delivery.getCourierId()).isEqualTo(30L);

        delivery.markDelivered(30L, NOW.plusMinutes(15));
        assertThat(delivery.getStatus()).isEqualTo(DeliveryStatus.DELIVERED);
        assertThat(delivery.getDeliveredAt()).isEqualTo(NOW.plusMinutes(15));
    }

    @Test
    void anAssignedDeliveryCannotBeAcceptedAgain() {
        Delivery delivery = newDelivery();
        delivery.assignCourier(30L, NOW);

        assertThatThrownBy(() -> delivery.assignCourier(31L, NOW))
                .isInstanceOfSatisfying(ApiException.class, ex -> {
                    assertThat(ex.getStatus()).isEqualTo(HttpStatus.CONFLICT);
                    assertThat(ex.getCode()).isEqualTo("DELIVERY_ALREADY_ASSIGNED");
                });
        assertThat(delivery.getCourierId()).isEqualTo(30L);
    }

    @Test
    void onlyTheAssignedCourierDeliversAndOnlyOnce() {
        Delivery delivery = newDelivery();
        assertThatThrownBy(() -> delivery.markDelivered(30L, NOW))
                .hasFieldOrPropertyWithValue("code", "NOT_ASSIGNED_COURIER");

        delivery.assignCourier(30L, NOW);
        assertThatThrownBy(() -> delivery.markDelivered(31L, NOW))
                .hasFieldOrPropertyWithValue("code", "NOT_ASSIGNED_COURIER");

        delivery.markDelivered(30L, NOW);
        assertThatThrownBy(() -> delivery.markDelivered(30L, NOW))
                .hasFieldOrPropertyWithValue("code", "INVALID_DELIVERY_STATUS");
    }

    @Test
    void releasingMakesTheRequestAvailableAgain() {
        Delivery delivery = newDelivery();
        delivery.assignCourier(30L, NOW);

        delivery.releaseAssignment();

        assertThat(delivery.getStatus()).isEqualTo(DeliveryStatus.PENDING);
        assertThat(delivery.getCourierId()).isNull();
        assertThat(delivery.getAssignedAt()).isNull();
    }

    private static Delivery newDelivery() {
        return new Delivery(100L, "ref-100", 1L, 2L, new CampusLocation("Central Library", LocationType.LIBRARY, true), null, NOW);
    }
}
