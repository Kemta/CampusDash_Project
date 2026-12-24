package com.example.delivery_service;

import org.springframework.boot.autoconfigure.AutoConfigurationPackage;
import com.example.delivery_service.client.OrderServiceClient;

import io.swagger.v3.oas.annotations.OpenAPIDefinition;
import io.swagger.v3.oas.annotations.info.Info;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.cloud.openfeign.EnableFeignClients;
import org.springframework.context.annotation.Bean;

import java.time.Clock;

/**
 * CampusDash Delivery &amp; Notification Service (port 8085). Like order-service, it scans
 * {@code com.example.campusdashcommon} for the shared aspects.
 */
@AutoConfigurationPackage(basePackages = {"com.example.delivery_service", "com.example.campusdashcommon"}) // + audit table
@SpringBootApplication(scanBasePackages = {"com.example.delivery_service", "com.example.campusdashcommon"})
@EnableFeignClients(clients = OrderServiceClient.class)
@OpenAPIDefinition(info = @Info(
        title = "CampusDash Delivery & Notification Service",
        version = "1.0.0",
        description = "Delivery requests, courier acceptance and delivery status (FR-25 to FR-28), campus delivery "
                + "locations (FR-29) and notifications (FR-28, FR-30). User endpoints need the X-User-Id and "
                + "X-Role headers set by the API Gateway (restaurant staff also X-Restaurant-Id). "
                + "Errors use the shared ApiError format."))
public class DeliveryServiceApplication {

    public static void main(String[] args) {
        SpringApplication.run(DeliveryServiceApplication.class, args);
    }

    /** One time source, so timestamps and peak hours can be fixed in tests. */
    @Bean
    Clock clock() {
        return Clock.systemDefaultZone();
    }
}
