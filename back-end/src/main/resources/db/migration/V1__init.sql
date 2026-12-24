-- Reference number counters. Locking a row also serialises creation until the transaction ends.
CREATE TABLE ref_counter (
    name       VARCHAR(20) PRIMARY KEY,
    current_no BIGINT      NOT NULL
);
INSERT INTO ref_counter (name, current_no) VALUES ('CUSTOMER', 0), ('REQUEST', 0);

CREATE TABLE app_user (
    id            BIGINT AUTO_INCREMENT PRIMARY KEY,
    username      VARCHAR(50)  NOT NULL UNIQUE,
    password_hash VARCHAR(100) NOT NULL,
    full_name     VARCHAR(100) NOT NULL,
    role          VARCHAR(20)  NOT NULL CHECK (role IN ('INTAKE','COORDINATOR','TECHNICIAN')),
    active        BOOLEAN      NOT NULL DEFAULT TRUE
);

-- A technician is eligible for a request only if they have the skill for its category.
CREATE TABLE technician_skill (
    user_id  BIGINT      NOT NULL REFERENCES app_user(id),
    category VARCHAR(20) NOT NULL,
    PRIMARY KEY (user_id, category)
);

CREATE TABLE customer (
    id               BIGINT AUTO_INCREMENT PRIMARY KEY,
    reference        VARCHAR(20)  NOT NULL UNIQUE,
    name             VARCHAR(100) NOT NULL,
    phone            VARCHAR(30)  NOT NULL,
    phone_normalized VARCHAR(20)  NOT NULL,
    email            VARCHAR(150) NOT NULL,
    status           VARCHAR(10)  NOT NULL DEFAULT 'ACTIVE' CHECK (status IN ('ACTIVE','INACTIVE')),
    created_at       DATETIME(3)  NOT NULL
);
CREATE INDEX idx_customer_phone ON customer(phone_normalized);
CREATE INDEX idx_customer_email ON customer(email);

CREATE TABLE service_location (
    id          BIGINT AUTO_INCREMENT PRIMARY KEY,
    customer_id BIGINT       NOT NULL REFERENCES customer(id) ON DELETE CASCADE,
    label       VARCHAR(60)  NOT NULL,
    address     VARCHAR(250) NOT NULL,
    UNIQUE (customer_id, label),
    UNIQUE (id, customer_id)
);

CREATE TABLE contact (
    id               BIGINT AUTO_INCREMENT PRIMARY KEY,
    customer_id      BIGINT       NOT NULL,
    location_id      BIGINT       NOT NULL,
    name             VARCHAR(100) NOT NULL,
    phone            VARCHAR(30),
    phone_normalized VARCHAR(20),
    email            VARCHAR(150),
    CHECK (phone_normalized IS NOT NULL OR email IS NOT NULL),
    FOREIGN KEY (location_id, customer_id) REFERENCES service_location(id, customer_id) ON DELETE CASCADE
);

CREATE TABLE service_request (
    id                     BIGINT AUTO_INCREMENT PRIMARY KEY,
    reference              VARCHAR(20)  NOT NULL UNIQUE,
    client_request_id      VARCHAR(64)  NOT NULL UNIQUE,
    payload_hash           VARCHAR(64)  NOT NULL,
    customer_id            BIGINT       NOT NULL REFERENCES customer(id),
    location_id            BIGINT       NOT NULL,
    category               VARCHAR(20)  NOT NULL CHECK (category IN ('ELECTRICAL','PLUMBING','HVAC','NETWORK','GENERAL')),
    title                  VARCHAR(120) NOT NULL,
    description            VARCHAR(2000) NOT NULL,
    priority               VARCHAR(10)  NOT NULL CHECK (priority IN ('URGENT','NORMAL','LOW')),
    status                 VARCHAR(10)  NOT NULL CHECK (status IN ('NEW','TRIAGED','ASSIGNED','RESOLVED','CLOSED')),
    assigned_technician_id BIGINT       REFERENCES app_user(id),
    created_by             BIGINT       NOT NULL REFERENCES app_user(id),
    created_at             DATETIME(3)  NOT NULL,
    due_at                 DATETIME(3)  NOT NULL,
    resolved_at            DATETIME(3),
    resolution_notes       VARCHAR(2000),
    closed_at              DATETIME(3),
    version                INTEGER      NOT NULL DEFAULT 0,
    -- The database itself refuses a location that belongs to another customer.
    FOREIGN KEY (location_id, customer_id) REFERENCES service_location(id, customer_id),
    CHECK (status NOT IN ('ASSIGNED','RESOLVED','CLOSED') OR assigned_technician_id IS NOT NULL),
    -- The database itself refuses a resolved or closed request without notes.
    CHECK (status NOT IN ('RESOLVED','CLOSED')
           OR (resolution_notes IS NOT NULL AND TRIM(resolution_notes) <> '' AND resolved_at IS NOT NULL))
);
CREATE INDEX idx_request_queue ON service_request(status, due_at);
CREATE INDEX idx_request_technician ON service_request(assigned_technician_id);

CREATE TABLE request_event (
    id          BIGINT AUTO_INCREMENT PRIMARY KEY,
    request_id  BIGINT      NOT NULL REFERENCES service_request(id),
    type        VARCHAR(20) NOT NULL,
    from_status VARCHAR(10),
    to_status   VARCHAR(10),
    actor_id    BIGINT      NOT NULL REFERENCES app_user(id),
    detail      VARCHAR(2500),
    occurred_at DATETIME(3) NOT NULL
);
CREATE INDEX idx_event_request ON request_event(request_id, id);
