package com.example.campusdashcommon;

import feign.FeignException;
import feign.Request;
import feign.Response;

import org.junit.jupiter.api.Test;
import org.springframework.aop.aspectj.annotation.AspectJProxyFactory;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.RestController;

import java.nio.charset.StandardCharsets;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ExceptionHandlingAspectTest {

    @Test
    void unavailableServiceBecomes503() {
        FeignException down = feign(503, null);

        assertThatThrownBy(() -> proxy(new Controller()).call(down)).isInstanceOfSatisfying(ApiException.class, ex -> {
            assertThat(ex.getStatus()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE);
            assertThat(ex.getCode()).isEqualTo("SERVICE_UNAVAILABLE");
            assertThat(ex.getCause()).isSameAs(down);
        });
    }

    @Test
    void rejectionKeepsItsStatusAndTheOtherServicesMessage() {
        FeignException conflict = feign(409, "{\"status\":409,\"message\":\"Invalid transition\"}");

        assertThatThrownBy(() -> proxy(new Controller()).call(conflict))
                .isInstanceOfSatisfying(ApiException.class, ex -> {
                    assertThat(ex.getStatus()).isEqualTo(HttpStatus.CONFLICT);
                    assertThat(ex.getCode()).isEqualTo("UPSTREAM_REJECTED");
                    assertThat(ex.getMessage()).isEqualTo(
                            "Another CampusDash service rejected the request (HTTP 409): Invalid transition");
                });
    }

    @Test
    void rejectionWithoutJsonBodyStillGivesAClearMessage() {
        assertThatThrownBy(() -> proxy(new Controller()).call(feign(404, "<html>Not Found</html>")))
                .hasMessage("Another CampusDash service rejected the request (HTTP 404).");
    }

    @Test
    void otherExceptionsPassUnchanged() {
        ApiException own = new ApiException(HttpStatus.CONFLICT, "DELIVERY_ALREADY_ASSIGNED", "taken");

        assertThatThrownBy(() -> proxy(new Controller()).call(own)).isSameAs(own);
    }

    @Test
    void onlyControllersAreAdvised() {
        FeignException down = feign(503, null);

        assertThatThrownBy(() -> proxy(new NotAController()).call(down)).isSameAs(down);
    }

    private static <T> T proxy(T target) {
        AspectJProxyFactory factory = new AspectJProxyFactory(target);
        factory.addAspect(new ExceptionHandlingAspect());
        return factory.getProxy();
    }

    private static FeignException feign(int status, String body) {
        Request request = Request.create(Request.HttpMethod.PUT, "http://order-service/api/orders/1/status",
                Map.of(), null, StandardCharsets.UTF_8, null);
        Response.Builder response = Response.builder().status(status).reason("r").request(request).headers(Map.of());
        if (body != null) {
            response.body(body, StandardCharsets.UTF_8);
        }
        return FeignException.errorStatus("OrderServiceClient#updateStatus", response.build());
    }

    @RestController
    public static class Controller {

        public String call(RuntimeException failure) {
            throw failure;
        }
    }

    public static class NotAController {

        public String call(RuntimeException failure) {
            throw failure;
        }
    }
}
