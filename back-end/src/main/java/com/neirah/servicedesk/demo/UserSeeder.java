package com.neirah.servicedesk.demo;

import java.util.List;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

/** Fictional sample users. Only exists in the demo and test profiles. */
@Component
@Profile("demo | test")
public class UserSeeder {
    private final JdbcClient db;
    private final PasswordEncoder encoder;
    private final String password;

    public UserSeeder(JdbcClient db, PasswordEncoder encoder, @Value("${demo.password}") String password) {
        this.db = db;
        this.encoder = encoder;
        this.password = password;
    }

    public void seed() {
        user("intake", "Ishara Intake", "INTAKE", List.of());
        user("coordinator", "Chamari Coordinator", "COORDINATOR", List.of());
        user("tech1", "Tharindu Technician", "TECHNICIAN", List.of("ELECTRICAL", "HVAC", "GENERAL"));
        user("tech2", "Nimal Technician", "TECHNICIAN", List.of("PLUMBING", "NETWORK", "GENERAL"));
    }

    private void user(String username, String name, String role, List<String> skills) {
        long existing = db.sql("SELECT count(*) FROM app_user WHERE username = :u")
                .param("u", username).query(Long.class).single();
        if (existing > 0) return;
        var keys = new GeneratedKeyHolder();
        db.sql("INSERT INTO app_user (username, password_hash, full_name, role) VALUES (:u, :p, :n, :r)")
                .param("u", username).param("p", encoder.encode(password)).param("n", name).param("r", role)
                .update(keys);
        long userId = keys.getKey().longValue();
        skills.forEach(skill -> db.sql("INSERT INTO technician_skill (user_id, category) VALUES (:id, :c)")
                .param("id", userId).param("c", skill).update());
    }
}
