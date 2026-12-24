package com.example.restaurant_service;

import io.swagger.v3.oas.annotations.OpenAPIDefinition;
import io.swagger.v3.oas.annotations.info.Info;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.AutoConfigurationPackage;
import org.springframework.boot.autoconfigure.SpringBootApplication;

@AutoConfigurationPackage(basePackages = {"com.example.restaurant_service", "com.example.campusdashcommon"}) // + audit table
@SpringBootApplication(scanBasePackages = {"com.example.restaurant_service", "com.example.campusdashcommon"})
@OpenAPIDefinition(info = @Info(
        title = "CampusDash Restaurant & Menu Service",
        version = "1.0.0",
        description = "Restaurants, menus, availability, open/close (FR-06 to FR-11)."))
public class RestaurantServiceApplication {

    public static void main(String[] args) {
        SpringApplication.run(RestaurantServiceApplication.class, args);
    }
}