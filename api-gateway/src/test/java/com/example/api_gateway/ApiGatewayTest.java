package com.example.api_gateway;

import com.nimbusds.jose.jwk.source.ImmutableSecret;
import com.sun.net.httpserver.HttpServer;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import javax.crypto.spec.SecretKeySpec;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The real gateway on a random port, in front of five small stand-in services. Each stand-in answers with its
 * name, the path and the identity headers it received, so the tests see exactly what a service would get.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class ApiGatewayTest {

    private static final Map<String, HttpServer> SERVICES = new LinkedHashMap<>();
    private static final AtomicInteger CALLS = new AtomicInteger();

    static {
        for (String name : new String[]{"user", "restaurant", "order", "payment", "delivery"}) {
            SERVICES.put(name, standIn(name));
        }
    }

    @DynamicPropertySource
    static void serviceUrls(DynamicPropertyRegistry registry) {
        SERVICES.forEach((name, server) -> registry.add("services." + name + ".url",
                () -> "http://127.0.0.1:" + server.getAddress().getPort()));
    }

    @AfterAll
    static void stopStandIns() {
        SERVICES.values().forEach(server -> server.stop(0));
    }

    @Value("${local.server.port}")
    private int port;
    @Value("${campusdash.jwt.secret}")
    private String secret;

    private final HttpClient http = HttpClient.newBuilder().version(HttpClient.Version.HTTP_1_1).build();

    @BeforeEach
    void resetCounter() {
        CALLS.set(0);
    }

    // ------------------------------------------------------------------ token check (FR-05)

    @Test
    void validTokenIsForwardedAsIdentityHeaders() throws Exception {
        HttpResponse<String> response = send("GET", "/api/orders/history", token(5, "CUSTOMER", null));

        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(response.body()).isEqualTo("service=order path=/api/orders/history user=5 role=CUSTOMER restaurant=-");
    }

    @Test
    void restaurantStaffAlsoGetTheirRestaurant() throws Exception {
        assertThat(send("GET", "/api/orders/restaurant", token(9, "RESTAURANT_STAFF", 4L)).body())
                .endsWith("user=9 role=RESTAURANT_STAFF restaurant=4");
    }

    @Test
    void missingTokenIs401AndNothingIsForwarded() throws Exception {
        for (String header : new String[]{null, "Bearer ", "Basic abc"}) {
            HttpResponse<String> response = send("GET", "/api/orders/history", header);
            assertThat(response.statusCode()).isEqualTo(401);
            assertThat(response.body()).contains("\"code\":\"MISSING_TOKEN\"");
        }
        assertThat(CALLS).hasValue(0);
    }

    @Test
    void invalidTokensAre401() throws Exception {
        String valid = token(5, "CUSTOMER", null);
        String[] invalid = {
                "Bearer not-a-token",
                "Bearer " + valid.substring(0, valid.length() - 3) + "abc",                    // changed signature
                "Bearer " + jwt("another-secret-that-is-long-enough-1234", "campusdash", "5", "CUSTOMER", null, 0),
                "Bearer " + jwt(secret, "someone-else", "5", "CUSTOMER", null, 0),             // wrong issuer
                "Bearer " + jwt(secret, "campusdash", "5", "CUSTOMER", null, -3),              // expired 1 hour ago
                "Bearer " + jwt(secret, "campusdash", "5", "BOSS", null, 0),                   // unknown role
                "Bearer " + jwt(secret, "campusdash", "abc", "CUSTOMER", null, 0)};            // not a user id
        for (String header : invalid) {
            HttpResponse<String> response = send("GET", "/api/orders/history", header);
            assertThat(response.statusCode()).as(header).isEqualTo(401);
            assertThat(response.body()).contains("\"code\":\"INVALID_TOKEN\"");
        }
        assertThat(CALLS).hasValue(0);
    }

    @Test
    void forgedIdentityHeadersAreReplaced() throws Exception {
        HttpRequest forged = request("GET", "/api/orders/history", token(5, "CUSTOMER", null))
                .header("X-User-Id", "1").header("X-Role", "ADMIN").header("X-Restaurant-Id", "7").build();
        assertThat(http.send(forged, HttpResponse.BodyHandlers.ofString()).body())
                .endsWith("user=5 role=CUSTOMER restaurant=-");

        HttpRequest anonymous = request("POST", "/api/auth/login", null)
                .header("X-User-Id", "1").header("X-Role", "ADMIN").build();
        assertThat(http.send(anonymous, HttpResponse.BodyHandlers.ofString()).body())
                .endsWith("user=- role=- restaurant=-");
    }

    // ------------------------------------------------------------------ routing

    @Test
    void loginAndRegisterNeedNoToken() throws Exception {
        assertThat(send("POST", "/api/auth/login", null).body()).startsWith("service=user path=/api/auth/login");
        assertThat(send("POST", "/api/auth/register", null).statusCode()).isEqualTo(200);
    }

    @Test
    void eachPathReachesItsService() throws Exception {
        String admin = token(1, "ADMIN", null);
        Map<String, String> expected = new LinkedHashMap<>();
        expected.put("/api/users/me", "user");
        expected.put("/api/admin/users", "user");
        expected.put("/api/admin/audit", "order");
        expected.put("/api/cart", "order");
        expected.put("/api/deliveries/available", "delivery");
        expected.put("/api/locations", "delivery");
        expected.put("/api/notifications", "delivery");
        expected.put("/api/restaurants", "restaurant");
        expected.put("/api/payments/history", "payment");
        for (Map.Entry<String, String> route : expected.entrySet()) {
            HttpResponse<String> response = send("GET", route.getKey(), admin);
            assertThat(response.statusCode()).as(route.getKey()).isEqualTo(200);
            assertThat(response.body()).as(route.getKey())
                    .startsWith("service=" + route.getValue() + " path=" + route.getKey() + " ");
        }
    }

    @Test
    void unknownPathIs404() throws Exception {
        assertThat(send("GET", "/api/nothing", token(1, "ADMIN", null)).statusCode()).isEqualTo(404);
        assertThat(CALLS).hasValue(0);
    }

    @Test
    void internalEndpointsCannotBeReachedFromOutside() throws Exception {
        String admin = token(1, "ADMIN", null);
        String[][] internal = {{"POST", "/api/deliveries"}, {"POST", "/api/deliveries/"},
                {"GET", "/api/deliveries/order/12"}, {"POST", "/api/notifications"},
                {"GET", "/api/internal/users/5"}, {"POST", "/api/menu/validate"}, {"POST", "/api/payments"},
                {"POST", "/api/payments/quote"}, {"POST", "/api/payments/12/refund"}};
        for (String[] call : internal) {
            HttpResponse<String> response = send(call[0], call[1], admin);
            assertThat(response.statusCode()).as(call[0] + " " + call[1]).isEqualTo(404);
        }
        assertThat(CALLS).hasValue(0);

        // the public endpoints next to them still work
        assertThat(send("POST", "/api/deliveries/3/accept", token(30, "COURIER", null)).statusCode()).isEqualTo(200);
        assertThat(send("GET", "/api/notifications", admin).statusCode()).isEqualTo(200);
    }

    // ------------------------------------------------------------------ helpers

    private HttpResponse<String> send(String method, String path, String authorization) throws Exception {
        return http.send(request(method, path, authorization).build(), HttpResponse.BodyHandlers.ofString());
    }

    private HttpRequest.Builder request(String method, String path, String authorization) {
        HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + path))
                .timeout(Duration.ofSeconds(10))
                .method(method, HttpRequest.BodyPublishers.ofString(method.equals("GET") ? "" : "{}"));
        if (authorization != null) {
            builder.header("Authorization", authorization);
        }
        return builder;
    }

    private String token(long userId, String role, Long restaurantId) {
        return "Bearer " + jwt(secret, "campusdash", Long.toString(userId), role, restaurantId, 0);
    }

    /** A token like the ones user-service creates, valid from now + hoursFromNow for 2 hours. */
    private static String jwt(String secret, String issuer, String subject, String role, Long restaurantId,
                              int hoursFromNow) {
        Instant issued = Instant.now().plus(Duration.ofHours(hoursFromNow));
        JwtClaimsSet.Builder claims = JwtClaimsSet.builder().issuer(issuer).subject(subject)
                .issuedAt(issued).expiresAt(issued.plus(Duration.ofHours(2))).claim("role", role);
        if (restaurantId != null) {
            claims.claim("restaurantId", restaurantId);
        }
        NimbusJwtEncoder encoder = new NimbusJwtEncoder(new ImmutableSecret<>(
                new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256")));
        return encoder.encode(JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(), claims.build()))
                .getTokenValue();
    }

    private static HttpServer standIn(String name) {
        try {
            HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
            server.createContext("/", exchange -> {
                CALLS.incrementAndGet();
                exchange.getRequestBody().readAllBytes();
                var headers = exchange.getRequestHeaders();
                String body = "service=" + name + " path=" + exchange.getRequestURI().getPath()
                        + " user=" + orDash(headers.getFirst("X-User-Id"))
                        + " role=" + orDash(headers.getFirst("X-Role"))
                        + " restaurant=" + orDash(headers.getFirst("X-Restaurant-Id"));
                byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
                exchange.sendResponseHeaders(200, bytes.length);
                exchange.getResponseBody().write(bytes);
                exchange.close();
            });
            server.start();
            return server;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static String orDash(String value) {
        return value == null ? "-" : value;
    }
}
