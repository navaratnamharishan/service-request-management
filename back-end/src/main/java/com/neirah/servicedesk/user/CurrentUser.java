package com.neirah.servicedesk.user;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;

/** The signed-in user. Identity always comes from authentication, never from the request body. */
@Component
public class CurrentUser {
    public record Actor(long id, String username, String fullName, String role) {
        public boolean is(String r) { return role.equals(r); }
    }

    private final JdbcClient db;

    public CurrentUser(JdbcClient db) { this.db = db; }

    public Actor get() {
        String username = SecurityContextHolder.getContext().getAuthentication().getName();
        return db.sql("SELECT id, username, full_name, role FROM app_user WHERE username = :u")
                .param("u", username)
                .query((rs, i) -> new Actor(rs.getLong("id"), rs.getString("username"),
                        rs.getString("full_name"), rs.getString("role")))
                .single();
    }
}
