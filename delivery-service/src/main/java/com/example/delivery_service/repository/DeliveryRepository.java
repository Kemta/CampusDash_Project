package com.example.delivery_service.repository;

import com.example.delivery_service.model.Delivery;
import com.example.delivery_service.model.DeliveryStatus;

import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

/** Each query also loads the delivery's location, which every response contains. */
public interface DeliveryRepository extends JpaRepository<Delivery, Long> {

    @EntityGraph(attributePaths = "location")
    Optional<Delivery> findWithLocationById(Long id);

    @EntityGraph(attributePaths = "location")
    Optional<Delivery> findByOrderReference(String orderReference);

    @EntityGraph(attributePaths = "location")
    List<Delivery> findByStatusOrderByCreatedAtAscIdAsc(DeliveryStatus status);

    @EntityGraph(attributePaths = "location")
    List<Delivery> findByCourierIdAndStatusOrderByAssignedAtAscIdAsc(Long courierId, DeliveryStatus status);
}
