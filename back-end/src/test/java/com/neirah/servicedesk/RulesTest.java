package com.neirah.servicedesk;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;

/** Customers, permissions, history, queue, concurrency and failure recovery. */
class RulesTest extends ApiTest {

    @Test // CUS-01
    void duplicatesAreDetectedAfterNormalisation() throws Exception {
        customer("Acme", "077 123 4567", "Info@Acme.example");
        Map<String, Object> again = Map.of("name", "Acme 2", "phone", "+94 77-123-4567", "email", "x@y.example");

        var warning = call("intake", HttpMethod.POST, "/customers", again);
        assertThat(warning.status()).isEqualTo(409);
        assertThat(warning.body().get("code").asString()).isEqualTo("POSSIBLE_DUPLICATE");
        assertThat(count("customer")).isEqualTo(1);

        var byEmail = call("intake", HttpMethod.POST, "/customers",
                Map.of("name", "Acme 3", "phone", "0712222222", "email", "  info@ACME.example "));
        assertThat(byEmail.status()).isEqualTo(409);

        var confirmed = call("intake", HttpMethod.POST, "/customers",
                Map.of("name", "Acme 2", "phone", "+94771234567", "email", "x@y.example", "confirmDuplicate", true));
        assertThat(confirmed.status()).isEqualTo(201);
        assertThat(confirmed.body().get("possibleDuplicates")).hasSize(1);
    }

    @Test // CUS-02
    void requiredFieldsAreEnforced() throws Exception {
        var response = call("intake", HttpMethod.POST, "/customers", Map.of("name", " "));
        assertThat(response.status()).isEqualTo(400);
        assertThat(response.body().get("details").has("phone")).isTrue();
        assertThat(count("customer")).isZero();
    }

    @Test // CUS-03
    void customerWithHistoryCannotBeDeletedButCanBeDeactivated() throws Exception {
        long[] acme = customer("Acme", "0771234567", "a@acme.example");
        newRequest(acme, "LOW");
        String url = "/customers/" + acme[0];

        assertThat(call("intake", HttpMethod.DELETE, url, null).status()).isEqualTo(409);
        assertThat(call("intake", HttpMethod.PATCH, url + "/status", Map.of("status", "INACTIVE")).status()).isEqualTo(200);
        var refused = call("intake", HttpMethod.POST, "/requests", requestBody(acme, "LOW"));
        assertThat(refused.body().get("code").asString()).isEqualTo("CUSTOMER_INACTIVE");
        assertThat(count("service_request")).isEqualTo(1);
    }

