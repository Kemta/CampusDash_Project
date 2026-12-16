package com.example.order_service.client;

import com.example.campusdashcommon.ApiException;
import com.example.campusdashcommon.RetryAspect;
import com.example.order_service.dto.Contracts.*;

import feign.FeignException;
import feign.Request;
import feign.Response;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.aop.aspectj.annotation.AspectJProxyFactory;
import org.springframework.http.HttpStatus;
import org.springframework.test.util.ReflectionTestUtils;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/** Remote failures must reach RetryAspect (and ExceptionHandlingAspect) as the original Feign errors. */
class IntegrationsTest {

    private final RemoteClients.RestaurantClient restaurant = mock(RemoteClients.RestaurantClient.class);
    private final RemoteClients.PaymentClient payment = mock(RemoteClients.PaymentClient.class);
    private final RemoteClients.DeliveryClient delivery = mock(RemoteClients.DeliveryClient.class);
    private Integrations integrations;

    @BeforeEach
    void setUp() {
        Integrations target = new Integrations(restaurant, payment, delivery);
        ReflectionTestUtils.setField(target, "mock", false);
        ReflectionTestUtils.setField(target, "mockDelivery", false);
        AspectJProxyFactory factory = new AspectJProxyFactory(target);
        factory.setProxyTargetClass(true);
        factory.addAspect(new RetryAspect(3, Duration.ZERO, 1.0));
        integrations = factory.getProxy();
    }

    @Test
    void aRejectionIsNotRetriedAndKeepsItsStatus() {
        when(restaurant.validateItems(any())).thenThrow(feign(400));

        assertThatThrownBy(() -> integrations.validateItems(new MenuValidationRequest(1L, List.of())))
                .isInstanceOfSatisfying(FeignException.class, ex -> assertThat(ex.status()).isEqualTo(400));
        verify(restaurant, times(1)).validateItems(any());
    }

    @Test
    void anUnavailableServiceIsRetriedThenGives503() {
        when(payment.processPayment(any())).thenThrow(feign(503));

        assertThatThrownBy(() -> integrations.processPayment(new PaymentRequest(1L, 1L, BigDecimal.TEN)))
                .isInstanceOfSatisfying(ApiException.class,
                        ex -> assertThat(ex.getStatus()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE));
        verify(payment, times(3)).processPayment(any());
    }

    @Test
    void aTransientFailureThenSuccessReturnsTheResult() {
        when(payment.calculateQuote(any())).thenThrow(feign(503))
                .thenReturn(new QuoteResponse(BigDecimal.ZERO, BigDecimal.TEN, BigDecimal.TEN, "ok"));

        assertThat(integrations.calculateQuote(new QuoteRequest(1L, BigDecimal.ZERO, null)).message())
                .isEqualTo("ok");
        verify(payment, times(2)).calculateQuote(any());
    }

    @Test
    void noDeliveryForTheOrderMeansNoAssignment() {
        when(delivery.getAssignment(7L)).thenThrow(feign(404));

        assertThat(integrations.getAssignment(7L)).isNull();
        verify(delivery, times(1)).getAssignment(7L);
    }

    private static FeignException feign(int status) {
        Request request = Request.create(Request.HttpMethod.POST, "http://remote/api",
                Map.of(), null, StandardCharsets.UTF_8, null);
        Response response = Response.builder().status(status).reason("r").request(request).headers(Map.of()).build();
        return FeignException.errorStatus("RemoteClient#call", response);
    }
}
