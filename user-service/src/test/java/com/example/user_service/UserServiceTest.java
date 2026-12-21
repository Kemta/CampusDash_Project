package com.example.user_service;

import com.example.user_service.model.User;
import com.example.user_service.repository.UserRepository;
import com.jayway.jsonpath.JsonPath;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.nio.charset.StandardCharsets;
import java.time.Duration;

import javax.crypto.spec.SecretKeySpec;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** The whole service with its H2 database and the shared aspects. */
@SpringBootTest
@AutoConfigureMockMvc
class UserServiceTest {

    private static final String PASSWORD = "correct-horse";

    @Autowired
    private MockMvc mvc;
    @Autowired
    private UserRepository users;
    @Autowired
    private JdbcTemplate jdbc;
    @Value("${campusdash.jwt.secret}")
    private String secret;

    @BeforeEach
    void emptyDatabase() {
        users.deleteAll();
    }

    // ------------------------------------------------------------------ registration (FR-01)

    @Test
    void registerCreatesACustomerWithAHashedPassword() throws Exception {
        String body = register("23p0001", "Mona@Campus.edu")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.campusId").value("23P0001"))
                .andExpect(jsonPath("$.email").value("mona@campus.edu"))
                .andExpect(jsonPath("$.role").value("CUSTOMER"))
                .andExpect(jsonPath("$.customerType").value("STUDENT"))
                .andExpect(jsonPath("$.active").value(true))
                .andReturn().getResponse().getContentAsString();

        assertThat(body).doesNotContainIgnoringCase("password");
        User saved = users.findByCampusId("23P0001").orElseThrow();
        assertThat(saved.getPasswordHash()).startsWith("$2").isNotEqualTo(PASSWORD);
    }

    @Test
    void nobodyCanRegisterAsAdmin() throws Exception {
        json(post("/api/auth/register"), """
                {"campusId":"23P0002","name":"Eve","email":"eve@campus.edu","password":"correct-horse",
                 "customerType":"STUDENT","role":"ADMIN"}""");

        assertThat(users.findAll()).noneMatch(user -> user.getRole().name().equals("ADMIN"));
    }

    @Test
    void campusIdAndEmailMustBeUnique() throws Exception {
        register("23P0001", "mona@campus.edu").andExpect(status().isCreated());

        register("23p0001", "other@campus.edu").andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("CAMPUS_ID_TAKEN"));
        register("23P0009", "MONA@campus.edu").andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("EMAIL_TAKEN"));
        assertThat(users.count()).isEqualTo(1);
    }

    @Test
    void invalidRegistrationIsRejected() throws Exception {
        json(post("/api/auth/register"), """
                {"campusId":"!","name":"","email":"no-email","password":"short"}""")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.fieldErrors").isNotEmpty());

        // 40 letters, but more than 72 bytes
        json(post("/api/auth/register"), """
                {"campusId":"23P0003","name":"Ali","email":"ali@campus.edu","password":"%s",
                 "customerType":"STAFF"}""".formatted("\u0633".repeat(40)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("PASSWORD_TOO_LONG"));
        assertThat(users.count()).isZero();
    }

    // ------------------------------------------------------------------ login (FR-02)

    @Test
    void loginReturnsATokenTheGatewayCanCheck() throws Exception {
        register("23P0001", "mona@campus.edu");

        String body = login("23p0001", PASSWORD).andExpect(status().isOk())
                .andExpect(jsonPath("$.expiresInSeconds").value(7200))
                .andExpect(jsonPath("$.user.campusId").value("23P0001"))
                .andReturn().getResponse().getContentAsString();

        Jwt token = decoder(secret).decode(JsonPath.read(body, "$.token"));
        assertThat(token.getSubject()).isEqualTo(users.findByCampusId("23P0001").orElseThrow().getId().toString());
        assertThat(token.getClaimAsString("iss")).isEqualTo("campusdash");
        assertThat(token.getClaimAsString("campusId")).isEqualTo("23P0001");
        assertThat(token.getClaimAsString("role")).isEqualTo("CUSTOMER");
        assertThat(token.hasClaim("restaurantId")).isFalse();
        assertThat(Duration.between(token.getIssuedAt(), token.getExpiresAt())).isEqualTo(Duration.ofHours(2));
    }

    @Test
    void wrongPasswordAndUnknownUserGiveTheSameError() throws Exception {
        register("23P0001", "mona@campus.edu");

        for (String campusId : new String[]{"23P0001", "99X9999"}) {
            login(campusId, "wrong-password").andExpect(status().isUnauthorized())
                    .andExpect(jsonPath("$.code").value("INVALID_CREDENTIALS"))
                    .andExpect(jsonPath("$.message").value("Wrong campus ID or password."))
                    .andExpect(jsonPath("$.token").doesNotExist());
        }
    }

    @Test
    void deactivatedUserCannotLogInOrUseTheProfile() throws Exception {
        register("23P0001", "mona@campus.edu");
        jdbc.update("update users set active = false");

        login("23P0001", PASSWORD).andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("ACCOUNT_DISABLED"));
        mvc.perform(get("/api/users/me").header("X-User-Id", id("23P0001")).header("X-Role", "CUSTOMER"))
                .andExpect(status().isForbidden());
    }

    // ------------------------------------------------------------------ profile (FR-04)

    @Test
    void userSeesAndChangesTheirOwnProfile() throws Exception {
        register("23P0001", "mona@campus.edu");
        Long id = id("23P0001");

        json(put("/api/users/me").header("X-User-Id", id).header("X-Role", "CUSTOMER"), """
                {"name":"Mona Adel","email":"mona.adel@campus.edu"}""")
                .andExpect(status().isOk());

        mvc.perform(get("/api/users/me").header("X-User-Id", id).header("X-Role", "CUSTOMER"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.campusId").value("23P0001"))
                .andExpect(jsonPath("$.name").value("Mona Adel"))
                .andExpect(jsonPath("$.email").value("mona.adel@campus.edu"));
    }

    @Test
    void profileCannotTakeAnotherUsersEmail() throws Exception {
        register("23P0001", "mona@campus.edu");
        register("23P0002", "omar@campus.edu");

        json(put("/api/users/me").header("X-User-Id", id("23P0002")).header("X-Role", "CUSTOMER"), """
                {"name":"Omar","email":"mona@campus.edu"}""")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("EMAIL_TAKEN"));
    }

    @Test
    void profileNeedsALoggedInUser() throws Exception {
        mvc.perform(get("/api/users/me")).andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("MISSING_IDENTITY"));
    }

    // ------------------------------------------------------------------ helpers

    private ResultActions register(String campusId, String email) throws Exception {
        return json(post("/api/auth/register"), """
                {"campusId":"%s","name":"Mona","email":"%s","password":"%s","customerType":"STUDENT"}"""
                .formatted(campusId, email, PASSWORD));
    }

    private ResultActions login(String campusId, String password) throws Exception {
        return json(post("/api/auth/login"), """
                {"campusId":"%s","password":"%s"}""".formatted(campusId, password));
    }

    private ResultActions json(MockHttpServletRequestBuilder request,
                               String body) throws Exception {
        return mvc.perform(request.contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private Long id(String campusId) {
        return users.findByCampusId(campusId).orElseThrow().getId();
    }

    private static NimbusJwtDecoder decoder(String secret) {
        return NimbusJwtDecoder
                .withSecretKey(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"))
                .macAlgorithm(MacAlgorithm.HS256).build();
    }
}
