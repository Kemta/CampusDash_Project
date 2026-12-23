package com.example.payment_service.controller;

import com.example.campusdashcommon.RequiresRole;
import com.example.campusdashcommon.Role;
import com.example.payment_service.dto.DiscountContracts.PricingRules;
import com.example.payment_service.service.DiscountRuleService;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** VR-A2: the admin manages the discount rules (student discount and delivery fee). */
@RestController
@RequestMapping("/api/discount-rules")
public class DiscountRuleController {

    private final DiscountRuleService rules;

    public DiscountRuleController(DiscountRuleService rules) {
        this.rules = rules;
    }

    @RequiresRole(Role.ADMIN)
    @GetMapping
    public PricingRules get() {
        return rules.current();
    }

    @RequiresRole(Role.ADMIN)
    @PutMapping
    public PricingRules update(@Valid @RequestBody PricingRules body) {
        return rules.update(body);
    }
}
