package com.example.payment_service.service;

import com.example.campusdashcommon.Atomic;
import com.example.campusdashcommon.AuditedAction;
import com.example.payment_service.dto.DiscountContracts.PricingRules;
import com.example.payment_service.model.DiscountRules;
import com.example.payment_service.repository.DiscountRulesRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;

/** The discount rules the admin manages (VR-A2); DiscountAspect applies them. */
@Service
public class DiscountRuleService {

    private final DiscountRulesRepository repository;
    private final PricingRules defaults;

    public DiscountRuleService(DiscountRulesRepository repository,
                               @Value("${campusdash.discount.student-percent:10}") BigDecimal studentPercent,
                               @Value("${campusdash.discount.delivery-fee:10.00}") BigDecimal deliveryFee) {
        this.repository = repository;
        this.defaults = new PricingRules(studentPercent, deliveryFee);
    }

    public PricingRules current() {
        return repository.findById(DiscountRules.ID)
                .map(rules -> new PricingRules(rules.studentPercent, rules.deliveryFee))
                .orElse(defaults);
    }

    /** Applies to orders priced from now on. */
    @Atomic
    @AuditedAction(action = "DISCOUNT_RULES_CHANGED", target = "DISCOUNT_RULES", id = "1",
            before = "@discountRuleService.current()")
    public PricingRules update(PricingRules request) {
        DiscountRules rules = repository.findById(DiscountRules.ID).orElseGet(DiscountRules::new);
        rules.studentPercent = request.studentPercent();
        rules.deliveryFee = request.deliveryFee();
        repository.save(rules);
        return request;
    }
}
