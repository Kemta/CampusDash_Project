package com.example.delivery_service;

import static org.hamcrest.Matchers.containsString;
import com.example.delivery_service.model.CampusLocation;
import com.example.delivery_service.model.DeliveryStatus;
import com.example.delivery_service.model.LocationType;
import com.example.delivery_service.repository.CampusLocationRepository;
import com.example.delivery_service.repository.DeliveryRepository;
import com.example.delivery_service.repository.NotificationRepository;
import com.github.tomakehurst.wiremock.http.Fault;
import com.github.tomakehurst.wiremock.junit5.WireMockExtension;
import com.jayway.jsonpath.JsonPath;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.equalTo;
import static com.github.tomakehurst.wiremock.client.WireMock.equalToJson;
import static com.github.tomakehurst.wiremock.client.WireMock.putRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo;
import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.wireMockConfig;
import static com.github.tomakehurst.wiremock.stubbing.Scenario.STARTED;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * End-to-end tests of the service with the real H2 database (Flyway), the aspects, and a WireMock stand-in for
 * order-service (Feign + RetryAspect + ExceptionHandlingAspect + GlobalExceptionHandler).
 */
@SpringBootTest(properties = {"campusdash.mock=false", "campusdash.retry.initial-backoff=10ms"})
@AutoConfigureMockMvc
class DeliveryFlowIntegrationTest {

    @RegisterExtension
    static WireMockExtension orderService = WireMockExtension.newInstance()
            .options(wireMockConfig().dynamicPort())
            .build();

    @DynamicPropertySource
    static void orderServiceUrl(DynamicPropertyRegistry registry) {
        registry.add("services.order.url", orderService::baseUrl);
    }

    @Autowired
    private MockMvc mvc;
    @Autowired
    private DeliveryRepository deliveries;
    @Autowired
    private NotificationRepository notifications;
    @Autowired
    private CampusLocationRepository locations;

    private Long libraryId;

    @BeforeEach
    void setUp() {
        notifications.deleteAll();
        deliveries.deleteAll();
        libraryId = locations.findAll().stream()
                .filter(location -> location.getName().equals("Central Library"))
                .findFirst()
                .orElseGet(() -> locations.save(new CampusLocation("Central Library", LocationType.LIBRARY, true)))
                .getId();
        orderService.resetAll();
    }

    // ---------------------------------------------------------------- sequence diagram 8.3

