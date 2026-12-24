package com.neirah.servicedesk;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.httpBasic;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;

import com.neirah.servicedesk.config.MutableClock;
import com.neirah.servicedesk.demo.UserSeeder;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/** Shared helpers. Every test starts with an empty database and a fixed clock. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
abstract class ApiTest {
    static final Instant START = Instant.parse("2026-12-22T10:00:00Z");

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired JdbcClient db;
    @Autowired MutableClock clock;
    @Autowired UserSeeder users;

    record Response(int status, JsonNode body) {}

    @BeforeEach
    void reset() {
        for (String table : new String[] {"request_event", "service_request", "contact", "service_location",
                "customer", "technician_skill", "app_user"}) {
            db.sql("DELETE FROM " + table).update();
        }
        db.sql("UPDATE ref_counter SET current_no = 0").update();
        users.seed();
        clock.set(START);
    }

    Response call(String user, HttpMethod method, String url, Object body) throws Exception {
        var builder = request(method, url).with(httpBasic(user, "Demo@123"));
        if (body != null) builder.contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(body));
        var result = mvc.perform(builder).andReturn().getResponse();
        String text = result.getContentAsString();
        return new Response(result.getStatus(), text.isBlank() ? json.nullNode() : json.readTree(text));
    }

    Response get(String user, String url) throws Exception { return call(user, HttpMethod.GET, url, null); }

    long count(String table) {
        return db.sql("SELECT count(*) FROM " + table).query(Long.class).single();
    }

    long userId(String username) {
        return db.sql("SELECT id FROM app_user WHERE username = :u").param("u", username).query(Long.class).single();
    }

    /** Returns {customerId, locationId}. */
    long[] customer(String name, String phone, String email) throws Exception {
        var created = call("intake", HttpMethod.POST, "/customers",
                Map.of("name", name, "phone", phone, "email", email));
        long id = created.body().get("id").asLong();
        return new long[] {id, location(id, "Head office")};
    }

    long location(long customerId, String label) throws Exception {
        var updated = call("intake", HttpMethod.POST, "/customers/" + customerId + "/locations",
                Map.of("label", label, "address", "1 Test Road", "contactName", "Site contact",
                        "contactPhone", "077 111 2222"));
        JsonNode locations = updated.body().get("locations");
        return locations.get(locations.size() - 1).get("id").asLong();
    }

    Map<String, Object> requestBody(long[] customer, String priority) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("clientRequestId", UUID.randomUUID().toString());
        body.put("customerId", customer[0]);
        body.put("locationId", customer[1]);
        body.put("category", "ELECTRICAL");
        body.put("title", "Power failure");
        body.put("description", "No power in the office");
        body.put("priority", priority);
        return body;
    }

    JsonNode newRequest(long[] customer, String priority) throws Exception {
        return call("intake", HttpMethod.POST, "/requests", requestBody(customer, priority)).body();
    }

    Response move(String user, JsonNode req, String status, Map<String, Object> extra) throws Exception {
        Map<String, Object> body = new LinkedHashMap<>(extra);
        body.put("status", status);
        body.put("version", req.get("version").asInt());
        return call(user, HttpMethod.PATCH, "/requests/" + req.get("id").asLong() + "/status", body);
    }

    JsonNode assigned(long[] customer) throws Exception {
        var triaged = move("intake", newRequest(customer, "NORMAL"), "TRIAGED", Map.of()).body();
        return move("coordinator", triaged, "ASSIGNED", Map.of("technicianId", userId("tech1"))).body();
    }
}
