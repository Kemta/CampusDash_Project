package com.example.payment_service.client;

import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;

/** user-service (Member 2): the internal endpoint for the student discount (FR-22). */
@FeignClient(name = "user-service", url = "${services.user.url}")
public interface UserClient {

    @GetMapping("/api/internal/users/{id}")
    UserSummary summary(@PathVariable("id") Long id);

    /** The part of user-service's UserSummary that is needed here. */
    record UserSummary(Long id, boolean student) {
    }
}
