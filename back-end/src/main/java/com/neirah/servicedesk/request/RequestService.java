package com.neirah.servicedesk.request;

import static com.neirah.servicedesk.common.Db.ts;

import com.neirah.servicedesk.common.ApiException;
import com.neirah.servicedesk.common.Db;
import com.neirah.servicedesk.user.CurrentUser.Actor;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** The business rules: intake, lifecycle, permissions and history. Each method is one transaction. */
@Service
public class RequestService {
    public record NewRequest(String clientRequestId, long customerId, long locationId, Category category,
                             String title, String description, Priority priority) {}

    public record Correction(int version, Long locationId, Category category, String title,
                             String description, Priority priority) {}

    public record StatusChange(Status status, int version, Long technicianId,
                               String resolutionNotes, Instant resolvedAt) {}

    public record Created(RequestView request, boolean replayed) {}

    public record Event(long id, String type, String fromStatus, String toStatus, String detail,
                        String actorName, Instant occurredAt) {}

    private record Locked(long id, long customerId, long locationId, Status status, Priority priority,
                          Category category, String title, String description, Long technicianId,
                          Instant createdAt, int version) {}

    private final JdbcClient db;
    private final Clock clock;
    private final RequestRepository requests;

    public RequestService(JdbcClient db, Clock clock, RequestRepository requests) {
        this.db = db;
        this.clock = clock;
        this.requests = requests;
    }

    @Transactional
    public Created create(NewRequest in, Actor actor) {
        require(actor, "INTAKE");
        String hash = hash(in);
        // Creations wait for each other here until commit, so two retries cannot both insert.
        long number = db.sql("SELECT current_no FROM ref_counter WHERE name = 'REQUEST' FOR UPDATE")
                .query(Long.class).single() + 1;

        var existing = db.sql("SELECT id, payload_hash, created_by FROM service_request WHERE client_request_id = :k")
                .param("k", in.clientRequestId()).query().listOfRows();
        if (!existing.isEmpty()) {
            var row = existing.get(0);
            if (!hash.equals(row.get("payload_hash")) || ((Number) row.get("created_by")).longValue() != actor.id()) {
                throw ApiException.conflict("CLIENT_REQUEST_ID_REUSED",
                        "This submission ID was already used for a different request");
            }
            return new Created(view(((Number) row.get("id")).longValue()), true);
        }

        String customerStatus = db.sql("SELECT status FROM customer WHERE id = :id FOR SHARE")
                .param("id", in.customerId()).query(String.class).optional()
                .orElseThrow(() -> ApiException.notFound("Customer"));
        if (!customerStatus.equals("ACTIVE")) {
            throw ApiException.conflict("CUSTOMER_INACTIVE", "New requests are not allowed for an inactive customer");
        }
        requireOwnLocation(in.customerId(), in.locationId());

        Instant now = Db.now(clock);
        db.sql("UPDATE ref_counter SET current_no = :n WHERE name = 'REQUEST'").param("n", number).update();
        String reference = "SR-%d-%06d".formatted(now.atZone(ZoneOffset.UTC).getYear(), number);
        var keys = new GeneratedKeyHolder();
        db.sql("""
                INSERT INTO service_request (reference, client_request_id, payload_hash, customer_id, location_id,
                    category, title, description, priority, status, created_by, created_at, due_at)
                VALUES (:ref, :crid, :hash, :customer, :location, :category, :title, :description, :priority,
                    'NEW', :by, :at, :due)""")
                .param("ref", reference).param("crid", in.clientRequestId()).param("hash", hash)
                .param("customer", in.customerId()).param("location", in.locationId())
                .param("category", in.category().name()).param("title", in.title().strip())
                .param("description", in.description().strip()).param("priority", in.priority().name())
                .param("by", actor.id()).param("at", ts(now)).param("due", ts(in.priority().dueAt(now)))
                .update(keys);
        long id = keys.getKey().longValue();
        event(id, "CREATED", null, Status.NEW, actor, "Request created with priority " + in.priority(), now);
        return new Created(view(id), false);
    }

