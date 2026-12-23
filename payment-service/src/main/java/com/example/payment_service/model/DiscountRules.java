package com.example.payment_service.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.math.BigDecimal;

/** The pricing rules the admin manages (VR-A2). There is one row; until it is saved the configured defaults apply. */
@Entity
@Table(name = "discount_rules")
public class DiscountRules {

    public static final Long ID = 1L;

    @Id
    public Long id = ID;

    // e.g. 10 means 10%; 0 switches the student discount off
    @Column(name = "student_percent", nullable = false, precision = 5, scale = 2)
    public BigDecimal studentPercent;

    @Column(name = "delivery_fee", nullable = false, precision = 8, scale = 2)
    public BigDecimal deliveryFee;
}
