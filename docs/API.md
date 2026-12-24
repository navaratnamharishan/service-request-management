# API

Base URL `http://localhost:8080`. All calls except `/health` use HTTP Basic.

| Method and path | Purpose |
|---|---|
| GET /me | Signed-in user |
| GET /technicians?category= | Eligible technicians |
| GET /customers?q= , GET /customers/{id} | Directory, detail with duplicates |
| POST /customers | Create |
| POST /customers/{id}/locations | Add location and contact |
| PATCH /customers/{id}/status | ACTIVE or INACTIVE |
| DELETE /customers/{id} | Only without service history |
| POST /requests | Create (201), or repeat (200) |
| GET /requests?priority=&status=&overdue=&q=&page=1&size=10 | Queue with status counts |
| GET /requests/{id} , GET /requests/{id}/events | Detail, history |
| PATCH /requests/{id} | Correct before assignment |
| PATCH /requests/{id}/status | TRIAGED, ASSIGNED, RESOLVED, CLOSED |
| POST /requests/{id}/progress | Progress note |
| GET, PUT /demo/clock | Demo profile only |

## Examples
Create a customer:
```bash
curl -u intake:Demo@123 -H 'Content-Type: application/json' localhost:8080/customers \
  -d '{"name":"Sample Traders","phone":"077 555 0100","email":"hello@sample.example"}'
```
Create a request (run twice to see the same reference returned). IDs assume a fresh demo database:
```bash
curl -i -u intake:Demo@123 -H 'Content-Type: application/json' localhost:8080/requests \
  -d '{"clientRequestId":"curl-001","customerId":1,"locationId":1,"category":"ELECTRICAL","title":"Lights out","description":"Ground floor","priority":"URGENT"}'
```
Assign, then resolve:
```json
{"status":"ASSIGNED","version":1,"technicianId":3}
{"status":"RESOLVED","version":2,"resolutionNotes":"Breaker replaced"}
```
Move the clock:
```bash
curl -u coordinator:Demo@123 -X PUT -H 'Content-Type: application/json' \
  localhost:8080/demo/clock -d '{"now":"2026-12-22T10:00:01Z"}'
```

## Errors
Shape: `{"status":..., "code":"...", "message":"...", "details":...}`

Cross-customer location (400):
```json
{"status":400,"code":"LOCATION_NOT_OWNED","message":"That location does not belong to this customer"}
```
Resolve without notes (400):
```json
{"status":400,"code":"RESOLUTION_NOTES_REQUIRED","message":"Resolution notes are required"}
```
Possible duplicate (409, nothing saved; resend with `"confirmDuplicate": true`):
```json
{"status":409,"code":"POSSIBLE_DUPLICATE","message":"A customer with the same phone or email already exists","details":[{"id":1,"name":"Lotus Foods (Demo)"}]}
```
Other codes: UNAUTHENTICATED 401, FORBIDDEN 403, NOT_FOUND 404, VALIDATION_FAILED 400, INVALID_TRANSITION 409,
STALE_VERSION 409, CLIENT_REQUEST_ID_REUSED 409, TECHNICIAN_NOT_ELIGIBLE 400, CUSTOMER_INACTIVE 409,
CUSTOMER_HAS_HISTORY 409.
