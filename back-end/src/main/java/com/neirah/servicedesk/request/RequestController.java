package com.neirah.servicedesk.request;

import com.neirah.servicedesk.common.ApiException;
import com.neirah.servicedesk.common.Db;
import com.neirah.servicedesk.user.CurrentUser;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/requests")
public class RequestController {
    public record CreateBody(
            @NotBlank @Size(max = 64) String clientRequestId,
            @NotNull Long customerId,
            @NotNull Long locationId,
            @NotNull Category category,
            @NotBlank @Size(max = 120) String title,
            @NotBlank @Size(max = 2000) String description,
            @NotNull Priority priority) {}

    public record CorrectBody(
            @NotNull Integer version, Long locationId, Category category,
            @Size(max = 120) String title, @Size(max = 2000) String description, Priority priority) {}

    public record StatusBody(
            @NotNull Status status, @NotNull Integer version, Long technicianId,
            @Size(max = 2000) String resolutionNotes, Instant resolvedAt) {}

    public record ProgressBody(@NotBlank @Size(max = 2000) String note) {}

    public record Queue(List<RequestView> items, int page, int size, long total, long totalPages,
                        Map<Status, Long> statusCounts, Instant now) {}

    private final RequestService service;
    private final RequestRepository repository;
    private final CurrentUser currentUser;
    private final Clock clock;

    public RequestController(RequestService service, RequestRepository repository,
                             CurrentUser currentUser, Clock clock) {
        this.service = service;
        this.repository = repository;
        this.currentUser = currentUser;
        this.clock = clock;
    }

    /** 201 for a new request; 200 with the same request when a submission is repeated. */
    @PostMapping
    ResponseEntity<RequestView> create(@Valid @RequestBody CreateBody b) {
        var created = service.create(new RequestService.NewRequest(b.clientRequestId(), b.customerId(),
                b.locationId(), b.category(), b.title(), b.description(), b.priority()), currentUser.get());
        return ResponseEntity.status(created.replayed() ? HttpStatus.OK : HttpStatus.CREATED).body(created.request());
    }

    @GetMapping
    Queue queue(@RequestParam(required = false) Priority priority,
                @RequestParam(required = false) Status status,
                @RequestParam(required = false) Boolean overdue,
                @RequestParam(required = false) String q,
                @RequestParam(defaultValue = "1") int page,
                @RequestParam(defaultValue = "10") int size) {
        if (page < 1 || size < 1 || size > 100) {
            throw ApiException.badRequest("BAD_PAGE", "page starts at 1 and size must be 1 to 100");
        }
        var actor = currentUser.get();
        var filter = new RequestRepository.Filter(priority, status, overdue, q,
                actor.is("TECHNICIAN") ? actor.id() : null);
        Instant now = Db.now(clock);
        Map<Status, Long> counts = repository.statusCounts(filter, now);
        long total = counts.values().stream().mapToLong(Long::longValue).sum();
        return new Queue(repository.page(filter, page, size, now), page, size, total,
                (total + size - 1) / size, counts, now);
    }

    @GetMapping("/{id}")
    RequestView get(@PathVariable long id) { return service.get(id, currentUser.get()); }

    @GetMapping("/{id}/events")
    List<RequestService.Event> events(@PathVariable long id) { return service.events(id, currentUser.get()); }

    @PatchMapping("/{id}")
    RequestView correct(@PathVariable long id, @Valid @RequestBody CorrectBody b) {
        return service.correct(id, new RequestService.Correction(b.version(), b.locationId(), b.category(),
                b.title(), b.description(), b.priority()), currentUser.get());
    }

    @PatchMapping("/{id}/status")
    RequestView status(@PathVariable long id, @Valid @RequestBody StatusBody b) {
        return service.changeStatus(id, new RequestService.StatusChange(b.status(), b.version(), b.technicianId(),
                b.resolutionNotes(), b.resolvedAt()), currentUser.get());
    }

    @PostMapping("/{id}/progress")
    RequestView progress(@PathVariable long id, @Valid @RequestBody ProgressBody b) {
        return service.addProgress(id, b.note(), currentUser.get());
    }
}
