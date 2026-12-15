package com.example.delivery_service.security;

import com.example.campusdashcommon.ApiException;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.mock.web.MockHttpServletRequest;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ActorTest {

    @Test
    void readsTheIdentityHeaders() {
        assertThat(Actor.from(request("30", "courier", "7"))).isEqualTo(new Actor(30L, Role.COURIER, null));
        assertThat(Actor.from(request("40", "RESTAURANT_STAFF", "7")))
                .isEqualTo(new Actor(40L, Role.RESTAURANT_STAFF, 7L));
    }

    @Test
    void missingOrInvalidIdentityIs401() {
        for (MockHttpServletRequest invalid : new MockHttpServletRequest[]{
                request(null, "COURIER", null), request("abc", "COURIER", null), request("0", "COURIER", null),
                request("30", null, null), request("30", "PILOT", null)}) {
            assertThatThrownBy(() -> Actor.from(invalid)).isInstanceOfSatisfying(ApiException.class, ex -> {
                assertThat(ex.getStatus()).isEqualTo(HttpStatus.UNAUTHORIZED);
                assertThat(ex.getCode()).isEqualTo("MISSING_IDENTITY");
            });
        }
    }

    @Test
    void wrongRoleIs403() {
        Actor customer = new Actor(1L, Role.CUSTOMER, null);

        assertThatThrownBy(() -> customer.requireRole(Role.COURIER, Role.ADMIN))
                .isInstanceOfSatisfying(ApiException.class, ex -> {
                    assertThat(ex.getStatus()).isEqualTo(HttpStatus.FORBIDDEN);
                    assertThat(ex.getMessage()).isEqualTo("This action requires role COURIER or ADMIN.");
                });
        customer.requireRole(Role.CUSTOMER);
    }

    private static MockHttpServletRequest request(String userId, String role, String restaurantId) {
        MockHttpServletRequest request = new MockHttpServletRequest();
        if (userId != null) {
            request.addHeader("X-User-Id", userId);
        }
        if (role != null) {
            request.addHeader("X-Role", role);
        }
        if (restaurantId != null) {
            request.addHeader("X-Restaurant-Id", restaurantId);
        }
        return request;
    }
}
