package com.example.order_service.repository;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.Lock;
import java.util.Optional;
import com.example.order_service.model.Cart;
import org.springframework.data.jpa.repository.JpaRepository;

public interface CartRepository
        extends JpaRepository<Cart, Long> {

    /** Raises the cart's version, so only one checkout of this cart can be committed. */
    @Lock(LockModeType.OPTIMISTIC_FORCE_INCREMENT)
    Optional<Cart> findByCustomerId(Long customerId);
}
