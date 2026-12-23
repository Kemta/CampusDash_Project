package com.example.payment_service;

import com.example.payment_service.client.UserClient;
import com.example.payment_service.repository.PaymentRepository;
import com.example.payment_service.client.UserClient.UserSummary;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import static org.mockito.Mockito.when;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** The whole service with its database and aspects; only user-service is mocked (FR-22 to FR-24, VR-A2, NFR-07). */
@SpringBootTest
@AutoConfigureMockMvc
class PaymentAdminIntegrationTest {

    @MockitoBean
    private UserClient users;
    @Autowired
    private MockMvc mvc;
    @Autowired
    private PaymentRepository payments;

    @Test
    void theAdminManagesCouponsAndDiscountRulesAndIsAudited() throws Exception {
        when(users.summary(57L)).thenReturn(new UserSummary(57L, true));
        when(users.summary(58L)).thenReturn(new UserSummary(58L, false));
        quote(57).andExpect(jsonPath("$.total").value(100.0));
        quote(58).andExpect(jsonPath("$.total").value(110.0));

        String rules = "{\"studentPercent\":25,\"deliveryFee\":5}";
        mvc.perform(json(as(put("/api/discount-rules"), 57, "CUSTOMER"), rules)).andExpect(status().isForbidden());
        mvc.perform(json(as(put("/api/discount-rules"), 1, "ADMIN"), "{\"studentPercent\":101,\"deliveryFee\":5}"))
                .andExpect(status().isBadRequest());
        mvc.perform(json(as(put("/api/discount-rules"), 1, "ADMIN"), rules)).andExpect(status().isOk());
        mvc.perform(as(get("/api/discount-rules"), 1, "ADMIN")).andExpect(jsonPath("$.studentPercent").value(25));
        quote(57).andExpect(jsonPath("$.total").value(80.0));

        mvc.perform(json(as(post("/api/coupons"), 57, "CUSTOMER"), "{\"code\":\"FREE\",\"percent\":100}"))
                .andExpect(status().isForbidden());
        mvc.perform(json(as(post("/api/coupons"), 1, "ADMIN"), "{\"code\":\"new20\",\"percent\":20}"))
                .andExpect(status().isCreated());
        mvc.perform(as(patch("/api/coupons/new20/expire"), 1, "ADMIN")).andExpect(jsonPath("$.status").value("EXPIRED"));

        mvc.perform(as(get("/api/admin/audit/payments"), 57, "CUSTOMER")).andExpect(status().isForbidden());
        mvc.perform(as(get("/api/admin/audit/payments"), 1, "ADMIN"))
                .andExpect(jsonPath("$", hasSize(3)))
                .andExpect(jsonPath("$[0].action").value("COUPON_EXPIRED"))
                .andExpect(jsonPath("$[0].oldValue", containsString("status=ACTIVE")))
                .andExpect(jsonPath("$[0].newValue", containsString("status=EXPIRED")))
                .andExpect(jsonPath("$[2].action").value("DISCOUNT_RULES_CHANGED"))
                .andExpect(jsonPath("$[2].oldValue", containsString("studentPercent=10")));
    }

    @Test
    void receiptsAreOnlyForThePayingCustomerAndTheAdmin() throws Exception {
        mvc.perform(json(post("/api/payments"), "{\"orderId\":900,\"orderReference\":\"ref-900\",\"customerId\":57,\"amount\":50}"))
                .andExpect(jsonPath("$.status").value("PAID"));
        mvc.perform(as(get("/api/payments/900/receipt"), 57, "CUSTOMER")).andExpect(status().isOk());
        mvc.perform(as(get("/api/payments/900/receipt"), 1, "ADMIN")).andExpect(status().isOk());
        mvc.perform(as(get("/api/payments/900/receipt"), 58, "CUSTOMER")).andExpect(status().isForbidden());
        mvc.perform(as(get("/api/payments/900/receipt"), 9, "COURIER")).andExpect(status().isForbidden());
        mvc.perform(get("/api/payments/900/receipt")).andExpect(status().isUnauthorized());
    }

    @Test
    void aReusedOrderNumberNeverGetsAnotherCustomersPayment() throws Exception {
        // order-service was replaced and numbers its orders from the beginning again
        pay(901, "first", 57).andExpect(jsonPath("$.paymentId").value("MOCK-PAY-first"));
        pay(901, "second", 58).andExpect(jsonPath("$.status").value("PAID"))
                .andExpect(jsonPath("$.paymentId").value("MOCK-PAY-second"));
        mvc.perform(as(get("/api/payments/901/receipt"), 58, "CUSTOMER")).andExpect(status().isOk())
                .andExpect(jsonPath("$.paymentId").value("MOCK-PAY-second"));
        pay(901, "first", 58).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("PAYMENT_MISMATCH"));
    }

    @Test
    void theSamePaymentSentSeveralTimesAtOnceIsChargedOnce() throws Exception {
        CountDownLatch start = new CountDownLatch(1);
        List<CompletableFuture<String>> answers = new ArrayList<>();
        for (int i = 0; i < 8; i++) {
            answers.add(CompletableFuture.supplyAsync(() -> {
                try {
                    start.await();
                    return pay(902, "at-once", 57).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
                } catch (Exception e) {
                    throw new IllegalStateException(e);
                }
            }));
        }
        start.countDown();
        for (CompletableFuture<String> answer : answers) {
            assertThat(answer.get(20, TimeUnit.SECONDS)).contains("PAID").contains("MOCK-PAY-at-once");
        }
        assertThat(payments.findAll()).filteredOn(payment -> payment.orderId == 902).hasSize(1);
    }

    private org.springframework.test.web.servlet.ResultActions pay(long order, String reference, long customer) throws Exception {
        return mvc.perform(json(post("/api/payments"), "{\"orderId\":" + order + ",\"orderReference\":\"" + reference
                + "\",\"customerId\":" + customer + ",\"amount\":50}"));
    }

    private org.springframework.test.web.servlet.ResultActions quote(long customer) throws Exception {
        return mvc.perform(json(post("/api/payments/quote"),
                "{\"customerId\":" + customer + ",\"subtotal\":100}")).andExpect(status().isOk());
    }

    private static MockHttpServletRequestBuilder as(MockHttpServletRequestBuilder request, long id, String role) {
        return request.header("X-User-Id", id).header("X-Role", role);
    }

    private static MockHttpServletRequestBuilder json(MockHttpServletRequestBuilder request, String body) {
        return request.contentType(MediaType.APPLICATION_JSON).content(body);
    }
}
