package com.example.campusdashcommon;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.mock.web.MockHttpServletRequest;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Was delivery-service's ActorTest; all services now read the identity headers through CurrentUser. */
class CurrentUserTest {

    @Test
    void readsTheIdentityHeaders() {
        assertThat(CurrentUser.from(request("30", "courier", "7"))).isEqualTo(new CurrentUser(30L, Role.COURIER, null));
        assertThat(CurrentUser.from(request("40", "RESTAURANT_STAFF", "7")))
                .isEqualTo(new CurrentUser(40L, Role.RESTAURANT_STAFF, 7L));
    }

    @Test
    void missingOrInvalidIdentityIs401() {
        for (MockHttpServletRequest invalid : new MockHttpServletRequest[]{
                request(null, "COURIER", null), request("abc", "COURIER", null), request("0", "COURIER", null),
                request("30", null, null), request("30", "PILOT", null)}) {
            assertThatThrownBy(() -> CurrentUser.from(invalid)).isInstanceOfSatisfying(ApiException.class, ex -> {
                assertThat(ex.getStatus()).isEqualTo(HttpStatus.UNAUTHORIZED);
                assertThat(ex.getCode()).isEqualTo("MISSING_IDENTITY");
            });
        }
        assertThatThrownBy(CurrentUser::current).isInstanceOf(ApiException.class); // no HTTP request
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
