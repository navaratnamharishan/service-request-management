package com.neirah.servicedesk.customer;

import static com.neirah.servicedesk.common.Db.ts;

import com.neirah.servicedesk.common.ApiException;
import com.neirah.servicedesk.common.Contacts;
import com.neirah.servicedesk.common.Db;
import java.time.Clock;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class CustomerService {
    private static final String COLUMNS = "id, reference, name, phone, email, status";

    private final JdbcClient db;
    private final Clock clock;

    public CustomerService(JdbcClient db, Clock clock) {
        this.db = db;
        this.clock = clock;
    }

    /** Saves a customer. If it looks like a duplicate, nothing is saved until the user confirms. */
    @Transactional
    public Map<String, Object> create(String name, String phone, String email, boolean confirmDuplicate) {
        String normalizedPhone = Contacts.phone(phone);
        String normalizedEmail = Contacts.email(email);
        // Serialises customer creation so two identical submissions cannot both pass the check.
        long number = db.sql("SELECT current_no FROM ref_counter WHERE name = 'CUSTOMER' FOR UPDATE")
                .query(Long.class).single() + 1;
        List<Map<String, Object>> duplicates = duplicates(normalizedPhone, normalizedEmail, 0);
        if (!duplicates.isEmpty() && !confirmDuplicate) {
            throw new ApiException(HttpStatus.CONFLICT, "POSSIBLE_DUPLICATE",
                    "A customer with the same phone or email already exists", duplicates);
        }
        db.sql("UPDATE ref_counter SET current_no = :n WHERE name = 'CUSTOMER'").param("n", number).update();
        var keys = new GeneratedKeyHolder();
        db.sql("""
                INSERT INTO customer (reference, name, phone, phone_normalized, email, created_at)
                VALUES (:ref, :name, :phone, :norm, :email, :at)""")
                .param("ref", "CUS-%06d".formatted(number))
                .param("name", name.strip())
                .param("phone", phone.strip())
                .param("norm", normalizedPhone)
                .param("email", normalizedEmail)
                .param("at", ts(Db.now(clock)))
                .update(keys);
        long id = keys.getKey().longValue();
        return get(id);
    }

    public List<Map<String, Object>> list(String q) {
        String like = "%" + escape(q == null ? "" : q.strip().toLowerCase()) + "%";
        return db.sql("SELECT " + COLUMNS + " FROM customer "
                        + "WHERE lower(name) LIKE :q OR lower(reference) LIKE :q OR email LIKE :q OR phone_normalized LIKE :q "
                        + "ORDER BY name, id LIMIT 200")
                .param("q", like)
                .query().listOfRows();
    }

    public Map<String, Object> get(long id) {
        Map<String, Object> customer = new LinkedHashMap<>(row(id));
        String phone = db.sql("SELECT phone_normalized FROM customer WHERE id = :id")
                .param("id", id).query(String.class).single();
        customer.put("possibleDuplicates", duplicates(phone, (String) customer.get("email"), id));
        customer.put("locations", db.sql("SELECT id, label, address FROM service_location WHERE customer_id = :id ORDER BY id")
                .param("id", id).query().listOfRows().stream().map(location -> {
                    Map<String, Object> copy = new LinkedHashMap<>(location);
                    copy.put("contacts", db.sql("SELECT id, name, phone, email FROM contact WHERE location_id = :l ORDER BY id")
                            .param("l", location.get("id")).query().listOfRows());
                    return copy;
                }).toList());
        return customer;
    }

    @Transactional
    public Map<String, Object> addLocation(long customerId, String label, String address,
                                           String contactName, String contactPhone, String contactEmail) {
        row(customerId);
        String phone = Contacts.phone(contactPhone);
        String email = Contacts.email(contactEmail);
        if (phone == null && email == null) {
            throw ApiException.badRequest("CONTACT_REQUIRED", "A contact needs a phone number or an email");
        }
        var keys = new GeneratedKeyHolder();
        try {
            db.sql("INSERT INTO service_location (customer_id, label, address) VALUES (:c, :l, :a)")
                    .param("c", customerId).param("l", label.strip()).param("a", address.strip())
                    .update(keys);
        } catch (DuplicateKeyException e) {
            throw ApiException.conflict("DUPLICATE_LOCATION", "This customer already has a location with that label");
        }
        long locationId = keys.getKey().longValue();
        db.sql("""
                INSERT INTO contact (customer_id, location_id, name, phone, phone_normalized, email)
                VALUES (:c, :l, :name, :phone, :norm, :email)""")
                .param("c", customerId).param("l", locationId).param("name", contactName.strip())
                .param("phone", phone == null ? null : contactPhone.strip())
                .param("norm", phone).param("email", email)
                .update();
        return get(customerId);
    }

    @Transactional
    public Map<String, Object> setStatus(long id, String status) {
        row(id);
        db.sql("UPDATE customer SET status = :s WHERE id = :id").param("s", status).param("id", id).update();
        return get(id);
    }

    /** Only a customer with no service history can be deleted; otherwise mark them INACTIVE. */
    @Transactional
    public void delete(long id) {
        // Lock the customer so a request cannot be created while we check.
        db.sql("SELECT id FROM customer WHERE id = :id FOR UPDATE").param("id", id)
                .query(Long.class).optional().orElseThrow(() -> ApiException.notFound("Customer"));
        long requests = db.sql("SELECT count(*) FROM service_request WHERE customer_id = :id")
                .param("id", id).query(Long.class).single();
        if (requests > 0) {
            throw ApiException.conflict("CUSTOMER_HAS_HISTORY",
                    "This customer has service history and cannot be deleted. Set the status to INACTIVE instead.");
        }
        db.sql("DELETE FROM customer WHERE id = :id").param("id", id).update();
    }

    private Map<String, Object> row(long id) {
        return db.sql("SELECT " + COLUMNS + " FROM customer WHERE id = :id").param("id", id)
                .query().listOfRows().stream().findFirst()
                .orElseThrow(() -> ApiException.notFound("Customer"));
    }

    private List<Map<String, Object>> duplicates(String phone, String email, long excludeId) {
        return db.sql("SELECT " + COLUMNS + " FROM customer "
                        + "WHERE id <> :id AND (phone_normalized = :phone OR email = :email) ORDER BY id")
                .param("id", excludeId).param("phone", phone).param("email", email)
                .query().listOfRows();
    }

    static String escape(String value) {
        return value.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
    }
}
