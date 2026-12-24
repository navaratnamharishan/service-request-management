package com.neirah.servicedesk;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;

/** The four mandatory acceptance criteria from the brief. */
class AcceptanceTest extends ApiTest {

    @Test // AC01-a
    void customerWithTwoLocationsCanCreateSeparateRequests() throws Exception {
        long[] first = customer("Acme", "0771234567", "a@acme.example");
        long[] second = {first[0], location(first[0], "Warehouse")};

        var one = newRequest(first, "NORMAL");
        var two = newRequest(second, "LOW");

        assertThat(one.get("reference").asString()).isNotEqualTo(two.get("reference").asString());
        assertThat(one.get("locationLabel").asString()).isEqualTo("Head office");
        assertThat(two.get("locationLabel").asString()).isEqualTo("Warehouse");
        assertThat(count("service_request")).isEqualTo(2);
    }

    @Test // AC01-b
    void anotherCustomersLocationIsRejectedAndNothingIsSaved() throws Exception {
        long[] acme = customer("Acme", "0771234567", "a@acme.example");
        long[] other = customer("Other", "0779999999", "o@other.example");
        var body = requestBody(new long[] {acme[0], other[1]}, "NORMAL");

        var response = call("intake", HttpMethod.POST, "/requests", body);

        assertThat(response.status()).isEqualTo(400);
        assertThat(response.body().get("code").asString()).isEqualTo("LOCATION_NOT_OWNED");
        assertThat(count("service_request")).isZero();
        assertThat(count("request_event")).isZero();
    }

    @Test // AC02-a
    void resolvingWithoutNotesIsRejectedAndStateIsUnchanged() throws Exception {
        var req = assigned(customer("Acme", "0771234567", "a@acme.example"));
        long events = count("request_event");

        for (Map<String, Object> extra : java.util.List.<Map<String, Object>>of(Map.of(), Map.of("resolutionNotes", "   "))) {
            var response = move("tech1", req, "RESOLVED", extra);
            assertThat(response.status()).isEqualTo(400);
            assertThat(response.body().get("code").asString()).isEqualTo("RESOLUTION_NOTES_REQUIRED");
        }
        assertThat(get("coordinator", "/requests/" + req.get("id")).body().get("status").asString()).isEqualTo("ASSIGNED");
        assertThat(count("request_event")).isEqualTo(events);
    }

    @Test // AC02-b
    void anUnresolvedRequestCannotBeClosed() throws Exception {
        var req = assigned(customer("Acme", "0771234567", "a@acme.example"));

        var response = move("coordinator", req, "CLOSED", Map.of());

        assertThat(response.status()).isEqualTo(409);
        assertThat(response.body().get("code").asString()).isEqualTo("INVALID_TRANSITION");
    }

    @Test // AC02-c
    void onlyTheCoordinatorCanClose() throws Exception {
        var req = assigned(customer("Acme", "0771234567", "a@acme.example"));
        var resolved = move("tech1", req, "RESOLVED", Map.of("resolutionNotes", "Fixed")).body();

        assertThat(move("intake", resolved, "CLOSED", Map.of()).status()).isEqualTo(403);
        assertThat(move("tech1", resolved, "CLOSED", Map.of()).status()).isEqualTo(403);
        assertThat(move("tech2", resolved, "CLOSED", Map.of()).status()).isEqualTo(404);
        assertThat(move("coordinator", resolved, "CLOSED", Map.of()).body().get("status").asString()).isEqualTo("CLOSED");
    }

    @Test // AC02-d
    void theDatabaseItselfRefusesAClosedRequestWithoutNotes() throws Exception {
        var req = assigned(customer("Acme", "0771234567", "a@acme.example"));

        org.junit.jupiter.api.Assertions.assertThrows(org.springframework.dao.DataAccessException.class,
                () -> db.sql("UPDATE service_request SET status = 'CLOSED' WHERE id = :id")
                        .param("id", req.get("id").asLong()).update());
    }

    @Test // AC04-a
    void repeatingASubmissionReturnsTheSameRequest() throws Exception {
        var body = requestBody(customer("Acme", "0771234567", "a@acme.example"), "URGENT");

        var first = call("intake", HttpMethod.POST, "/requests", body);
        clock.set(START.plusSeconds(600));
        var second = call("intake", HttpMethod.POST, "/requests", body);

        assertThat(first.status()).isEqualTo(201);
        assertThat(second.status()).isEqualTo(200);
        assertThat(second.body().get("reference")).isEqualTo(first.body().get("reference"));
        assertThat(second.body().get("dueAt")).isEqualTo(first.body().get("dueAt"));
        assertThat(count("service_request")).isEqualTo(1);
        assertThat(count("request_event")).isEqualTo(1);
    }

    @Test // AC04-b
    void reusingAnIdForDifferentContentIsRejected() throws Exception {
        var body = requestBody(customer("Acme", "0771234567", "a@acme.example"), "URGENT");
        call("intake", HttpMethod.POST, "/requests", body);
        var changed = new HashMap<>(body);
        changed.put("title", "Something else");

        var response = call("intake", HttpMethod.POST, "/requests", changed);

        assertThat(response.status()).isEqualTo(409);
        assertThat(count("service_request")).isEqualTo(1);
    }
}
