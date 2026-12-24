package com.neirah.servicedesk.demo;

import com.neirah.servicedesk.config.MutableClock;
import com.neirah.servicedesk.customer.CustomerService;
import com.neirah.servicedesk.request.Category;
import com.neirah.servicedesk.request.Priority;
import com.neirah.servicedesk.request.RequestService;
import com.neirah.servicedesk.request.RequestService.NewRequest;
import com.neirah.servicedesk.request.RequestService.StatusChange;
import com.neirah.servicedesk.request.RequestView;
import com.neirah.servicedesk.request.Status;
import com.neirah.servicedesk.user.CurrentUser.Actor;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/** Fictional data, created through the same services the API uses, so history is realistic. */
@Component
@Profile("demo")
public class DemoData implements ApplicationRunner {
    private final JdbcClient db;
    private final UserSeeder users;
    private final CustomerService customers;
    private final RequestService requests;
    private final MutableClock clock;

    public DemoData(JdbcClient db, UserSeeder users, CustomerService customers,
                    RequestService requests, MutableClock clock) {
        this.db = db;
        this.users = users;
        this.customers = customers;
        this.requests = requests;
        this.clock = clock;
    }

    @Override
    public void run(ApplicationArguments args) {
        users.seed();
        if (db.sql("SELECT count(*) FROM customer").query(Long.class).single() > 0) return;

        Instant now = clock.instant();
        long lotus = customer("Lotus Foods (Demo)", "011 200 0001", "office@lotusfoods.example");
        long harbour = customer("Harbour Clinic (Demo)", "011 200 0002", "admin@harbourclinic.example");
        long hill = customer("Hillview School (Demo)", "081 200 0003", "info@hillview.example");
        long factory = location(lotus, "Factory", "12 Sample Road, Colombo");
        long shop = location(lotus, "Shop", "4 Example Street, Kandy");
        long clinic = location(harbour, "Main clinic", "7 Test Lane, Galle");
        long school = location(hill, "Main building", "1 Demo Hill, Matale");

        // URGENT = 4h. These three are just after, exactly at, and just before their deadline.
        create(now.minus(Duration.ofHours(4)).minusSeconds(60), "demo-overdue", lotus, factory,
                Category.ELECTRICAL, "Power trips in packing area", Priority.URGENT);
        create(now.minus(Duration.ofHours(4)), "demo-due-now", harbour, clinic,
                Category.HVAC, "Cooling failed in vaccine room", Priority.URGENT);
        create(now.minus(Duration.ofHours(4)).plusSeconds(60), "demo-due-soon", lotus, shop,
                Category.PLUMBING, "Burst pipe behind counter", Priority.URGENT);
        create(now.minus(Duration.ofHours(2)), "demo-repeat-0001", hill, school,
                Category.NETWORK, "Staff room has no network", Priority.NORMAL);
        create(now.minus(Duration.ofHours(80)), "demo-low-overdue", hill, school,
                Category.GENERAL, "Replace broken door closer", Priority.LOW);

        RequestView done = create(now.minus(Duration.ofHours(30)), "demo-closed", harbour, clinic,
                Category.ELECTRICAL, "Replace faulty socket", Priority.NORMAL);
        clock.set(now.minus(Duration.ofHours(29)));
        Actor intake = actor("intake");
        Actor coordinator = actor("coordinator");
        Actor tech = actor("tech1");
        RequestView v = requests.changeStatus(done.id(), new StatusChange(Status.TRIAGED, done.version(), null, null, null), intake);
        v = requests.changeStatus(v.id(), new StatusChange(Status.ASSIGNED, v.version(), tech.id(), null, null), coordinator);
        clock.set(now.minus(Duration.ofHours(28)));
        v = requests.changeStatus(v.id(), new StatusChange(Status.RESOLVED, v.version(), null, "Socket replaced and tested.", null), tech);
        requests.changeStatus(v.id(), new StatusChange(Status.CLOSED, v.version(), null, null, null), coordinator);
        clock.set(now);
    }

    private long customer(String name, String phone, String email) {
        return ((Number) customers.create(name, phone, email, false).get("id")).longValue();
    }

    @SuppressWarnings("unchecked")
    private long location(long customerId, String label, String address) {
        Map<String, Object> customer = customers.addLocation(customerId, label, address,
                "Site contact", "077 000 0000", null);
        var locations = (List<Map<String, Object>>) customer.get("locations");
        return ((Number) locations.get(locations.size() - 1).get("id")).longValue();
    }

    private RequestView create(Instant at, String clientId, long customerId, long locationId,
                               Category category, String title, Priority priority) {
        clock.set(at);
        return requests.create(new NewRequest(clientId, customerId, locationId, category, title,
                title + " (fictional demo request)", priority), actor("intake")).request();
    }

    private Actor actor(String username) {
        return db.sql("SELECT id, username, full_name, role FROM app_user WHERE username = :u").param("u", username)
                .query((rs, i) -> new Actor(rs.getLong("id"), rs.getString("username"),
                        rs.getString("full_name"), rs.getString("role")))
                .single();
    }
}
