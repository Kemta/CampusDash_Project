package com.example.order_service;

import com.example.order_service.client.RemoteClients;
import com.example.order_service.dto.Contracts.DeliveryAssignment;
import com.example.order_service.dto.Contracts.LocationResponse;
import com.example.order_service.dto.Contracts.MenuPrice;
import com.example.order_service.dto.Contracts.MenuValidationResponse;
import com.example.order_service.dto.Contracts.OrderNotice;
import com.example.order_service.dto.Contracts.PaymentRequest;
import com.example.order_service.dto.Contracts.PaymentResponse;
import com.example.order_service.dto.Contracts.QuoteResponse;
import com.example.order_service.dto.Contracts.RefundResponse;
import com.example.order_service.model.Cart;
import com.example.order_service.model.Order;
import com.example.order_service.model.OrderStatus;
import com.example.order_service.model.OutgoingMessage;
import com.example.order_service.repository.AuditLogRepository;
import com.example.order_service.repository.CartRepository;
import com.example.order_service.repository.OrderRepository;
import com.example.order_service.repository.OutgoingMessageRepository;
import com.example.order_service.service.DatabaseRecentOrders;
import com.example.order_service.service.OrderWriter;
import com.example.order_service.service.MessageSender;
import com.jayway.jsonpath.JsonPath;
import feign.FeignException;
import feign.Request;
import feign.Response;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasSize;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** The order process with the real database and aspects; only the other services' Feign clients are mocked. */
@SpringBootTest(properties = {"campusdash.mock=false", "campusdash.retry.initial-backoff=1ms",
        "campusdash.throttling.peak-start=00:00", "campusdash.throttling.peak-end=00:00",
        "campusdash.messages.check-interval=1h", "campusdash.messages.first-wait=0s",
        "campusdash.messages.max-wait=0s", "campusdash.messages.max-attempts=4",
        "spring.datasource.url=jdbc:h2:mem:order-flow;DB_CLOSE_DELAY=-1"})
@AutoConfigureMockMvc
class OrderFlowIntegrationTest {

    private static final long CUSTOMER = 501;
    private static final long OTHER_CUSTOMER = 502;
    private static final long STAFF = 601;
    private static final long COURIER = 701;
    private static final long RESTAURANT = 4;

    @MockitoBean
    private RemoteClients.RestaurantClient restaurant;
    @MockitoBean
    private RemoteClients.PaymentClient payment;
    @MockitoBean
    private RemoteClients.DeliveryClient delivery;

    @Autowired
    private MockMvc mvc;
    @Autowired
    private OrderRepository orders;
    @Autowired
    private CartRepository carts;
    @Autowired
    private AuditLogRepository audit;
    @Autowired
    private OutgoingMessageRepository messages;
    @Autowired
    private MessageSender sender;
    @Autowired
    private OrderWriter writer;
    @Autowired
    private DatabaseRecentOrders recentOrders;

    @BeforeEach
    void setUp() {
        messages.deleteAll();
        orders.deleteAll();
        carts.deleteAll();
        audit.deleteAll();
        when(delivery.getLocation(3L)).thenReturn(new LocationResponse(3L, true));
        when(restaurant.validateItems(any())).thenReturn(new MenuValidationResponse(true,
                List.of(new MenuPrice(101L, "Sandwich", new BigDecimal("60.00"))), "ok"));
        when(payment.calculateQuote(any())).thenReturn(new QuoteResponse(new BigDecimal("12.00"),
                new BigDecimal("10.00"), new BigDecimal("118.00"), "Student discount applied"));
        when(payment.processPayment(any())).thenAnswer(call ->
                new PaymentResponse("PAID", "PAY-" + call.<PaymentRequest>getArgument(0).orderId()));
        when(payment.refund(any(), any())).thenReturn(new RefundResponse("REFUNDED"));
    }

    // ---------------------------------------------------------------- quote and place order (UC-04)

