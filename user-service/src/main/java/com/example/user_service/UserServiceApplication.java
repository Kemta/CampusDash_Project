package com.example.user_service;

import io.swagger.v3.oas.annotations.OpenAPIDefinition;
import io.swagger.v3.oas.annotations.info.Info;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.AutoConfigurationPackage;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.Bean;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

/** CampusDash User &amp; Authentication Service (port 8081). Also scans campusdash-common for the shared aspects. */
@AutoConfigurationPackage(basePackages = {"com.example.user_service", "com.example.campusdashcommon"}) // + audit table
@SpringBootApplication(scanBasePackages = {"com.example.user_service", "com.example.campusdashcommon"})
@OpenAPIDefinition(info = @Info(
        title = "CampusDash User & Authentication Service",
        version = "1.0.0",
        description = "Registration, login and profile (FR-01 to FR-04). The profile endpoints need the X-User-Id "
                + "and X-Role headers that the API Gateway sets after checking the token."))
public class UserServiceApplication {

    public static void main(String[] args) {
        SpringApplication.run(UserServiceApplication.class, args);
    }

    /** Passwords are stored as BCrypt hashes (NFR-02). */
    @Bean
    PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }
}
