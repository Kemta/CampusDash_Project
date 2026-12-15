package com.example.delivery_service.repository;

import com.example.delivery_service.model.CampusLocation;
import com.example.delivery_service.model.Delivery;
import com.example.delivery_service.model.DeliveryStatus;
import com.example.delivery_service.model.LocationType;
import com.example.delivery_service.model.Notification;
import com.example.delivery_service.model.OrderStatus;
import com.example.delivery_service.model.RecipientType;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Runs the real Flyway migration (h2) with Hibernate schema validation, then checks optimistic locking, the unique
 * constraints and the notification visibility query.
 */
@DataJpaTest
@ActiveProfiles("h2")
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class RepositoryTest {

    private static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 13, 12, 0);

    @Autowired
    private DeliveryRepository deliveries;
    @Autowired
    private CampusLocationRepository locations;
    @Autowired
    private NotificationRepository notifications;

    @AfterEach
    void cleanUp() {
        notifications.deleteAll();
        deliveries.deleteAll();
        locations.findAll().stream().filter(location -> location.getName().startsWith("Test "))
                .forEach(locations::delete);
    }

    @Test
    void sampleLocationsAreLoadedByFlyway() {
        assertThat(locations.findAllByOrderByNameAsc()).extracting(CampusLocation::getName)
                .contains("Central Library", "Lecture Hall A");
    }

    @Test
    void secondConcurrentAssignmentFailsWithOptimisticLock() {
        CampusLocation location = locations.save(new CampusLocation("Test Hall", LocationType.LECTURE_HALL, true));
        Long id = deliveries.save(new Delivery(500L, 1L, 2L, location, null, NOW)).getId();

        // Both couriers read the PENDING delivery (version 0)...
        Delivery seenByFirst = deliveries.findById(id).orElseThrow();
        Delivery seenBySecond = deliveries.findById(id).orElseThrow();
        // ...the first one saves its assignment...
        seenByFirst.assignCourier(30L, NOW);
        deliveries.saveAndFlush(seenByFirst);
        // ...so the second one, still holding version 0, fails.
        seenBySecond.assignCourier(31L, NOW);
        assertThatThrownBy(() -> deliveries.saveAndFlush(seenBySecond))
                .isInstanceOf(ObjectOptimisticLockingFailureException.class);

        Delivery stored = deliveries.findById(id).orElseThrow();
        assertThat(stored.getStatus()).isEqualTo(DeliveryStatus.ASSIGNED);
        assertThat(stored.getCourierId()).isEqualTo(30L);
        assertThat(stored.getVersion()).isEqualTo(1L);
    }

    @Test
    void orderIdAndLocationNameAreUnique() {
        CampusLocation location = locations.save(new CampusLocation("Test Dorm", LocationType.DORMITORY, true));
        deliveries.saveAndFlush(new Delivery(600L, 1L, 2L, location, null, NOW));

        assertThatThrownBy(() -> deliveries.saveAndFlush(new Delivery(600L, 1L, 2L, location, null, NOW)))
                .isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> locations.saveAndFlush(new CampusLocation("Test Dorm", LocationType.OTHER, true)))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void usersSeeTheirOwnNotificationsAndStaffAlsoTheirRestaurants() {
        notifications.save(notification(RecipientType.USER, 1L, "customer 1", NOW));
        notifications.save(notification(RecipientType.USER, 1L, "customer 1, later", NOW.plusMinutes(5)));
        notifications.save(notification(RecipientType.USER, 2L, "customer 2", NOW));
        notifications.save(notification(RecipientType.RESTAURANT, 7L, "restaurant 7", NOW));

        assertThat(messages(notifications.findVisibleTo(1L, null))).containsExactly("customer 1, later", "customer 1");
        assertThat(messages(notifications.findVisibleTo(40L, 7L))).containsExactly("restaurant 7");
        assertThat(messages(notifications.findVisibleTo(7L, null))).isEmpty(); // user 7 is not restaurant 7
        assertThat(notifications.existsByOrderIdAndOrderStatus(100L, OrderStatus.PLACED)).isTrue();
        assertThat(notifications.existsByOrderIdAndOrderStatus(100L, OrderStatus.DELIVERED)).isFalse();
    }

    private static Notification notification(RecipientType type, Long recipientId, String text, LocalDateTime at) {
        return new Notification(type, recipientId, 100L, OrderStatus.PLACED, text, at);
    }

    private static List<String> messages(List<Notification> found) {
        return found.stream().map(Notification::getMessage).toList();
    }
}
