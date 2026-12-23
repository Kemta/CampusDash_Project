package com.example.campusdashcommon;

import feign.FeignException;
import feign.Request;
import feign.Response;

import org.junit.jupiter.api.Test;
import org.springframework.aop.aspectj.annotation.AspectJProxyFactory;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class RetryAspectTest {

    @Test
    void transientFailuresAreRetriedUntilTheCallSucceeds() throws Exception {
        RemoteCall call = retried(feign(503), new IOException("connection reset"), "ok");

        assertThat(call.call()).isEqualTo("ok");
        assertThat(call.calls()).isEqualTo(3);
    }

    @Test
    void afterTheLastAttemptTheClientGets503() {
        FeignException unavailable = feign(503);
        RemoteCall call = retried(unavailable, unavailable, unavailable, "never reached");

        assertThatThrownBy(call::call).isInstanceOfSatisfying(ApiException.class, ex -> {
            assertThat(ex.getStatus()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE);
            assertThat(ex.getCode()).isEqualTo("SERVICE_UNAVAILABLE");
            assertThat(ex.getCause()).isSameAs(unavailable);
        });
        assertThat(call.calls()).isEqualTo(3);
    }

    @Test
    void anApiExceptionIsRethrownUnchangedAfterTheLastAttempt() {
        ApiException unavailable = new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "ORDER_SERVICE_DOWN", "down");
        RemoteCall call = retried(unavailable, unavailable, unavailable);

        assertThatThrownBy(call::call).isSameAs(unavailable);
        assertThat(call.calls()).isEqualTo(3);
    }

    @Test
    void tooManyRequestsIsRetried() throws Exception {
        RemoteCall call = retried(feign(429), "ok");

        assertThat(call.call()).isEqualTo("ok");
        assertThat(call.calls()).isEqualTo(2);
    }

    @Test
    void clientErrorsAreNeverRetried() {
        FeignException conflict = feign(409);
        RemoteCall feignCall = retried(conflict, "ok");
        assertThatThrownBy(feignCall::call).isSameAs(conflict);
        assertThat(feignCall.calls()).isEqualTo(1);

        RemoteCall apiCall = retried(new ApiException(HttpStatus.NOT_FOUND, "NOT_FOUND", "gone"), "ok");
        assertThatThrownBy(apiCall::call).isInstanceOf(ApiException.class);
        assertThat(apiCall.calls()).isEqualTo(1);
    }

    @Test
    void aClientErrorWrappedInA503IsNotRetried() {
        // order-service style: every Feign failure wrapped in ResponseStatusException(503)
        ResponseStatusException wrapped =
                new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Payment service failed", feign(400));
        RemoteCall call = retried(wrapped, "ok");

        assertThatThrownBy(call::call).isSameAs(wrapped);
        assertThat(call.calls()).isEqualTo(1);
    }

    @Test
    void programmingErrorsAreNotRetried() {
        RemoteCall call = retried(new IllegalStateException("bug"), "ok");

        assertThatThrownBy(call::call).isInstanceOf(IllegalStateException.class);
        assertThat(call.calls()).isEqualTo(1);
    }

    @Test
    void anUnsuccessfulResultIsRetriedAndTheLastOneIsReturned() throws Exception {
        RemoteCall recovers = retried("DECLINED", "ok");
        assertThat(recovers.callUntilAccepted()).isEqualTo("ok");
        assertThat(recovers.calls()).isEqualTo(2);

        RemoteCall declined = retried("DECLINED", "DECLINED", "DECLINED", "never reached");
        assertThat(declined.callUntilAccepted()).isEqualTo("DECLINED");
        assertThat(declined.calls()).isEqualTo(3);

        RemoteCall unconditional = retried("DECLINED", "ok");
        assertThat(unconditional.call()).isEqualTo("DECLINED");
    }

    @Test
    void methodsWithoutRetryAreCalledOnce() {
        RemoteCall call = retried(feign(503), "ok");

        assertThatThrownBy(call::notRetried).isInstanceOf(FeignException.class);
        assertThat(call.calls()).isEqualTo(1);
    }

    @Test
    void backoffGrowsExponentially() {
        RetryAspect defaults = new RetryAspect(3, Duration.ofMillis(500), 2.0);

        assertThat(defaults.backoffAfter(1)).isEqualTo(500);
        assertThat(defaults.backoffAfter(2)).isEqualTo(1000);
    }

    @Test
    void invalidSettingsAreRejectedAtStartup() {
        assertThatThrownBy(() -> new RetryAspect(0, Duration.ofMillis(500), 2.0))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new RetryAspect(3, Duration.ofMillis(500), 0.5))
                .isInstanceOf(IllegalArgumentException.class);
    }

    private static RemoteCall retried(Object... outcomes) {
        AspectJProxyFactory factory = new AspectJProxyFactory(new RemoteCall(List.of(outcomes)));
        factory.addAspect(new RetryAspect(3, Duration.ofMillis(1), 2.0));
        return factory.getProxy();
    }

    static FeignException feign(int status) {
        Request request = Request.create(Request.HttpMethod.PUT, "http://order-service/api/orders/1/status",
                Map.of(), null, StandardCharsets.UTF_8, null);
        Response response = Response.builder().status(status).reason("r").request(request).headers(Map.of()).build();
        return FeignException.errorStatus("OrderServiceClient#updateStatus", response);
    }

    public static class RemoteCall {

        private final Deque<Object> outcomes;
        private int calls;

        public RemoteCall(List<Object> outcomes) {
            this.outcomes = new ArrayDeque<>(outcomes);
        }

        @Retry
        public String call() throws Exception {
            return next();
        }

        @Retry(whenResult = "#result == 'DECLINED'")
        public String callUntilAccepted() throws Exception {
            return next();
        }

        public String notRetried() throws Exception {
            return next();
        }

        public int calls() {
            return calls;
        }

        private String next() throws Exception {
            calls++;
            Object outcome = outcomes.poll();
            if (outcome instanceof Exception failure) {
                throw failure;
            }
            return (String) outcome;
        }
    }
}
