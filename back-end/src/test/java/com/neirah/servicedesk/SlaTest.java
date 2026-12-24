package com.neirah.servicedesk;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.http.HttpMethod;
import tools.jackson.databind.JsonNode;

/** SLA-01 to SLA-04: acceptance criterion 3, using the controllable clock. */
class SlaTest extends ApiTest {

    @ParameterizedTest // SLA-01
    @CsvSource({"URGENT,4", "NORMAL,24", "LOW,72"})
    void dueTimeAndOverdueBoundary(String priority, int hours) throws Exception {
        var req = newRequest(customer("Acme", "0771234567", "a@acme.example"), priority);
        Instant due = START.plus(Duration.ofHours(hours));
        assertThat(Instant.parse(req.get("dueAt").asString())).isEqualTo(due);

        check(req, due.minusMillis(1), "ON_TRACK", false);
        check(req, due, "DUE_NOW", false);
        check(req, due.plusMillis(1), "OVERDUE", true);
    }

    private void check(JsonNode req, Instant now, String state, boolean overdue) throws Exception {
        clock.set(now);
        var view = get("coordinator", "/requests/" + req.get("id")).body();
        assertThat(view.get("slaState").asString()).isEqualTo(state);
        assertThat(view.get("overdue").asBoolean()).isEqualTo(overdue);
        var queue = get("coordinator", "/requests?overdue=true").body();
        assertThat(queue.get("total").asInt()).isEqualTo(overdue ? 1 : 0);
    }

    @Test // SLA-02
    void resolvedAndClosedRequestsAreNeverOverdue() throws Exception {
        var req = assigned(customer("Acme", "0771234567", "a@acme.example"));
        var resolved = move("tech1", req, "RESOLVED", Map.of("resolutionNotes", "Fixed")).body();
        clock.set(START.plus(Duration.ofDays(30)));
        assertThat(get("coordinator", "/requests?overdue=true").body().get("total").asInt()).isZero();

        var closed = move("coordinator", resolved, "CLOSED", Map.of()).body();

        assertThat(closed.get("overdue").asBoolean()).isFalse();
        assertThat(closed.get("slaState").asString()).isEqualTo("MET");
        assertThat(get("coordinator", "/requests?overdue=true").body().get("total").asInt()).isZero();
    }

    @Test // SLA-03
    void lateResolutionIsShownAsMissedNotOverdue() throws Exception {
        var req = assigned(customer("Acme", "0771234567", "a@acme.example"));
        clock.set(START.plus(Duration.ofHours(25)));

        var resolved = move("tech1", req, "RESOLVED", Map.of("resolutionNotes", "Fixed late")).body();

        assertThat(resolved.get("slaState").asString()).isEqualTo("MISSED");
        assertThat(resolved.get("overdue").asBoolean()).isFalse();
    }

    @Test // SLA-04
    void changingPriorityRecalculatesFromCreationTime() throws Exception {
        var req = newRequest(customer("Acme", "0771234567", "a@acme.example"), "NORMAL");
        clock.set(START.plus(Duration.ofHours(1)));

        var corrected = call("intake", HttpMethod.PATCH, "/requests/" + req.get("id"),
                Map.of("version", 0, "priority", "URGENT")).body();

        assertThat(Instant.parse(corrected.get("dueAt").asString())).isEqualTo(START.plus(Duration.ofHours(4)));
    }
}
