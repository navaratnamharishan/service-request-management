package com.neirah.servicedesk.user;

import java.util.List;
import java.util.Map;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class UserController {
    private final JdbcClient db;
    private final CurrentUser currentUser;

    public UserController(JdbcClient db, CurrentUser currentUser) {
        this.db = db;
        this.currentUser = currentUser;
    }

    @GetMapping("/health")
    Map<String, String> health() { return Map.of("status", "UP"); }

    @GetMapping("/me")
    CurrentUser.Actor me() { return currentUser.get(); }

    /** Active technicians who have the skill for the category. */
    @GetMapping("/technicians")
    @PreAuthorize("hasRole('COORDINATOR')")
    List<Map<String, Object>> technicians(@RequestParam String category) {
        return db.sql("""
                SELECT u.id, u.full_name AS `fullName` FROM app_user u
                JOIN technician_skill s ON s.user_id = u.id
                WHERE u.role = 'TECHNICIAN' AND u.active AND s.category = :c
                ORDER BY u.full_name""")
                .param("c", category)
                .query().listOfRows();
    }
}
