package com.example.payment_service;

import io.swagger.v3.oas.annotations.OpenAPIDefinition;
import io.swagger.v3.oas.annotations.info.Info;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

@SpringBootApplication(scanBasePackages = {"com.example.payment_service", "com.example.campusdashcommon"})
@OpenAPIDefinition(info = @Info(
        title = "CampusDash Payment & Promotion Service",
        version = "1.0.0",
        description = "Mock payment, receipt, refund (FR-20, FR-23), coupons and student discount (FR-21, FR-22, FR-24)."))
public class PaymentServiceApplication {

    public static void main(String[] args) {
        SpringApplication.run(PaymentServiceApplication.class, args);
    }
}