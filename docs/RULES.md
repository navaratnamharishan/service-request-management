# Lifecycle and permissions

```mermaid
stateDiagram-v2
    [*] --> NEW: intake creates
    NEW --> TRIAGED: intake
    TRIAGED --> ASSIGNED: coordinator
    ASSIGNED --> ASSIGNED: coordinator reassigns
    ASSIGNED --> RESOLVED: assigned technician, notes required
    RESOLVED --> CLOSED: coordinator
```
Every other move is rejected (409). Each change adds a history row in the same transaction.

## Permission matrix
| Action | Intake | Coordinator | Assigned technician | Other technician |
|---|---|---|---|---|
| Create customer / location, set status, delete | Yes | No | No | No |
| View customers | Yes | Yes | No | No |
| Create request, triage, correct before assignment | Yes | No | No | No |
| View queue and request | All | All | Own only | Not found |
| Assign / reassign | No | Yes | No | No |
| Add progress, resolve | No | No | Yes | No |
| Close | No | Yes | No | No |
| Move demo clock (demo profile) | No | Yes | No | No |

## SLA
URGENT 4 h, NORMAL 24 h, LOW 72 h from creation (UTC).
`now < due` ON_TRACK, `now = due` DUE_NOW, `now > due` OVERDUE.
Resolved or closed: MET or MISSED, never overdue.