    /** Intake staff may correct details until a technician is assigned. */
    @Transactional
    public RequestView correct(long id, Correction in, Actor actor) {
        require(actor, "INTAKE");
        Locked r = lock(id, actor, in.version());
        if (r.status() != Status.NEW && r.status() != Status.TRIAGED) {
            throw ApiException.conflict("NOT_EDITABLE", "Details cannot be changed after assignment");
        }
        long location = in.locationId() != null ? in.locationId() : r.locationId();
        requireOwnLocation(r.customerId(), location);
        Priority priority = in.priority() != null ? in.priority() : r.priority();
        Category category = in.category() != null ? in.category() : r.category();
        String title = in.title() != null ? nonBlank(in.title(), "title") : r.title();
        String description = in.description() != null ? nonBlank(in.description(), "description") : r.description();

        StringBuilder changes = new StringBuilder("Corrected:");
        if (location != r.locationId()) changes.append(" location");
        if (priority != r.priority()) changes.append(" priority ").append(r.priority()).append(" to ").append(priority);
        if (category != r.category()) changes.append(" category ").append(r.category()).append(" to ").append(category);
        if (!title.equals(r.title())) changes.append(" title");
        if (!description.equals(r.description())) changes.append(" description");
        if (changes.toString().equals("Corrected:")) return view(id);

        // The SLA still starts at creation, so a priority change recalculates from createdAt.
        db.sql("""
                UPDATE service_request SET location_id = :l, category = :c, title = :t, description = :d,
                    priority = :p, due_at = :due, version = version + 1 WHERE id = :id""")
                .param("l", location).param("c", category.name()).param("t", title).param("d", description)
                .param("p", priority.name()).param("due", ts(priority.dueAt(r.createdAt()))).param("id", id)
                .update();
        event(id, "CORRECTED", r.status(), r.status(), actor, changes.toString(), Db.now(clock));
        return view(id);
    }

    @Transactional
    public RequestView changeStatus(long id, StatusChange in, Actor actor) {
        Locked r = lock(id, actor, in.version());
        Instant now = Db.now(clock);
        switch (in.status()) {
            case TRIAGED -> {
                require(actor, "INTAKE");
                requireStatus(r, Status.NEW, in.status());
                update(id, "status = 'TRIAGED'", Map.of());
                event(id, "STATUS_CHANGED", r.status(), Status.TRIAGED, actor, "Triaged", now);
            }
            case ASSIGNED -> assign(r, in.technicianId(), actor, now);
            case RESOLVED -> resolve(r, in, actor, now);
            case CLOSED -> {
                require(actor, "COORDINATOR");
                requireStatus(r, Status.RESOLVED, in.status());
                update(id, "status = 'CLOSED', closed_at = :at", Map.of("at", ts(now)));
                event(id, "STATUS_CHANGED", r.status(), Status.CLOSED, actor, "Closed", now);
            }
            case NEW -> throw invalidTransition(r.status(), Status.NEW);
        }
        return view(id);
    }

    private void assign(Locked r, Long technicianId, Actor actor, Instant now) {
        require(actor, "COORDINATOR");
        if (r.status() != Status.TRIAGED && r.status() != Status.ASSIGNED) {
            throw invalidTransition(r.status(), Status.ASSIGNED);
        }
        if (technicianId == null) throw ApiException.badRequest("TECHNICIAN_REQUIRED", "Choose a technician");
        if (technicianId.equals(r.technicianId())) {
            throw ApiException.conflict("ALREADY_ASSIGNED", "This technician is already assigned");
        }
        String name = db.sql("""
                SELECT u.full_name FROM app_user u JOIN technician_skill s ON s.user_id = u.id
                WHERE u.id = :id AND u.role = 'TECHNICIAN' AND u.active AND s.category = :c""")
                .param("id", technicianId).param("c", r.category().name())
                .query(String.class).optional()
                .orElseThrow(() -> ApiException.badRequest("TECHNICIAN_NOT_ELIGIBLE",
                        "That user is not an active technician for " + r.category()));
        update(r.id(), "status = 'ASSIGNED', assigned_technician_id = :tech", Map.of("tech", technicianId));
        String type = r.technicianId() == null ? "ASSIGNED" : "REASSIGNED";
        event(r.id(), type, r.status(), Status.ASSIGNED, actor, "Assigned to " + name, now);
    }

    private void resolve(Locked r, StatusChange in, Actor actor, Instant now) {
        requireAssignee(r, actor);
        requireStatus(r, Status.ASSIGNED, Status.RESOLVED);
        if (in.resolutionNotes() == null || in.resolutionNotes().isBlank()) {
            throw ApiException.badRequest("RESOLUTION_NOTES_REQUIRED", "Resolution notes are required");
        }
        Instant resolvedAt = in.resolvedAt() == null ? now : in.resolvedAt().truncatedTo(ChronoUnit.MILLIS);
        if (resolvedAt.isBefore(r.createdAt()) || resolvedAt.isAfter(now)) {
            throw ApiException.badRequest("INVALID_RESOLUTION_TIME",
                    "Resolution time must be between the creation time and now");
        }
        String notes = in.resolutionNotes().strip();
        update(r.id(), "status = 'RESOLVED', resolution_notes = :notes, resolved_at = :at",
                Map.of("notes", notes, "at", ts(resolvedAt)));
        event(r.id(), "STATUS_CHANGED", r.status(), Status.RESOLVED, actor, "Resolved: " + notes, now);
    }

    @Transactional
    public RequestView addProgress(long id, String note, Actor actor) {
        Locked r = lock(id, actor, null);
        requireAssignee(r, actor);
        if (r.status() != Status.ASSIGNED) {
            throw ApiException.conflict("NOT_IN_PROGRESS", "Progress can only be added to an assigned request");
        }
        event(id, "PROGRESS", r.status(), r.status(), actor, note.strip(), Db.now(clock));
        return view(id);
    }

