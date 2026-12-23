package com.example.payment_service.client;

import com.example.campusdashcommon.Retry;
import feign.FeignException;
import org.springframework.stereotype.Component;

/**
 * Asks user-service whether a customer is a student. A separate bean, so that RetryAspect applies. When user-service
 * stays unavailable the quote fails with 503 instead of silently charging a student the full price.
 */
@Component
public class StudentStatus {

    private final UserClient users;

    public StudentStatus(UserClient users) {
        this.users = users;
    }

    @Retry
    public boolean isStudent(Long customerId) {
        try {
            return users.summary(customerId).student();
        } catch (FeignException.NotFound unknownUser) {
            return false;
        }
    }
}