    @Test
    void theCustomerSeesTheTotalBeforePayingAndPaysExactlyThat() throws Exception {
        fillCart(CUSTOMER);
        mvc.perform(customer(get("/api/cart/quote?couponCode=X"), CUSTOMER))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].name").value("Sandwich"))
                .andExpect(jsonPath("$.items[0].quantity").value(2))
                .andExpect(jsonPath("$.subtotal").value(120.0))
                .andExpect(jsonPath("$.total").value(118.0));
        assertThat(orders.count()).isZero();
        verify(payment, never()).processPayment(any());

        place(CUSTOMER).andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("PLACED"))
                .andExpect(jsonPath("$.items", hasSize(1)))
                .andExpect(jsonPath("$.total").value(118.0));
        verify(payment).processPayment(argThat(request -> request.amount().compareTo(new BigDecimal("118")) == 0));
        mvc.perform(customer(get("/api/cart"), CUSTOMER)).andExpect(jsonPath("$.items", hasSize(0)));
        mvc.perform(customer(get("/api/cart/quote"), CUSTOMER)).andExpect(status().isBadRequest());
    }

    @Test
    void unusableItemsLocationOrPricesCreateNoOrder() throws Exception {
        fillCart(CUSTOMER);
        mvc.perform(json(customer(post("/api/orders"), CUSTOMER), "{\"locationId\":9}")).andExpect(status().isBadRequest());

        when(payment.calculateQuote(any())).thenReturn(new QuoteResponse(BigDecimal.ZERO, BigDecimal.ZERO,
                new BigDecimal("1.00"), "wrong total"));
        place(CUSTOMER).andExpect(status().isBadGateway());

        when(restaurant.validateItems(any())).thenReturn(new MenuValidationResponse(false, List.of(), "Closed"));
        place(CUSTOMER).andExpect(status().isConflict()).andExpect(jsonPath("$.message").value("Closed"));
        assertThat(orders.count()).isZero();
    }

    @Test
    void aDeclinedPaymentIsRetriedAndThenNoOrderExists() throws Exception {
        doReturn(new PaymentResponse("FAILED", null)).when(payment).processPayment(any());
        fillCart(CUSTOMER);
        place(CUSTOMER).andExpect(status().isPaymentRequired());
        verify(payment, times(3)).processPayment(any());
        assertThat(orders.count()).isZero();
        assertThat(carts.findById(CUSTOMER).orElseThrow().items).hasSize(1);
    }

    @Test
    void anUnknownPaymentResultCanBeRetried() throws Exception {
        doThrow(feign(503)).when(payment).processPayment(any());
        fillCart(CUSTOMER);
        place(CUSTOMER).andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.message", containsString("Retry order")));
        Order unpaid = orders.findAll().get(0);
        assertThat(unpaid.status).isEqualTo(OrderStatus.PENDING_PAYMENT);
        place(CUSTOMER).andExpect(status().isConflict());
        mvc.perform(customer(post("/api/orders/" + unpaid.id + "/cancel"), CUSTOMER)).andExpect(status().isConflict());

        doReturn(new PaymentResponse("PAID", "PAY-1")).when(payment).processPayment(any());
        mvc.perform(customer(post("/api/orders/" + unpaid.id + "/retry-payment"), OTHER_CUSTOMER))
                .andExpect(status().isForbidden());
        mvc.perform(customer(post("/api/orders/" + unpaid.id + "/retry-payment"), CUSTOMER))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("PLACED"));
        // every attempt names the same order, so payment-service can recognise it
        verify(payment, times(4)).processPayment(argThat(request -> request.orderReference().equals(unpaid.reference)
                && request.orderId().equals(unpaid.id) && request.customerId() == CUSTOMER));
    }

    @Test
    void everyOrderHasItsOwnReferenceAndPayment() throws Exception {
        Order first = orders.findById(placedOrder(CUSTOMER)).orElseThrow();
        Order second = orders.findById(placedOrder(CUSTOMER)).orElseThrow();
        assertThat(first.reference).hasSize(36).isNotEqualTo(second.reference);

        Order sameReference = order();
        sameReference.reference = first.reference;
        assertThatThrownBy(() -> orders.saveAndFlush(sameReference)).isInstanceOf(DataIntegrityViolationException.class);
        Order samePayment = order();
        samePayment.paymentId = first.paymentId;
        assertThatThrownBy(() -> orders.saveAndFlush(samePayment)).isInstanceOf(DataIntegrityViolationException.class);
    }

    // ---------------------------------------------------------------- status flow (UC-10, UC-12), audit

    @Test
    void theFullStatusFlowIsCheckedAuditedAndNotified() throws Exception {
        long id = placedOrder(CUSTOMER);
        staff(id, "READY").andExpect(status().isConflict());
        mvc.perform(json(as(put("/api/orders/" + id + "/status"), STAFF, "RESTAURANT_STAFF")
                .header("X-Restaurant-Id", "99"), "{\"status\":\"ACCEPTED\"}")).andExpect(status().isForbidden());
        for (String next : new String[]{"ACCEPTED", "PREPARING", "READY"}) {
            staff(id, next).andExpect(status().isOk()).andExpect(jsonPath("$.status").value(next));
        }
        verify(delivery).createDelivery(argThat(request -> request.orderId() == id && request.locationId() == 3L));
        mvc.perform(customer(post("/api/orders/" + id + "/cancel"), CUSTOMER)).andExpect(status().isConflict());

        // only delivery-service reports the courier's steps, and only for the assigned courier
        mvc.perform(json(as(put("/api/orders/" + id + "/status"), COURIER, "COURIER"),
                "{\"status\":\"OUT_FOR_DELIVERY\"}")).andExpect(status().isForbidden());
        when(delivery.getAssignment(id, reference(id))).thenReturn(new DeliveryAssignment(id, 999L));
        courier(id, "OUT_FOR_DELIVERY").andExpect(status().isForbidden());
        when(delivery.getAssignment(id, reference(id))).thenReturn(new DeliveryAssignment(id, COURIER));
        courier(id, "OUT_FOR_DELIVERY").andExpect(status().isOk());
        courier(id, "DELIVERED").andExpect(status().isOk()).andExpect(jsonPath("$.status").value("DELIVERED"));

        assertThat(audit.findByOrderIdOrderByTimestampAsc(id)).extracting(log -> log.oldValue + ">" + log.newValue
                + " by " + log.actorId).containsExactly("PENDING_PAYMENT>PLACED by 501", "PLACED>ACCEPTED by 601",
                "ACCEPTED>PREPARING by 601", "PREPARING>READY by 601", "READY>OUT_FOR_DELIVERY by 701",
                "OUT_FOR_DELIVERY>DELIVERED by 701");
        for (OrderStatus status : List.of(OrderStatus.PLACED, OrderStatus.ACCEPTED, OrderStatus.PREPARING,
                OrderStatus.READY, OrderStatus.OUT_FOR_DELIVERY, OrderStatus.DELIVERED)) {
            verify(delivery).sendNotification(argThat(notice -> notice.status() == status));
        }
    }

    @Test
    void rejectionNeedsAReasonAndRejectionAndCancellationAreRefunded() throws Exception {
        long rejected = placedOrder(CUSTOMER);
        staff(rejected, "REJECTED").andExpect(status().isBadRequest());
        mvc.perform(json(as(put("/api/orders/" + rejected + "/status"), STAFF, "RESTAURANT_STAFF")
                        .header("X-Restaurant-Id", RESTAURANT), "{\"status\":\"REJECTED\",\"reason\":\"No bread\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.rejectionReason").value("No bread"));
        verify(payment).refund(rejected, reference(rejected));

        long cancelled = placedOrder(CUSTOMER);
        mvc.perform(customer(post("/api/orders/" + cancelled + "/cancel"), OTHER_CUSTOMER)).andExpect(status().isForbidden());
        mvc.perform(customer(post("/api/orders/" + cancelled + "/cancel"), CUSTOMER))
                .andExpect(jsonPath("$.status").value("CANCELLED"));
        verify(payment).refund(cancelled, reference(cancelled));

        assertThat(messages.count()).isZero();
    }

    // ---------------------------------------------------------------- bounded retries of messages (NFR-03)

    @Test
    void aRefundIsNotLostWhenPaymentServiceIsDown() throws Exception {
        long id = placedOrder(CUSTOMER);
        doThrow(feign(503)).when(payment).refund(any(), any());
        mvc.perform(customer(post("/api/orders/" + id + "/cancel"), CUSTOMER))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("CANCELLED"));
        assertThat(messages.findAll()).singleElement().satisfies(waiting -> {
            assertThat(waiting.type).isEqualTo(OutgoingMessage.Type.REFUND);
            assertThat(waiting.attempts).isEqualTo(1);
            assertThat(waiting.lastError).isNotBlank();
        });

        doReturn(new RefundResponse("REFUNDED")).when(payment).refund(any(), any());
        sender.sendDue();
        assertThat(messages.count()).isZero();
        verify(payment, times(4)).refund(id, reference(id)); // 3 quick attempts, then the later one
    }

    @Test
    void aMessageIsTriedALimitedNumberOfTimesAndThenKeptAsFailed() throws Exception {
        long id = placedOrder(CUSTOMER);
        doThrow(new IllegalStateException("broken")).when(delivery).sendNotification(any());
        staff(id, "ACCEPTED").andExpect(status().isOk()); // attempt 1; the restaurant is not blocked
        for (int run = 0; run < 10; run++) {
            sender.sendDue();
        }
        verify(delivery, times(1 + 4)).sendNotification(any()); // PLACED once, ACCEPTED max-attempts = 4 times
        assertThat(messages.findByFailedTrueOrderByIdAsc()).singleElement().satisfies(failed -> {
            assertThat(failed.orderId).isEqualTo(id);
            assertThat(failed.attempts).isEqualTo(4);
            assertThat(failed.lastError).contains("broken");
        });

        // repeating the request gives the failed message a new chance
        doNothing().when(delivery).sendNotification(any());
        staff(id, "ACCEPTED").andExpect(status().isOk());
        assertThat(messages.count()).isZero();
    }

    @Test
    void aRejectedMessageIsNotRepeated() throws Exception {
        long id = placedOrder(CUSTOMER);
        doThrow(feign(404)).when(payment).refund(any(), any());
        mvc.perform(customer(post("/api/orders/" + id + "/cancel"), CUSTOMER)).andExpect(status().isOk());
        sender.sendDue();
        verify(payment, times(1)).refund(any(), any());
        assertThat(messages.findByFailedTrueOrderByIdAsc()).hasSize(1);
    }

    @Test
    void aFailingMessageDoesNotHoldUpTheOthers() throws Exception {
        long broken = placedOrder(CUSTOMER);
        long healthy = placedOrder(OTHER_CUSTOMER);
        doThrow(feign(503)).when(delivery).sendNotification(any());
        staff(broken, "ACCEPTED").andExpect(status().isOk());
        staff(healthy, "ACCEPTED").andExpect(status().isOk());
        assertThat(messages.count()).isEqualTo(2);

        doAnswer(call -> {
            if (call.<OrderNotice>getArgument(0).orderId() == broken) {
                throw new IllegalStateException("only this one fails");
            }
            return null;
        }).when(delivery).sendNotification(any());
        sender.sendDue();
        assertThat(messages.findAll()).extracting(message -> message.orderId).containsExactly(broken);
    }

    @Test
    void messagesAreSavedTogetherWithTheStatusAndSurviveAStop() throws Exception {
        long id = placedOrder(CUSTOMER);
        for (OrderStatus next : List.of(OrderStatus.ACCEPTED, OrderStatus.PREPARING, OrderStatus.READY)) {
            writer.changeStatus(id, next, STAFF, null, null); // committed, then the service stops before sending
        }
        assertThat(messages.findAll()).extracting(message -> message.type + " " + message.status).containsExactly(
                "NOTIFICATION ACCEPTED", "NOTIFICATION PREPARING", "DELIVERY READY", "NOTIFICATION READY");
        verify(delivery, never()).createDelivery(any());

        sender.sendNew(id);
        assertThat(messages.count()).isZero();
        verify(delivery).createDelivery(argThat(request -> request.orderReference().equals(reference(id))));
    }

    // ---------------------------------------------------------------- refund and preparation at the same moment

    @Test
    void anOrderIsNeverRefundedWhileItGoesIntoPreparation() throws Exception {
        for (int round = 0; round < 15; round++) {
            long id = placedOrder(CUSTOMER);
            staff(id, "ACCEPTED").andExpect(status().isOk());
            // straight to the writer: like two instances, which do not share the lock of OrderService
            CountDownLatch start = new CountDownLatch(1);
            List<CompletableFuture<Boolean>> changes = new ArrayList<>();
            for (OrderStatus next : List.of(OrderStatus.CANCELLED, OrderStatus.PREPARING)) {
                changes.add(CompletableFuture.supplyAsync(() -> {
                    try {
                        start.await();
                        writer.changeStatus(id, next, CUSTOMER, null, null);
                        return true;
                    } catch (ResponseStatusException | OptimisticLockingFailureException lost) {
                        return false;
                    } catch (InterruptedException e) {
                        throw new IllegalStateException(e);
                    }
                }));
            }
            start.countDown();
            boolean cancelled = changes.get(0).get(20, TimeUnit.SECONDS);
            boolean preparing = changes.get(1).get(20, TimeUnit.SECONDS);
            assertThat(cancelled).as("exactly one change is saved").isNotEqualTo(preparing);

            assertThat(orders.findById(id).orElseThrow().status)
                    .isEqualTo(cancelled ? OrderStatus.CANCELLED : OrderStatus.PREPARING);
            assertThat(messages.findAll()).filteredOn(message -> message.type == OutgoingMessage.Type.REFUND)
                    .hasSize(cancelled ? 1 : 0);
            messages.deleteAll();
        }
    }

    // ---------------------------------------------------------------- concurrency

    @Test
    void aDoubleClickCreatesOneOrder() throws Exception {
        fillCart(CUSTOMER);
        CountDownLatch start = new CountDownLatch(1);
        List<CompletableFuture<Integer>> clicks = new ArrayList<>();
        for (int i = 0; i < 4; i++) {
            clicks.add(CompletableFuture.supplyAsync(() -> {
                try {
                    start.await();
                    return place(CUSTOMER).andReturn().getResponse().getStatus();
                } catch (Exception e) {
                    throw new IllegalStateException(e);
                }
            }));
        }
        start.countDown();
        List<Integer> results = new ArrayList<>();
        for (CompletableFuture<Integer> click : clicks) {
            results.add(click.get(20, TimeUnit.SECONDS));
        }
        assertThat(results).containsOnlyOnce(201).containsOnly(201, 400);
        assertThat(orders.count()).isEqualTo(1);
        verify(payment, times(1)).processPayment(any());
    }

    @Test
    void aSlowPaymentDoesNotBlockOtherCustomers() throws Exception {
        fillCart(CUSTOMER);
        CountDownLatch paying = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        doAnswer(call -> {
            paying.countDown();
            release.await(20, TimeUnit.SECONDS);
            return new PaymentResponse("PAID", "PAY-SLOW");
        }).when(payment).processPayment(any());
        CompletableFuture<Integer> slow = CompletableFuture.supplyAsync(() -> {
            try {
                return place(CUSTOMER).andReturn().getResponse().getStatus();
            } catch (Exception e) {
                throw new IllegalStateException(e);
            }
        });
        assertThat(paying.await(20, TimeUnit.SECONDS)).isTrue();
        fillCart(OTHER_CUSTOMER); // would wait for the payment with one global lock
        assertThat(slow.isDone()).isFalse();
        release.countDown();
        assertThat(slow.get(20, TimeUnit.SECONDS)).isEqualTo(201);
    }

    @Test
    void anotherInstanceCannotOrderTheSameCartAgain() throws Exception {
        fillCart(CUSTOMER);
        Cart seenByBoth = carts.findById(CUSTOMER).orElseThrow();
        writer.createPendingOrder(order(), seenByBoth.version);
        assertThatThrownBy(() -> writer.createPendingOrder(order(), seenByBoth.version))
                .isInstanceOf(ResponseStatusException.class).hasMessageContaining("already ordered");
        assertThat(orders.count()).isEqualTo(1);
    }

    // ---------------------------------------------------------------- throttling count, roles, admin

    @Test
    void paidOrdersOfTheRestaurantCountForTheRushHourLimit() throws Exception {
        placedOrder(CUSTOMER);
        placedOrder(OTHER_CUSTOMER);
        Instant start = Instant.now().minusSeconds(600);
        assertThat(recentOrders.countSince("4", start)).isEqualTo(2);
        assertThat(recentOrders.countSince("5", start)).isZero();
        assertThat(recentOrders.countSince("4", Instant.now().plusSeconds(5))).isZero();
    }

    @Test
    void eachRoleSeesOnlyItsOwnOrdersAndTheAdminSeesReports() throws Exception {
        long id = placedOrder(CUSTOMER);
        mvc.perform(customer(get("/api/orders/" + id), CUSTOMER)).andExpect(status().isOk());
        mvc.perform(customer(get("/api/orders/" + id), OTHER_CUSTOMER)).andExpect(status().isForbidden());
        mvc.perform(customer(get("/api/orders/history"), CUSTOMER)).andExpect(jsonPath("$", hasSize(1)));
        mvc.perform(as(get("/api/orders/restaurant"), STAFF, "RESTAURANT_STAFF").header("X-Restaurant-Id", RESTAURANT))
                .andExpect(jsonPath("$", hasSize(1)));
        mvc.perform(as(get("/api/admin/orders/reports"), 1, "ADMIN"))
                .andExpect(jsonPath("$.ordersPerRestaurant['4']").value(1))
                .andExpect(jsonPath("$.revenue").value(118.0));
        mvc.perform(as(get("/api/admin/audit"), 1, "ADMIN")).andExpect(jsonPath("$", hasSize(1)));
        for (String adminOnly : new String[]{"/api/admin/orders/reports", "/api/admin/audit"}) {
            mvc.perform(customer(get(adminOnly), CUSTOMER)).andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.code").value("ROLE_NOT_ALLOWED"));
        }
        mvc.perform(as(get("/api/cart"), COURIER, "COURIER")).andExpect(status().isForbidden());
        mvc.perform(get("/api/cart")).andExpect(status().isUnauthorized());
    }

    // ---------------------------------------------------------------- helpers

    private void fillCart(long customer) throws Exception {
        mvc.perform(json(customer(post("/api/cart/items"), customer),
                "{\"restaurantId\":4,\"menuItemId\":101,\"quantity\":2}")).andExpect(status().isOk());
    }

    private ResultActions place(long customer) throws Exception {
        return mvc.perform(json(customer(post("/api/orders"), customer), "{\"locationId\":3}"));
    }

    private long placedOrder(long customer) throws Exception {
        fillCart(customer);
        String body = place(customer).andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return ((Number) JsonPath.read(body, "$.id")).longValue();
    }

    private ResultActions staff(long orderId, String next) throws Exception {
        return mvc.perform(json(as(put("/api/orders/" + orderId + "/status"), STAFF, "RESTAURANT_STAFF")
                .header("X-Restaurant-Id", RESTAURANT), "{\"status\":\"" + next + "\"}"));
    }

    private ResultActions courier(long orderId, String next) throws Exception {
        return mvc.perform(json(as(put("/api/internal/orders/" + orderId + "/status"), COURIER, "COURIER"),
                "{\"status\":\"" + next + "\"}"));
    }

    private String reference(long orderId) {
        return orders.findById(orderId).orElseThrow().reference;
    }

    private static Order order() {
        Order order = new Order();
        order.customerId = CUSTOMER;
        order.restaurantId = RESTAURANT;
        return order;
    }

    private static MockHttpServletRequestBuilder customer(MockHttpServletRequestBuilder request, long id) {
        return as(request, id, "CUSTOMER");
    }

    private static MockHttpServletRequestBuilder as(MockHttpServletRequestBuilder request, long id, String role) {
        return request.header("X-User-Id", id).header("X-Role", role);
    }

    private static MockHttpServletRequestBuilder json(MockHttpServletRequestBuilder request, String body) {
        return request.contentType(MediaType.APPLICATION_JSON).content(body);
    }

    private static FeignException feign(int status) {
        Request request = Request.create(Request.HttpMethod.POST, "http://remote/api", Map.of(), null,
                StandardCharsets.UTF_8, null);
        return FeignException.errorStatus("RemoteClient#call",
                Response.builder().status(status).reason("r").request(request).headers(Map.of()).build());
    }
}
