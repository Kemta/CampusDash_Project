package com.example.payment_service.repository;

import com.example.payment_service.model.Payment;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface PaymentRepository extends JpaRepository<Payment, Long> {

    Optional<Payment> findByOrderReference(String orderReference);

    /** For the receipt: order ids start again only if order-service's database was deleted; then the newest counts. */
    Optional<Payment> findFirstByOrderIdOrderByIdDesc(Long orderId);
}