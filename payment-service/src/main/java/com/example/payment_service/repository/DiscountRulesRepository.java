package com.example.payment_service.repository;

import com.example.payment_service.model.DiscountRules;
import org.springframework.data.jpa.repository.JpaRepository;

public interface DiscountRulesRepository extends JpaRepository<DiscountRules, Long> {
}
