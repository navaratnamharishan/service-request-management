# Entity relationship diagram

```mermaid
erDiagram
    CUSTOMER ||--o{ SERVICE_LOCATION : has
    SERVICE_LOCATION ||--o{ CONTACT : has
    CUSTOMER ||--o{ SERVICE_REQUEST : raises
    SERVICE_LOCATION ||--o{ SERVICE_REQUEST : "served at"
    APP_USER ||--o{ SERVICE_REQUEST : "creates / is assigned"
    SERVICE_REQUEST ||--o{ REQUEST_EVENT : records
    APP_USER ||--o{ REQUEST_EVENT : performs
    APP_USER ||--o{ TECHNICIAN_SKILL : has

    CUSTOMER { bigint id PK
        string reference UK
        string name
        string phone_normalized
        string email
        string status }
    SERVICE_LOCATION { bigint id PK
        bigint customer_id FK
        string label
        string address }
    CONTACT { bigint id PK
        bigint customer_id FK
        bigint location_id FK
        string name
        string phone_normalized
        string email }
    SERVICE_REQUEST { bigint id PK
        string reference UK
        string client_request_id UK
        bigint customer_id FK
        bigint location_id FK
        string category
        string priority
        string status
        bigint assigned_technician_id FK
        datetime created_at
        datetime due_at
        datetime resolved_at
        string resolution_notes
        int version }
    REQUEST_EVENT { bigint id PK
        bigint request_id FK
        string type
        string from_status
        string to_status
        bigint actor_id FK
        datetime occurred_at }
    APP_USER { bigint id PK
        string username UK
        string role }
    TECHNICIAN_SKILL { bigint user_id FK
        string category }
```

`(location_id, customer_id)` is a composite foreign key, so a request cannot point to another customer's location.