    public RequestView get(long id, Actor actor) {
        RequestView view = view(id);
        // A technician who is not assigned gets "not found", so the request's existence is not revealed.
        if (actor.is("TECHNICIAN") && !Long.valueOf(actor.id()).equals(view.technicianId())) {
            throw ApiException.notFound("Request");
        }
        return view;
    }

    public List<Event> events(long id, Actor actor) {
        get(id, actor);
        return db.sql("""
                SELECT e.id, e.type, e.from_status, e.to_status, e.detail, u.full_name, e.occurred_at
                FROM request_event e JOIN app_user u ON u.id = e.actor_id
                WHERE e.request_id = :id ORDER BY e.id""")
                .param("id", id)
                .query((rs, i) -> new Event(rs.getLong("id"), rs.getString("type"), rs.getString("from_status"),
                        rs.getString("to_status"), rs.getString("detail"), rs.getString("full_name"),
                        Db.instant(rs, "occurred_at")))
                .list();
    }

    /** Locks the row until the transaction ends and checks that the caller saw the latest version. */
    private Locked lock(long id, Actor actor, Integer expectedVersion) {
        Locked r = db.sql("SELECT * FROM service_request WHERE id = :id FOR UPDATE")
                .param("id", id)
                .query((rs, i) -> new Locked(rs.getLong("id"), rs.getLong("customer_id"), rs.getLong("location_id"),
                        Status.valueOf(rs.getString("status")), Priority.valueOf(rs.getString("priority")),
                        Category.valueOf(rs.getString("category")), rs.getString("title"),
                        rs.getString("description"), rs.getObject("assigned_technician_id", Long.class),
                        Db.instant(rs, "created_at"), rs.getInt("version")))
                .optional()
                .orElseThrow(() -> ApiException.notFound("Request"));
        if (actor.is("TECHNICIAN") && !Long.valueOf(actor.id()).equals(r.technicianId())) {
            throw ApiException.notFound("Request");
        }
        if (expectedVersion != null && expectedVersion != r.version()) {
            throw ApiException.conflict("STALE_VERSION",
                    "Someone else changed this request. Reload it and try again.");
        }
        return r;
    }

    private void update(long id, String assignments, Map<String, Object> params) {
        // "assignments" is always a fixed string written in this class, never user input.
        db.sql("UPDATE service_request SET " + assignments + ", version = version + 1 WHERE id = :id")
                .params(params).param("id", id).update();
    }

    private void event(long requestId, String type, Status from, Status to, Actor actor, String detail, Instant at) {
        db.sql("""
                INSERT INTO request_event (request_id, type, from_status, to_status, actor_id, detail, occurred_at)
                VALUES (:r, :type, :from, :to, :actor, :detail, :at)""")
                .param("r", requestId).param("type", type)
                .param("from", from == null ? null : from.name())
                .param("to", to == null ? null : to.name())
                .param("actor", actor.id()).param("detail", detail).param("at", ts(at))
                .update();
    }

    private RequestView view(long id) {
        return requests.findById(id).orElseThrow(() -> ApiException.notFound("Request"));
    }

    private void requireOwnLocation(long customerId, long locationId) {
        boolean owned = db.sql("SELECT count(*) FROM service_location WHERE id = :l AND customer_id = :c")
                .param("l", locationId).param("c", customerId).query(Long.class).single() == 1;
        if (!owned) {
            throw ApiException.badRequest("LOCATION_NOT_OWNED", "That location does not belong to this customer");
        }
    }

    private static void require(Actor actor, String role) {
        if (!actor.is(role)) throw ApiException.forbidden("Only the " + role + " role can do this");
    }

    private static void requireAssignee(Locked r, Actor actor) {
        if (!actor.is("TECHNICIAN") || !Long.valueOf(actor.id()).equals(r.technicianId())) {
            throw ApiException.forbidden("Only the assigned technician can do this");
        }
    }

    private static void requireStatus(Locked r, Status required, Status target) {
        if (r.status() != required) throw invalidTransition(r.status(), target);
    }

    private static ApiException invalidTransition(Status from, Status to) {
        return ApiException.conflict("INVALID_TRANSITION", "A " + from + " request cannot move to " + to);
    }

    private static String nonBlank(String value, String field) {
        if (value.isBlank()) throw ApiException.badRequest("VALIDATION_FAILED", field + " must not be blank");
        return value.strip();
    }

    private static String hash(NewRequest in) {
        String joined = String.join("\u001f", String.valueOf(in.customerId()), String.valueOf(in.locationId()),
                in.category().name(), in.title().strip(), in.description().strip(), in.priority().name());
        try {
            return HexFormat.of().formatHex(
                    MessageDigest.getInstance("SHA-256").digest(joined.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