    @Test
    void readyOrderIsAcceptedAndDeliveredWithNotificationsAtEachStep() throws Exception {
        orderServiceAnswers(100, 200);

        // order-service creates the request when the order is READY (FR-25); repeating it changes nothing
        long deliveryId = createDelivery(100L);
        assertThat(createDelivery(100L)).isEqualTo(deliveryId);

        // couriers see it (FR-26)
        mvc.perform(as(get("/api/deliveries/available"), 30L, "COURIER"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].orderId", hasItem(100)));

        // a courier accepts (FR-27, UC-12): ASSIGNED here, OUT_FOR_DELIVERY at order-service, sent as that courier
        mvc.perform(as(post("/api/deliveries/" + deliveryId + "/accept"), 30L, "COURIER"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ASSIGNED"))
                .andExpect(jsonPath("$.courierId").value(30));
        orderService.verify(putRequestedFor(urlEqualTo("/api/internal/orders/100/status"))
                .withHeader("X-User-Id", equalTo("30"))
                .withHeader("X-Role", equalTo("COURIER"))
                .withRequestBody(equalToJson("{\"status\":\"OUT_FOR_DELIVERY\",\"reason\":null}")));

        // what order-service reads to check the courier
        mvc.perform(get("/api/deliveries/order/100?reference=ref-100"))
                .andExpect(jsonPath("$.orderId").value(100))
                .andExpect(jsonPath("$.courierId").value(30));

        // the courier delivers (FR-28, UC-13)
        mvc.perform(as(put("/api/deliveries/" + deliveryId + "/status"), 30L, "COURIER")
                        .contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"DELIVERED\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("DELIVERED"))
                .andExpect(jsonPath("$.deliveredAt").exists());
        orderService.verify(putRequestedFor(urlEqualTo("/api/internal/orders/100/status"))
                .withRequestBody(equalToJson("{\"status\":\"DELIVERED\",\"reason\":null}")));

        // customer, restaurant and courier were notified of both changes (FR-28), and can list them (FR-30)
        String[] expected = {"Order #100 has been delivered to Central Library.",
                "Order #100 is on the way to Central Library."};
        mvc.perform(as(get("/api/notifications"), 1L, "CUSTOMER"))
                .andExpect(jsonPath("$[*].message", contains(expected)));
        mvc.perform(as(get("/api/notifications"), 40L, "RESTAURANT_STAFF").header("X-Restaurant-Id", "2"))
                .andExpect(jsonPath("$[*].message", contains(expected)));
        mvc.perform(as(get("/api/notifications"), 30L, "COURIER"))
                .andExpect(jsonPath("$[*].message", contains(expected[0], expected[1],
                        "New delivery request: order #100 to Central Library.")));
    }

    @Test
    void onlyOneOfTwoCouriersGetsTheRequest() throws Exception {
        orderServiceAnswers(101, 200);
        long deliveryId = createDelivery(101L);

        ExecutorService pool = Executors.newFixedThreadPool(2);
        CountDownLatch start = new CountDownLatch(1);
        try {
            List<Future<Integer>> results = new ArrayList<>();
            for (long courier : new long[]{31L, 32L}) {
                Callable<Integer> accept = () -> {
                    start.await();
                    return mvc.perform(as(post("/api/deliveries/" + deliveryId + "/accept"), courier, "COURIER"))
                            .andReturn().getResponse().getStatus();
                };
                results.add(pool.submit(accept));
            }
            start.countDown();
            List<Integer> statuses = new ArrayList<>();
            for (Future<Integer> result : results) {
                statuses.add(result.get(30, TimeUnit.SECONDS));
            }
            assertThat(statuses).containsExactlyInAnyOrder(200, 409);
        } finally {
            pool.shutdownNow();
        }
        orderService.verify(1, putRequestedFor(urlEqualTo("/api/internal/orders/101/status")));

        // UC-12 alternative 2a: a later courier is told the request is no longer available
        mvc.perform(as(post("/api/deliveries/" + deliveryId + "/accept"), 33L, "COURIER"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("DELIVERY_ALREADY_ASSIGNED"))
                .andExpect(jsonPath("$.path").value("/api/deliveries/" + deliveryId + "/accept"));
    }

    @Test
    void aCourierSeesOnlyTheirOwnDeliveriesThatAreOnTheWay() throws Exception {
        orderServiceAnswers(150, 200);
        long deliveryId = createDelivery(150L);
        mvc.perform(as(get("/api/deliveries/mine"), 50L, "COURIER"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(0));

        mvc.perform(as(post("/api/deliveries/" + deliveryId + "/accept"), 50L, "COURIER")).andExpect(status().isOk());
        mvc.perform(as(get("/api/deliveries/mine"), 50L, "COURIER"))
                .andExpect(jsonPath("$[*].orderId", contains(150)))
                .andExpect(jsonPath("$[0].location.name").value("Central Library"));
        mvc.perform(as(get("/api/deliveries/mine"), 51L, "COURIER")).andExpect(jsonPath("$.length()").value(0));
        mvc.perform(as(get("/api/deliveries/mine"), 50L, "CUSTOMER")).andExpect(status().isForbidden());

        mvc.perform(as(put("/api/deliveries/" + deliveryId + "/status"), 50L, "COURIER")
                .contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"DELIVERED\"}")).andExpect(status().isOk());
        mvc.perform(as(get("/api/deliveries/mine"), 50L, "COURIER")).andExpect(jsonPath("$.length()").value(0));
    }

    // ---------------------------------------------------------------- RetryAspect / ExceptionHandlingAspect

    @Test
    void aTransientOrderServiceFailureIsRetried() throws Exception {
        orderService.stubFor(MockPut.status(102).inScenario("flaky").whenScenarioStateIs(STARTED)
                .willReturn(aResponse().withStatus(503)).willSetStateTo("up"));
        orderService.stubFor(MockPut.status(102).inScenario("flaky").whenScenarioStateIs("up")
                .willReturn(aResponse().withStatus(200)));
        long deliveryId = createDelivery(102L);

        mvc.perform(as(post("/api/deliveries/" + deliveryId + "/accept"), 31L, "COURIER"))
                .andExpect(status().isOk());
        orderService.verify(2, putRequestedFor(urlEqualTo("/api/internal/orders/102/status")));
    }

    @Test
    void orderServiceStillDownAfterThreeAttemptsGives503AndReleasesTheRequest() throws Exception {
        orderServiceAnswers(103, 503);
        long deliveryId = createDelivery(103L);

        mvc.perform(as(post("/api/deliveries/" + deliveryId + "/accept"), 31L, "COURIER"))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.code").value("SERVICE_UNAVAILABLE"));
        orderService.verify(3, putRequestedFor(urlEqualTo("/api/internal/orders/103/status")));
        assertThat(deliveries.findByOrderReference("ref-103").orElseThrow().getStatus()).isEqualTo(DeliveryStatus.PENDING);
    }

    @Test
    void unreachableOrderServiceIsRetriedThenGives503() throws Exception {
        orderService.stubFor(MockPut.status(104).willReturn(aResponse().withFault(Fault.CONNECTION_RESET_BY_PEER)));
        long deliveryId = createDelivery(104L);

        mvc.perform(as(post("/api/deliveries/" + deliveryId + "/accept"), 31L, "COURIER"))
                .andExpect(status().isServiceUnavailable());
        orderService.verify(3, putRequestedFor(urlEqualTo("/api/internal/orders/104/status")));
    }

    @Test
    void anOrderServiceRejectionIsNotRetriedAndExplained() throws Exception {
        orderService.stubFor(MockPut.status(105).willReturn(aResponse().withStatus(409)
                .withHeader("Content-Type", "application/json")
                .withBody("{\"status\":409,\"message\":\"Invalid transition from CANCELLED to OUT_FOR_DELIVERY\"}")));
        long deliveryId = createDelivery(105L);

        mvc.perform(as(post("/api/deliveries/" + deliveryId + "/accept"), 31L, "COURIER"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("UPSTREAM_REJECTED"))
                .andExpect(jsonPath("$.message").value("Another CampusDash service rejected the request "
                        + "(HTTP 409): Invalid transition from CANCELLED to OUT_FOR_DELIVERY"));
        orderService.verify(1, putRequestedFor(urlEqualTo("/api/internal/orders/105/status")));
        assertThat(deliveries.findByOrderReference("ref-105").orElseThrow().getStatus()).isEqualTo(DeliveryStatus.PENDING);
    }

    // ---------------------------------------------------------------- roles, validation, error format

    @Test
    void deliveryRulesAndConsistentErrors() throws Exception {
        orderServiceAnswers(106, 200);
        long deliveryId = createDelivery(106L);
        mvc.perform(as(post("/api/deliveries/" + deliveryId + "/accept"), 31L, "COURIER"))
                .andExpect(status().isOk());

        mvc.perform(get("/api/deliveries/available"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("MISSING_IDENTITY"));
        mvc.perform(as(get("/api/deliveries/available"), 1L, "CUSTOMER"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("ROLE_NOT_ALLOWED"));
        mvc.perform(as(put("/api/deliveries/" + deliveryId + "/status"), 32L, "COURIER")
                        .contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"DELIVERED\"}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("NOT_ASSIGNED_COURIER"));
        mvc.perform(as(put("/api/deliveries/" + deliveryId + "/status"), 31L, "COURIER")
                        .contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"FLYING\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("MALFORMED_REQUEST"))
                .andExpect(jsonPath("$.message").value("Field 'status' has an invalid value."));
        mvc.perform(post("/api/deliveries").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"orderId\":-1,\"customerId\":1}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.fieldErrors", hasSize(4)));
        mvc.perform(get("/api/deliveries/order/999999?reference=ref-999999"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("DELIVERY_NOT_FOUND"));
        mvc.perform(get("/api/no-such-endpoint"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"));
    }

    // ---------------------------------------------------------------- campus locations (FR-29)

    @Test
    void adminManagesLocationsAndTheChangesAreAudited() throws Exception {
        String name = "Engineering Hall " + System.nanoTime();
        MvcResult created = mvc.perform(as(post("/api/locations"), 1L, "ADMIN")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"" + name + "\",\"type\":\"LECTURE_HALL\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.active").value(true))
                .andReturn();
        long id = ((Number) JsonPath.read(created.getResponse().getContentAsString(), "$.id")).longValue();

        mvc.perform(as(post("/api/locations"), 30L, "COURIER").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Other\",\"type\":\"OTHER\"}"))
                .andExpect(status().isForbidden());
        mvc.perform(as(post("/api/locations"), 1L, "ADMIN").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"" + name + "\",\"type\":\"OTHER\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("CONFLICT"));

        mvc.perform(as(put("/api/locations/" + id), 1L, "ADMIN").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"" + name + "\",\"type\":\"LECTURE_HALL\",\"active\":false}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.active").value(false));
        mvc.perform(get("/api/locations/" + id)) // order-service validates locations through this
                .andExpect(jsonPath("$.active").value(false));
        mvc.perform(get("/api/locations"))
                .andExpect(jsonPath("$[*].name", hasItem(name)));
        mvc.perform(post("/api/deliveries").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"orderId\":107,\"orderReference\":\"ref-107\",\"customerId\":1,\"restaurantId\":2,\"locationId\":" + id + "}"))
                .andExpect(status().isCreated()); // order placed before the location was deactivated (FR-25)

        // NFR-07, FR-32: who, when, old and new values, for the admin only
        mvc.perform(as(get("/api/admin/audit/locations"), 1L, "ADMIN"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].action").value("LOCATION_UPDATED"))
                .andExpect(jsonPath("$[0].actorId").value(1))
                .andExpect(jsonPath("$[0].targetId").value(String.valueOf(id)))
                .andExpect(jsonPath("$[0].oldValue", containsString("active=true")))
                .andExpect(jsonPath("$[0].newValue", containsString("active=false")))
                .andExpect(jsonPath("$[1].action").value("LOCATION_CREATED")); // the refused duplicate is not there
        mvc.perform(as(get("/api/admin/audit/locations"), 30L, "COURIER")).andExpect(status().isForbidden());
    }

    // ---------------------------------------------------------------- couriers and read state

    @Test
    void couriersAreToldAboutANewRequestAndCanMarkItRead() throws Exception {
        createDelivery(110L);
        createDelivery(110L); // repeated: no second notice

        MvcResult list = mvc.perform(as(get("/api/notifications"), 30L, "COURIER"))
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].message").value("New delivery request: order #110 to Central Library."))
                .andExpect(jsonPath("$[0].read").value(false))
                .andReturn();
        int id = JsonPath.read(list.getResponse().getContentAsString(), "$[0].id");

        mvc.perform(as(put("/api/notifications/" + id + "/read"), 30L, "COURIER"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.read").value(true));
        mvc.perform(as(put("/api/notifications/" + id + "/read"), 30L, "COURIER")).andExpect(status().isOk());
        mvc.perform(as(get("/api/notifications"), 30L, "COURIER")).andExpect(jsonPath("$[0].read").value(true));
        mvc.perform(as(get("/api/notifications"), 31L, "COURIER")).andExpect(jsonPath("$[0].read").value(false));

        mvc.perform(as(get("/api/notifications"), 5L, "CUSTOMER")).andExpect(jsonPath("$", hasSize(0)));
        mvc.perform(as(put("/api/notifications/" + id + "/read"), 5L, "CUSTOMER"))
                .andExpect(status().isNotFound());

        // the READY notice of the order itself still reaches customer and restaurant
        mvc.perform(post("/api/notifications").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"orderId\":110,\"orderReference\":\"ref-110\",\"customerId\":1,\"restaurantId\":2,\"status\":\"READY\"}"))
                .andExpect(jsonPath("$", hasSize(2)));
    }

    @Test
    void whenTheAnswerIsLostButTheOrderWasUpdatedTheCourierKeepsTheDelivery() throws Exception {
        orderServiceAnswers(111, 503);
        orderService.stubFor(com.github.tomakehurst.wiremock.client.WireMock.get(urlEqualTo("/api/orders/111"))
                .willReturn(aResponse().withHeader("Content-Type", "application/json")
                        .withBody("{\"id\":111,\"status\":\"OUT_FOR_DELIVERY\",\"courierId\":31}")));
        long deliveryId = createDelivery(111L);

        mvc.perform(as(post("/api/deliveries/" + deliveryId + "/accept"), 31L, "COURIER"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.courierId").value(31));
        assertThat(deliveries.findByOrderReference("ref-111").orElseThrow().getStatus()).isEqualTo(DeliveryStatus.ASSIGNED);
    }

    // ---------------------------------------------------------------- notifications from order-service (UC-17)

    @Test
    void orderNoticesAreNotifiedOnce() throws Exception {
        String notice = "{\"orderId\":200,\"orderReference\":\"ref-200\",\"customerId\":5,\"restaurantId\":2,\"status\":\"ACCEPTED\"}";

        mvc.perform(post("/api/notifications").contentType(MediaType.APPLICATION_JSON).content(notice))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(2)));
        mvc.perform(post("/api/notifications").contentType(MediaType.APPLICATION_JSON).content(notice))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(0)));
        mvc.perform(as(get("/api/notifications"), 5L, "CUSTOMER"))
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].message").value("Order #200 was accepted by the restaurant."));
    }

    @Test
    void theSameNoticeAndDeliveryRequestAtTheSameMomentAreSavedOnce() throws Exception {
        for (int round = 0; round < 10; round++) {
            long order = 300 + round;
            String notice = "{\"orderId\":" + order + ",\"orderReference\":\"ref-" + order
                    + "\",\"customerId\":5,\"restaurantId\":2,\"status\":\"READY\"}";
            assertThat(atTheSameMoment(() -> mvc.perform(post("/api/notifications")
                    .contentType(MediaType.APPLICATION_JSON).content(notice)).andReturn().getResponse().getStatus()))
                    .containsOnly(200);
            assertThat(new HashSet<>(atTheSameMoment(() -> createDelivery(order)))).hasSize(1);
        }
        assertThat(notifications.count()).isEqualTo(10 * 3); // customer, restaurant and the notice to the couriers
        assertThat(deliveries.count()).isEqualTo(10);
    }

    private static <T> List<T> atTheSameMoment(Callable<T> call) throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(4);
        CountDownLatch start = new CountDownLatch(1);
        try {
            List<Future<T>> calls = new ArrayList<>();
            for (int i = 0; i < 4; i++) {
                calls.add(pool.submit(() -> {
                    start.await();
                    return call.call();
                }));
            }
            start.countDown();
            List<T> results = new ArrayList<>();
            for (Future<T> result : calls) {
                results.add(result.get(30, TimeUnit.SECONDS));
            }
            return results;
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    void openApiDocumentIsPublished() throws Exception {
        mvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.info.title").value("CampusDash Delivery & Notification Service"))
                .andExpect(jsonPath("$.paths['/api/deliveries/{id}/accept'].post").exists());
    }

    // ---------------------------------------------------------------- helpers

    private void orderServiceAnswers(int orderId, int httpStatus) {
        orderService.stubFor(MockPut.status(orderId).willReturn(aResponse().withStatus(httpStatus)));
    }

    private long createDelivery(long orderId) throws Exception {
        MvcResult result = mvc.perform(post("/api/deliveries").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"orderId\":" + orderId + ",\"orderReference\":\"ref-" + orderId + "\",\"customerId\":1,\"restaurantId\":2,\"locationId\":"
                                + libraryId + ",\"scheduledTime\":\"2026-12-13T13:30:00\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("PENDING"))
                .andReturn();
        return ((Number) JsonPath.read(result.getResponse().getContentAsString(), "$.id")).longValue();
    }

    private static MockHttpServletRequestBuilder as(MockHttpServletRequestBuilder request, long userId, String role) {
        return request.header("X-User-Id", String.valueOf(userId)).header("X-Role", role);
    }

    private static MockHttpServletRequestBuilder put(String url) {
        return MockMvcRequestBuilders.put(url);
    }

    /** WireMock stub for order-service's {@code PUT /api/orders/{id}/status}. */
    private static final class MockPut {

        static com.github.tomakehurst.wiremock.client.MappingBuilder status(int orderId) {
            return com.github.tomakehurst.wiremock.client.WireMock.put(urlEqualTo("/api/internal/orders/" + orderId + "/status"));
        }
    }
}
