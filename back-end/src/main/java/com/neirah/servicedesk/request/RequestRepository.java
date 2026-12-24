package com.neirah.servicedesk.request;

import static com.neirah.servicedesk.common.Db.instant;
import static com.neirah.servicedesk.common.Db.ts;

import com.neirah.servicedesk.common.Db;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** All reading of requests, including the queue query. */
@Repository
public class RequestRepository {
    public record Filter(Priority priority, Status status, Boolean overdue, String search, Long onlyTechnicianId) {}

    private static final String FROM = """
             FROM service_request r
             JOIN customer c ON c.id = r.customer_id
             JOIN service_location l ON l.id = r.location_id
             LEFT JOIN app_user t ON t.id = r.assigned_technician_id
            """;
    private static final String SELECT = """
            SELECT r.*, c.name AS customer_name, l.label AS location_label, l.address AS location_address,
                   t.full_name AS technician_name
            """ + FROM;
    private static final String OVERDUE = "(r.status NOT IN ('RESOLVED','CLOSED') AND r.due_at < :now)";

    private final JdbcClient db;
    private final Clock clock;

    public RequestRepository(JdbcClient db, Clock clock) {
        this.db = db;
        this.clock = clock;
    }

    public Optional<RequestView> findById(long id) {
        Instant now = Db.now(clock);
        return db.sql(SELECT + " WHERE r.id = :id").param("id", id).query((rs, i) -> map(rs, now)).optional();
    }

    public List<RequestView> page(Filter filter, int page, int size, Instant now) {
        Map<String, Object> params = new LinkedHashMap<>();
        String where = where(filter, params, now);
        params.put("limit", size);
        params.put("offset", (long) (page - 1) * size);
        return db.sql(SELECT + where
                        + " ORDER BY (r.status IN ('RESOLVED','CLOSED')), r.due_at, r.id LIMIT :limit OFFSET :offset")
                .params(params).query((rs, i) -> map(rs, now)).list();
    }

    /** Uses the same WHERE clause as page(), so the counts always match the filters. */
    public Map<Status, Long> statusCounts(Filter filter, Instant now) {
        Map<String, Object> params = new LinkedHashMap<>();
        String where = where(filter, params, now);
        Map<Status, Long> counts = new LinkedHashMap<>();
        for (Status s : Status.values()) counts.put(s, 0L);
        db.sql("SELECT r.status, count(*) AS n " + FROM + where + " GROUP BY r.status")
                .params(params)
                .query(rs -> { counts.put(Status.valueOf(rs.getString("status")), rs.getLong("n")); });
        return counts;
    }

    private String where(Filter f, Map<String, Object> params, Instant now) {
        List<String> conditions = new ArrayList<>();
        if (f.onlyTechnicianId() != null) {
            conditions.add("r.assigned_technician_id = :tech");
            params.put("tech", f.onlyTechnicianId());
        }
        if (f.priority() != null) {
            conditions.add("r.priority = :priority");
            params.put("priority", f.priority().name());
        }
        if (f.status() != null) {
            conditions.add("r.status = :status");
            params.put("status", f.status().name());
        }
        if (f.overdue() != null) {
            conditions.add(f.overdue() ? OVERDUE : "NOT " + OVERDUE);
            params.put("now", ts(now));
        }
        if (f.search() != null && !f.search().isBlank()) {
            conditions.add("(lower(r.reference) LIKE :q OR lower(r.title) LIKE :q "
                    + "OR lower(c.name) LIKE :q OR lower(l.label) LIKE :q)");
            String text = f.search().strip().toLowerCase()
                    .replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
            params.put("q", "%" + text + "%");
        }
        return conditions.isEmpty() ? "" : " WHERE " + String.join(" AND ", conditions);
    }

    private RequestView map(ResultSet rs, Instant now) throws SQLException {
        Status status = Status.valueOf(rs.getString("status"));
        Instant dueAt = instant(rs, "due_at");
        Instant resolvedAt = instant(rs, "resolved_at");
        SlaState sla = SlaState.of(status, dueAt, resolvedAt, now);
        return new RequestView(
                rs.getLong("id"), rs.getString("reference"), rs.getString("client_request_id"),
                rs.getLong("customer_id"), rs.getString("customer_name"),
                rs.getLong("location_id"), rs.getString("location_label"), rs.getString("location_address"),
                Category.valueOf(rs.getString("category")), rs.getString("title"), rs.getString("description"),
                Priority.valueOf(rs.getString("priority")), status,
                rs.getObject("assigned_technician_id", Long.class), rs.getString("technician_name"),
                instant(rs, "created_at"), dueAt, resolvedAt, rs.getString("resolution_notes"),
                instant(rs, "closed_at"), sla, sla == SlaState.OVERDUE, rs.getInt("version"));
    }
}