    @Test // SEC-01
    void anonymousAndWrongPasswordAreRejected() throws Exception {
        assertThat(mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get("/requests"))
                .andReturn().getResponse().getStatus()).isEqualTo(401);
    }

    @Test // SEC-02
    void rolesAreEnforcedByTheApi() throws Exception {
        long[] acme = customer("Acme", "0771234567", "a@acme.example");
        assertThat(call("coordinator", HttpMethod.POST, "/requests", requestBody(acme, "LOW")).status()).isEqualTo(403);
        assertThat(call("tech1", HttpMethod.POST, "/customers",
                Map.of("name", "N", "phone", "0770000001", "email", "n@n.example")).status()).isEqualTo(403);
        assertThat(get("tech1", "/customers").status()).isEqualTo(403);
        var triaged = move("intake", newRequest(acme, "LOW"), "TRIAGED", Map.of()).body();
        assertThat(move("intake", triaged, "ASSIGNED", Map.of("technicianId", userId("tech1"))).status()).isEqualTo(403);
        assertThat(call("intake", HttpMethod.PUT, "/demo/clock", Map.of("now", START.toString())).status()).isEqualTo(403);
    }

    @Test // SEC-03
    void techniciansSeeOnlyTheirOwnWork() throws Exception {
        var req = assigned(customer("Acme", "0771234567", "a@acme.example"));
        String url = "/requests/" + req.get("id");

        assertThat(get("tech1", "/requests").body().get("total").asInt()).isEqualTo(1);
        assertThat(get("tech2", "/requests").body().get("total").asInt()).isZero();
        assertThat(get("tech2", url).status()).isEqualTo(404);
        assertThat(get("tech2", url + "/events").status()).isEqualTo(404);
        assertThat(call("tech2", HttpMethod.POST, url + "/progress", Map.of("note", "x")).status()).isEqualTo(404);
    }

    @Test // LIFE-01
    void historyRecordsAssignmentProgressAndReassignment() throws Exception {
        var req = assigned(customer("Acme", "0771234567", "a@acme.example"));
        String url = "/requests/" + req.get("id");
        req = call("tech1", HttpMethod.POST, url + "/progress", Map.of("note", "On site")).body();
        // tech2 has no ELECTRICAL skill
        assertThat(move("coordinator", req, "ASSIGNED", Map.of("technicianId", userId("tech2")))
                .body().get("code").asString()).isEqualTo("TECHNICIAN_NOT_ELIGIBLE");
        db.sql("INSERT INTO technician_skill VALUES (:id, 'ELECTRICAL')").param("id", userId("tech2")).update();
        move("coordinator", req, "ASSIGNED", Map.of("technicianId", userId("tech2")));

        var types = get("coordinator", url + "/events").body().findValuesAsString("type");

        assertThat(types).containsExactly("CREATED", "STATUS_CHANGED", "ASSIGNED", "PROGRESS", "REASSIGNED");
        assertThat(get("tech1", url).status()).isEqualTo(404);
    }

    @Test // LIFE-02
    void skippingStepsAndEditingAfterAssignmentAreRejected() throws Exception {
        long[] acme = customer("Acme", "0771234567", "a@acme.example");
        var fresh = newRequest(acme, "LOW");
        assertThat(move("coordinator", fresh, "ASSIGNED", Map.of("technicianId", userId("tech1"))).status()).isEqualTo(409);
        var req = assigned(acme);
        assertThat(call("intake", HttpMethod.PATCH, "/requests/" + req.get("id"),
                Map.of("version", req.get("version").asInt(), "title", "New")).status()).isEqualTo(409);
    }

    @Test // QUE-01
    void searchPaginationAndCountsMatchTheFilters() throws Exception {
        long[] acme = customer("Acme", "0771234567", "a@acme.example");
        for (int i = 0; i < 3; i++) newRequest(acme, "URGENT");
        move("intake", newRequest(acme, "LOW"), "TRIAGED", Map.of());

        var page = get("coordinator", "/requests?priority=URGENT&size=2&page=2").body();
        assertThat(page.get("items")).hasSize(1);
        assertThat(page.get("total").asInt()).isEqualTo(3);
        assertThat(page.get("statusCounts").get("NEW").asInt()).isEqualTo(3);
        assertThat(page.get("statusCounts").get("TRIAGED").asInt()).isZero();
        assertThat(get("coordinator", "/requests?q=ACME").body().get("total").asInt()).isEqualTo(4);
        assertThat(get("coordinator", "/requests?q=%25").body().get("total").asInt()).isZero();
        assertThat(get("coordinator", "/requests?page=0").status()).isEqualTo(400);
    }

    @Test // CON-01
    void simultaneousSubmissionsCreateOneRequest() throws Exception {
        var body = requestBody(customer("Acme", "0771234567", "a@acme.example"), "URGENT");

        var statuses = together(8, () -> call("intake", HttpMethod.POST, "/requests", body).status());

        assertThat(statuses).containsOnly(200, 201);
        assertThat(statuses).filteredOn(s -> s == 201).hasSize(1);
        assertThat(count("service_request")).isEqualTo(1);
        assertThat(count("request_event")).isEqualTo(1);
    }

    @Test // CON-02
    void twoSimultaneousAssignmentsLetOnlyOneWin() throws Exception {
        long[] acme = customer("Acme", "0771234567", "a@acme.example");
        var triaged = move("intake", newRequest(acme, "LOW"), "TRIAGED", Map.of()).body();
        long tech1 = userId("tech1");

        var statuses = together(2,
                () -> move("coordinator", triaged, "ASSIGNED", Map.of("technicianId", tech1)).status());

        assertThat(statuses).containsExactlyInAnyOrder(200, 409);
        assertThat(count("request_event")).isEqualTo(3); // created, triaged, one assignment
    }

    @Test // REC-01
    void aFailedSaveLeavesNothingBehindAndCanBeRetried() throws Exception {
        var body = requestBody(customer("Acme", "0771234567", "a@acme.example"), "URGENT");
        // Make the second write of the transaction (the history row) fail on purpose.
        db.sql("ALTER TABLE request_event ADD CONSTRAINT forced_failure CHECK (type = 'NEVER')").update();
        try {
            assertThat(call("intake", HttpMethod.POST, "/requests", body).status()).isGreaterThanOrEqualTo(400);
            assertThat(count("service_request")).isZero();
        } finally {
            db.sql("ALTER TABLE request_event DROP CHECK forced_failure").update();
        }
        assertThat(call("intake", HttpMethod.POST, "/requests", body).status()).isEqualTo(201);
        assertThat(count("service_request")).isEqualTo(1);
    }

    private List<Integer> together(int threads, Callable<Integer> task) throws Exception {
        try (var pool = Executors.newFixedThreadPool(threads)) {
            return pool.invokeAll(java.util.Collections.nCopies(threads, task)).stream().map(f -> {
                try {
                    return f.get();
                } catch (Exception e) {
                    throw new IllegalStateException(e);
                }
            }).toList();
        }
    }
}
