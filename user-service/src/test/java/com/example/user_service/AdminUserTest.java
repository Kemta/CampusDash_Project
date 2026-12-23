package com.example.user_service;

import com.example.campusdashcommon.Role;
import com.example.user_service.model.CustomerType;
import com.example.user_service.model.User;
import com.example.user_service.repository.UserRepository;
import com.example.user_service.service.AdminBootstrap;
import com.jayway.jsonpath.JsonPath;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.nio.charset.StandardCharsets;
import java.util.Base64;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Part 3: admin user management (FR-31), the first admin, password change and the internal summary. */
@SpringBootTest
@AutoConfigureMockMvc
class AdminUserTest {

    private static final String PASSWORD = "correct-horse";

    @Autowired
    private MockMvc mvc;
    @Autowired
    private UserRepository users;
    @Autowired
    private PasswordEncoder passwords;
    @Autowired
    private AdminBootstrap bootstrap;

    private Long adminId;
    private Long customerId;

    @BeforeEach
    void setUp() {
        users.deleteAll();
        adminId = save("ADM0001", Role.ADMIN, null, null).getId();
        customerId = save("23P0001", Role.CUSTOMER, CustomerType.STUDENT, null).getId();
    }

    @Test
    void adminCreatesRestaurantStaffWhoGetsTheRestaurantInTheirToken() throws Exception {
        json(asAdmin(post("/api/admin/users")), """
                {"campusId":"STF0001","name":"Hany","email":"hany@campus.edu","password":"%s",
                 "role":"RESTAURANT_STAFF","restaurantId":4,"customerType":"STUDENT"}""".formatted(PASSWORD))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.role").value("RESTAURANT_STAFF"))
                .andExpect(jsonPath("$.restaurantId").value(4))
                .andExpect(jsonPath("$.customerType").isEmpty());

        String token = JsonPath.read(login("STF0001", PASSWORD).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(), "$.token");
        String claims = new String(Base64.getUrlDecoder().decode(token.split("\\.")[1]), StandardCharsets.UTF_8);
        assertThat(claims).contains("\"role\":\"RESTAURANT_STAFF\"").contains("\"restaurantId\":4");
    }

