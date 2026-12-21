package com.example.campusdashcommon;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.aop.aspectj.annotation.AspectJProxyFactory;
import org.springframework.http.HttpStatus;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class SecurityAspectTest {

    private final Target target = new Target();
    private final Target proxy = proxy(target);

    @AfterEach
    void clearRequest() {
        RequestContextHolder.resetRequestAttributes();
    }

    @Test
    void allowedRoleRunsTheMethod() {
        request("1", "ADMIN");

        assertThat(proxy.adminOnly()).isEqualTo("ok");
    }

    @Test
    void anyOfTheListedRolesIsEnough() {
        request("3", "courier");

        assertThat(proxy.courierOrAdmin()).isEqualTo("ok");
    }

    @Test
    void wrongRoleIs403AndTheMethodDoesNotRun() {
        request("2", "CUSTOMER");

        assertThatThrownBy(proxy::courierOrAdmin).isInstanceOfSatisfying(ApiException.class, ex -> {
            assertThat(ex.getStatus()).isEqualTo(HttpStatus.FORBIDDEN);
            assertThat(ex.getCode()).isEqualTo("ROLE_NOT_ALLOWED");
            assertThat(ex.getMessage()).isEqualTo("This action requires role COURIER or ADMIN.");
        });
        assertThat(target.calls).isZero();
    }

    @Test
    void missingOrInvalidIdentityIs401() {
        String[][] identities = {{null, null}, {"1", null}, {null, "ADMIN"}, {"abc", "ADMIN"}, {"0", "ADMIN"},
                {"1", "BOSS"}};
        for (String[] identity : identities) {
            request(identity[0], identity[1]);
            assertUnauthorized();
        }
        assertThat(target.calls).isZero();
    }

    @Test
    void callOutsideARequestIs401() {
        assertUnauthorized();
    }

    @Test
    void methodsWithoutTheAnnotationAreNotChecked() {
        assertThat(proxy.open()).isEqualTo("ok");
    }

    @Test
    void restaurantIdIsOnlyReadForStaff() {
        MockHttpServletRequest request = request("5", "RESTAURANT_STAFF");
        request.addHeader("X-Restaurant-Id", "9");
        assertThat(CurrentUser.from(request)).isEqualTo(new CurrentUser(5L, Role.RESTAURANT_STAFF, 9L));

        request = request("5", "CUSTOMER");
        request.addHeader("X-Restaurant-Id", "9");
        assertThat(CurrentUser.from(request).restaurantId()).isNull();
    }

    private void assertUnauthorized() {
        assertThatThrownBy(proxy::adminOnly).isInstanceOfSatisfying(ApiException.class, ex -> {
            assertThat(ex.getStatus()).isEqualTo(HttpStatus.UNAUTHORIZED);
            assertThat(ex.getCode()).isEqualTo("MISSING_IDENTITY");
        });
    }

    private static MockHttpServletRequest request(String userId, String role) {
        MockHttpServletRequest request = new MockHttpServletRequest();
        if (userId != null) {
            request.addHeader("X-User-Id", userId);
        }
        if (role != null) {
            request.addHeader("X-Role", role);
        }
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));
        return request;
    }

    private static Target proxy(Target target) {
        AspectJProxyFactory factory = new AspectJProxyFactory(target);
        factory.addAspect(new SecurityAspect());
        return factory.getProxy();
    }

    public static class Target {

        int calls;

        @RequiresRole(Role.ADMIN)
        public String adminOnly() {
            calls++;
            return "ok";
        }

        @RequiresRole({Role.COURIER, Role.ADMIN})
        public String courierOrAdmin() {
            calls++;
            return "ok";
        }

        public String open() {
            return "ok";
        }
    }
}
