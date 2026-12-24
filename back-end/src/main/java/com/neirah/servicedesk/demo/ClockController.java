package com.neirah.servicedesk.demo;

import com.neirah.servicedesk.config.MutableClock;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import java.time.Instant;
import java.util.Map;
import org.springframework.context.annotation.Profile;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Moves the demo clock. This controller does not exist outside the demo and test profiles. */
@RestController
@RequestMapping("/demo/clock")
@Profile("demo | test")
public class ClockController {
    public record ClockBody(@NotNull Instant now) {}

    private final MutableClock clock;

    public ClockController(MutableClock clock) { this.clock = clock; }

    @GetMapping
    Map<String, Instant> get() { return Map.of("now", clock.instant()); }

    @PutMapping
    @PreAuthorize("hasRole('COORDINATOR')")
    Map<String, Instant> set(@Valid @RequestBody ClockBody body) {
        clock.set(body.now());
        return get();
    }
}
