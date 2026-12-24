# Customer and Service Request Management (SE-03)

React + Spring Boot + MySQL prototype for a field service company. All data is fictional.

## Versions
- Java 21 LTS, Maven 3.9+, Spring Boot 4.1.1
- MySQL 8.4
- Node 22: react ^19.3.1, react-dom ^19.3.1, react-router-dom ^7.18.8, @vitejs/plugin-react ^6.4.0, vite ^8.4.5

## Run it
```bash
docker compose up -d --wait          # MySQL; first start takes about a minute
cd backend
mvn spring-boot:run -Dspring-boot.run.profiles=demo     # terminal 1, port 8080
cd frontend
npm install && npm run dev                              # terminal 2, open http://localhost:5173
```
Without Docker, run this in MySQL 8 as root:
```sql
CREATE DATABASE servicedesk;
CREATE DATABASE servicedesk_test;
CREATE USER 'servicedesk'@'localhost' IDENTIFIED BY 'servicedesk';
GRANT ALL PRIVILEGES ON servicedesk.* TO 'servicedesk'@'localhost';
GRANT ALL PRIVILEGES ON servicedesk_test.* TO 'servicedesk'@'localhost';
```

Database migrations run automatically at startup (Flyway). The `demo` profile seeds data into an empty
database. Without the `demo` profile there are no sample users, no seed data and no clock endpoint.

## Sample credentials (demo only)
| Username | Role | Skills |
|---|---|---|
| intake | Intake staff | |
| coordinator | Coordinator | |
| tech1 | Technician | Electrical, HVAC, General |
| tech2 | Technician | Plumbing, Network, General |

Password for all: `Demo@123` (change with the `DEMO_PASSWORD` variable before first start).

## Demo data
3 customers (Lotus Foods has 2 locations), all three priorities, and a clock frozen at
`2026-12-22T10:00:00Z`: one request just past due, one exactly due, one due in a minute, one open normal
request (client ID `demo-repeat-0001`), one long-overdue low request and one closed request.

## Reset
```bash
docker compose down -v && docker compose up -d --wait    # then restart the backend
```
Restarting the backend also resets the demo clock, so reset the database at the same time.

## Tests
```bash
docker compose up -d --wait
cd backend && mvn test
```
Tests use `servicedesk_test` and **empty it before every test**.

## Design choices
- **Plain SQL (Spring JdbcClient), not JPA:** every query and lock is visible and easy to explain.
- **Rules in two places:** the service layer gives clear errors; database constraints block
  cross-customer locations, resolution without notes and duplicate client request IDs even if code has a bug.
- **Idempotency:** creation locks a counter row until commit, plus a unique constraint. A retry returns
  the original request (200). The same ID with different content, or from another user, returns 409.
- **Concurrency:** rows are locked while changing, and clients send `version`; a stale one gets 409.
- **MySQL:** times are stored as UTC in `DATETIME(3)`; isolation level is READ COMMITTED.
- **Controllable clock:** `java.time.Clock` is injected; demo and test profiles use a movable clock.
- **HTTP Basic, stateless:** simple for a local prototype.

## Assumptions
- SLA is calendar time (no business hours or holidays), from creation, in UTC.
- At exactly the due time a request is "due now"; it is overdue only after that.
- "Category" is the service type. A technician is eligible if active and skilled in that category.
- A priority change before assignment recalculates the due time from the creation time.
- A customer with any request cannot be deleted; set it to INACTIVE. Inactive customers get no new requests.
- Duplicate = same normalized phone or email. The user may save anyway after a warning.
- Phone numbers starting with a single 0 are Sri Lankan (+94).
- Coordinators can view customers; technicians see only requests assigned to them.
- Resolution time defaults to now; an earlier time is allowed if it is after creation.

## Known limitations
- Basic authentication with the token kept in sessionStorage; production needs HTTPS and proper login sessions.
- No user management screen; users come from the demo seeder.
- No editing of customer, contact or location after creation; one contact per location through the UI.
- Intake screen corrects title, description and priority; location and category corrections are API only.
- No reopen or cancel status.
- Customer list returns at most 200 rows and is not paginated (the request queue is).
- Creating requests (and customers) is serialised by the counter lock; fine at this scale.
- Only the backend has automated tests; the UI is checked manually.

## AI assistance disclosure
An AI assistant (Claude by Anthropic) generated the initial code, tests and documents from the task brief.
<!-- Add here, in your own words, what you checked, ran and changed. -->

## Documents
[Agile plan](docs/AGILE.md) · [Design](docs/design/README.md) · [ER diagram](docs/ERD.md) · [Lifecycle and permissions](docs/RULES.md) · [API](docs/API.md) ·
[Tests and requirement mapping](docs/TESTING.md)
