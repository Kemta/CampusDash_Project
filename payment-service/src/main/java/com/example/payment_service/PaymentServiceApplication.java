package com.example.payment_service;

import com.example.payment_service.client.UserClient;
import org.springframework.cloud.openfeign.EnableFeignClients;
import io.swagger.v3.oas.annotations.OpenAPIDefinition;
import io.swagger.v3.oas.annotations.info.Info;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.AutoConfigurationPackage;
import org.springframework.boot.autoconfigure.SpringBootApplication;

@AutoConfigurationPackage(basePackages = {"com.example.payment_service", "com.example.campusdashcommon"}) // + audit table
@SpringBootApplication(scanBasePackages = {"com.example.payment_service", "com.example.campusdashcommon"})
@EnableFeignClients(clients = UserClient.class)
@OpenAPIDefinition(info = @Info(
        title = "CampusDash Payment & Promotion Service",
        version = "1.0.0",
        description = "Mock payment, receipt, refund (FR-20, FR-23), coupons and student discount (FR-21, FR-22, FR-24)."))
public class PaymentServiceApplication {

    public static void main(String[] args) {
        SpringApplication.run(PaymentServiceApplication.class, args);
    }
}