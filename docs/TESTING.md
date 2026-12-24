# Tests and evidence

Command: `docker compose up -d --wait && cd backend && mvn test`

**Status: these tests have NOT been run yet.** Fill in "Actual" and "Pass/Fail" from your own run.
Do not submit them as passed without running them.

| ID | Preconditions | Action / input | Expected | Actual | Pass/Fail |
|---|---|---|---|---|---|
| AC01-a | Customer, 2 locations | One request per location | Two different references | | |
| AC01-b | Two customers | Use other customer's location | 400, nothing saved | | |
| AC02-a | Assigned request | Resolve with no / blank notes | 400, status and history unchanged | | |
| AC02-b | Assigned request | Close | 409 | | |
| AC02-c | Resolved request | Close as each role | Only coordinator succeeds | | |
| AC02-d | Assigned request | Set CLOSED directly in database | Constraint rejects | | |
| AC04-a | None | Send same submission twice | 201 then 200, one row | | |
| AC04-b | Request exists | Same ID, different title | 409 | | |
| SLA-01 (AC03) | Each priority | 1 ms before, at, 1 ms after due | on track, due now, overdue | | |
| SLA-02 (AC03) | Resolved then closed | Clock +30 days | Never overdue | | |
| SLA-03 | Assigned | Resolve after due | MISSED | | |
| SLA-04 | New request | Change priority | Due recalculated from creation | | |
| CUS-01 | Customer exists | Same phone/email, other format | Warning until confirmed | | |
| CUS-02 | None | Blank / missing fields | 400, nothing saved | | |
| CUS-03 | Customer with request | Delete, deactivate, new request | 409, 200, 409 | | |
| SEC-01 | None | No login | 401 | | |
| SEC-02 | None | Wrong role on API | 403 | | |
| SEC-03 | Assigned to tech1 | tech2 reads or writes | 404 | | |
| LIFE-01 | Assigned | Progress, reassign | Ordered history, eligibility enforced | | |
| LIFE-02 | New / assigned | Skip triage, edit after assignment | 409 | | |
| QUE-01 | 4 requests | Filter, page, search | Totals and counts match | | |
| CON-01 | None | 8 simultaneous identical submissions | One request | | |
| CON-02 | Triaged | 2 simultaneous assignments | One 200, one 409 | | |
| REC-01 | History insert forced to fail | Submit, then retry | No partial row; retry works | | |

## Requirement to test mapping
| Requirement | Tests |
|---|---|
| Customers, locations, normalization, duplicates | CUS-01, CUS-02, AC01-a |
| Inactive instead of delete | CUS-03 |
| Location ownership | AC01-b |
| Persisted, repeat-safe intake | AC04-a, AC04-b, CON-01, REC-01 |
| Lifecycle, roles, notes | AC02-a to d, LIFE-01, LIFE-02, CON-02 |
| Restricted access | SEC-01 to 03 |
| SLA and overdue | SLA-01 to 04 |
| Queue, filters, counts | QUE-01 |

## Manual UI checks (not automated)
| ID | Steps | Expected |
|---|---|---|
| UI-01 | New request: choose a customer | Only that customer's locations listed |
| UI-02 | Stop backend, submit form, restart, submit again | Error shown, input kept, one request |
| UI-03 | Sign in as coordinator, +1 sec | "Due now" row becomes overdue |
| UI-04 | Sign in as tech2 | Only tech2's assigned requests |
| UI-05 | Create a customer with an existing phone | Duplicate warning with "Save anyway" |
