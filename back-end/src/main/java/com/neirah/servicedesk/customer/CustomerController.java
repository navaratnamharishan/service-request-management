package com.neirah.servicedesk.customer;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/customers")
@PreAuthorize("hasAnyRole('INTAKE','COORDINATOR')")
public class CustomerController {
    public record NewCustomer(
            @NotBlank @Size(max = 100) String name,
            @NotBlank @Size(max = 30) String phone,
            @NotBlank @Email @Size(max = 150) String email,
            Boolean confirmDuplicate) {}

    public record NewLocation(
            @NotBlank @Size(max = 60) String label,
            @NotBlank @Size(max = 250) String address,
            @NotBlank @Size(max = 100) String contactName,
            @Size(max = 30) String contactPhone,
            @Email @Size(max = 150) String contactEmail) {}

    public record StatusChange(@NotBlank @Pattern(regexp = "ACTIVE|INACTIVE") String status) {}

    private final CustomerService customers;

    public CustomerController(CustomerService customers) { this.customers = customers; }

    @GetMapping
    List<Map<String, Object>> list(@RequestParam(required = false) String q) { return customers.list(q); }

    @GetMapping("/{id}")
    Map<String, Object> get(@PathVariable long id) { return customers.get(id); }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasRole('INTAKE')")
    Map<String, Object> create(@Valid @RequestBody NewCustomer body) {
        return customers.create(body.name(), body.phone(), body.email(), Boolean.TRUE.equals(body.confirmDuplicate()));
    }

    @PostMapping("/{id}/locations")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasRole('INTAKE')")
    Map<String, Object> addLocation(@PathVariable long id, @Valid @RequestBody NewLocation body) {
        return customers.addLocation(id, body.label(), body.address(),
                body.contactName(), body.contactPhone(), body.contactEmail());
    }

    @PatchMapping("/{id}/status")
    @PreAuthorize("hasRole('INTAKE')")
    Map<String, Object> status(@PathVariable long id, @Valid @RequestBody StatusChange body) {
        return customers.setStatus(id, body.status());
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @PreAuthorize("hasRole('INTAKE')")
    void delete(@PathVariable long id) { customers.delete(id); }
}