    @Test
    void roleDetailsAreRequired() throws Exception {
        json(asAdmin(post("/api/admin/users")), """
                {"campusId":"STF0002","name":"Hany","email":"h2@campus.edu","password":"%s","role":"RESTAURANT_STAFF"}"""
                .formatted(PASSWORD))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("ROLE_DETAILS_MISSING"));
        json(asAdmin(put("/api/admin/users/" + customerId + "/role")), """
                {"role":"CUSTOMER"}""")
                .andExpect(status().isBadRequest());
    }

    @Test
    void onlyAdminsCanManageUsers() throws Exception {
        mvc.perform(get("/api/admin/users").header("X-User-Id", customerId).header("X-Role", "CUSTOMER"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("ROLE_NOT_ALLOWED"));
        mvc.perform(get("/api/admin/users"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("MISSING_IDENTITY"));
        json(post("/api/admin/users").header("X-User-Id", customerId).header("X-Role", "CUSTOMER"), """
                {"campusId":"EVE0001","name":"Eve","email":"eve@campus.edu","password":"%s","role":"ADMIN"}"""
                .formatted(PASSWORD))
                .andExpect(status().isForbidden());
        assertThat(users.findByCampusId("EVE0001")).isEmpty();
    }

    @Test
    void adminListsUsersByRole() throws Exception {
        mvc.perform(asAdmin(get("/api/admin/users")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2));
        mvc.perform(asAdmin(get("/api/admin/users?role=CUSTOMER")))
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].campusId").value("23P0001"));
        mvc.perform(asAdmin(get("/api/admin/users/999999")))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("USER_NOT_FOUND"));
    }

    @Test
    void adminActionsAreAuditedWithoutPasswords() throws Exception {
        json(asAdmin(put("/api/admin/users/" + customerId + "/status")), """
                {"active":false}""").andExpect(status().isOk());
        json(asAdmin(put("/api/admin/users/" + adminId + "/status")), """
                {"active":false}""").andExpect(status().isConflict()); // refused, so not recorded
        json(put("/api/users/me/password").header("X-User-Id", adminId).header("X-Role", "ADMIN"), """
                {"currentPassword":"%s","newPassword":"another-secret"}""".formatted(PASSWORD))
                .andExpect(status().isNoContent());

        String audit = mvc.perform(asAdmin(get("/api/admin/audit/users")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].action").value("PASSWORD_CHANGED"))
                .andExpect(jsonPath("$[1].action").value("USER_STATUS_CHANGED"))
                .andExpect(jsonPath("$[1].actorId").value(adminId))
                .andExpect(jsonPath("$[1].targetId").value(customerId.toString()))
                .andReturn().getResponse().getContentAsString();
        assertThat((String) JsonPath.read(audit, "$[1].oldValue")).contains("active=true");
        assertThat((String) JsonPath.read(audit, "$[1].newValue")).contains("active=false");
        assertThat(audit).doesNotContain("another-secret").doesNotContain(PASSWORD);
        mvc.perform(get("/api/admin/audit/users").header("X-User-Id", customerId).header("X-Role", "CUSTOMER"))
                .andExpect(status().isForbidden());
    }

    @Test
    void changingTheRoleDropsDetailsOfTheOldRole() throws Exception {
        json(asAdmin(put("/api/admin/users/" + customerId + "/role")), """
                {"role":"COURIER"}""")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.role").value("COURIER"))
                .andExpect(jsonPath("$.customerType").isEmpty());
    }

    @Test
    void deactivatedUserCannotLogInUntilReactivated() throws Exception {
        json(asAdmin(put("/api/admin/users/" + customerId + "/status")), """
                {"active":false}""")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.active").value(false));
        login("23P0001", PASSWORD).andExpect(status().isForbidden());

        json(asAdmin(put("/api/admin/users/" + customerId + "/status")), """
                {"active":true}""");
        login("23P0001", PASSWORD).andExpect(status().isOk());
    }

    @Test
    void adminCannotLockThemselvesOut() throws Exception {
        json(asAdmin(put("/api/admin/users/" + adminId + "/status")), """
                {"active":false}""")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("OWN_ACCOUNT"));
        json(asAdmin(put("/api/admin/users/" + adminId + "/role")), """
                {"role":"COURIER"}""")
                .andExpect(status().isConflict());
        assertThat(users.findById(adminId).orElseThrow().getRole()).isEqualTo(Role.ADMIN);
    }

    @Test
    void userChangesTheirPassword() throws Exception {
        json(asCustomer(put("/api/users/me/password")), """
                {"currentPassword":"wrong-password","newPassword":"new-password-1"}""")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("WRONG_PASSWORD"));
        json(asCustomer(put("/api/users/me/password")), """
                {"currentPassword":"%s","newPassword":"new-password-1"}""".formatted(PASSWORD))
                .andExpect(status().isNoContent());

        login("23P0001", PASSWORD).andExpect(status().isUnauthorized());
        login("23P0001", "new-password-1").andExpect(status().isOk());
    }

    @Test
    void otherServicesCanCheckWhetherACustomerIsAStudent() throws Exception {
        mvc.perform(get("/api/internal/users/" + customerId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.role").value("CUSTOMER"))
                .andExpect(jsonPath("$.student").value(true))
                .andExpect(jsonPath("$.active").value(true));
        mvc.perform(get("/api/internal/users/" + adminId))
                .andExpect(jsonPath("$.student").value(false));
    }

    @Test
    void firstAdminIsCreatedWhenThereIsNone() throws Exception {
        users.deleteAll();

        bootstrap.run(null);
        bootstrap.run(null); // a second start does not create another one

        assertThat(users.findAll()).hasSize(1).first()
                .satisfies(user -> assertThat(user.getRole()).isEqualTo(Role.ADMIN));
        login("ADMIN01", "admin-change-me").andExpect(status().isOk())
                .andExpect(jsonPath("$.user.role").value("ADMIN"));
    }

    // ------------------------------------------------------------------ helpers

    private User save(String campusId, Role role, CustomerType customerType, Long restaurantId) {
        return users.save(User.create(campusId, campusId, campusId.toLowerCase() + "@campus.edu",
                passwords.encode(PASSWORD), role, customerType, restaurantId));
    }

    private MockHttpServletRequestBuilder asAdmin(MockHttpServletRequestBuilder request) {
        return request.header("X-User-Id", adminId).header("X-Role", "ADMIN");
    }

    private MockHttpServletRequestBuilder asCustomer(MockHttpServletRequestBuilder request) {
        return request.header("X-User-Id", customerId).header("X-Role", "CUSTOMER");
    }

    private ResultActions login(String campusId, String password) throws Exception {
        return json(post("/api/auth/login"), """
                {"campusId":"%s","password":"%s"}""".formatted(campusId, password));
    }

    private ResultActions json(MockHttpServletRequestBuilder request, String body) throws Exception {
        return mvc.perform(request.contentType(MediaType.APPLICATION_JSON).content(body));
    }
}
