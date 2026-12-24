package com.example.restaurant_service;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;

/** The whole service with its database and aspects: roles, ownership and the audit log (FR-08 to FR-11, NFR-07). */
@SpringBootTest
@AutoConfigureMockMvc
class RestaurantAdminIntegrationTest {

    @Autowired
    private MockMvc mvc;

    @Test
    void rolesOwnershipAndAudit() throws Exception {
        String body = "{\"name\":\"Kiosk\",\"location\":\"Gate 3\"}";
        mvc.perform(json(as(post("/api/restaurants"), 5, "CUSTOMER", null), body)).andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("ROLE_NOT_ALLOWED"));
        String created = mvc.perform(json(as(post("/api/restaurants"), 1, "ADMIN", null), body))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.location").value("Gate 3"))
                .andReturn().getResponse().getContentAsString();
        int id = JsonPath.read(created, "$.id");

        // staff manage only their own restaurant
        mvc.perform(as(patch("/api/restaurants/" + id + "/open"), 40, "RESTAURANT_STAFF", 999)).andExpect(status().isForbidden());
        mvc.perform(as(patch("/api/restaurants/" + id + "/open"), 40, "RESTAURANT_STAFF", id))
                .andExpect(status().isOk()).andExpect(jsonPath("$.open").value(true));
        String item = mvc.perform(json(as(post("/api/restaurants/" + id + "/menu"), 40, "RESTAURANT_STAFF", id),
                        "{\"name\":\"Tea\",\"price\":10}")).andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        int itemId = JsonPath.read(item, "$.id");
        mvc.perform(as(delete("/api/restaurants/" + id + "/menu/" + itemId), 40, "RESTAURANT_STAFF", id))
                .andExpect(status().isNoContent());

        // an update without location keeps it (older clients do not send it)
        mvc.perform(json(as(put("/api/restaurants/" + id), 1, "ADMIN", null), "{\"name\":\"Kiosk 2\"}"))
                .andExpect(jsonPath("$.location").value("Gate 3"));
        mvc.perform(as(delete("/api/restaurants/" + id), 1, "ADMIN", null)).andExpect(status().isNoContent());

        mvc.perform(as(get("/api/admin/audit/restaurants"), 40, "RESTAURANT_STAFF", id)).andExpect(status().isForbidden());
        mvc.perform(as(get("/api/admin/audit/restaurants"), 1, "ADMIN", null))
                .andExpect(jsonPath("$", hasSize(6))) // nothing for the two refused calls
                .andExpect(jsonPath("$[0].action").value("RESTAURANT_DEACTIVATED"))
                .andExpect(jsonPath("$[0].oldValue", containsString("active=true")))
                .andExpect(jsonPath("$[0].newValue", containsString("active=false")))
                .andExpect(jsonPath("$[2].action").value("MENU_ITEM_REMOVED"))
                .andExpect(jsonPath("$[2].actorId").value(40))
                .andExpect(jsonPath("$[2].newValue").isEmpty())
                .andExpect(jsonPath("$[5].action").value("RESTAURANT_CREATED"))
                .andExpect(jsonPath("$[5].oldValue").isEmpty());
    }

    private static MockHttpServletRequestBuilder as(MockHttpServletRequestBuilder request, long id, String role,
                                                    Integer restaurantId) {
        request.header("X-User-Id", id).header("X-Role", role);
        return restaurantId == null ? request : request.header("X-Restaurant-Id", restaurantId);
    }

    private static MockHttpServletRequestBuilder json(MockHttpServletRequestBuilder request, String body) {
        return request.contentType(MediaType.APPLICATION_JSON).content(body);
    }
}
