CREATE EXTENSION IF NOT EXISTS btree_gist;

CREATE TABLE customers (
    id UUID PRIMARY KEY,
    full_name TEXT NOT NULL CHECK (length(trim(full_name)) > 0),
    email TEXT NOT NULL UNIQUE CHECK (length(trim(email)) > 0)
);

CREATE TABLE dealerships (
    id UUID PRIMARY KEY,
    name TEXT NOT NULL CHECK (length(trim(name)) > 0),
    time_zone TEXT NOT NULL DEFAULT 'UTC'
);

CREATE TABLE vehicles (
    id UUID PRIMARY KEY,
    customer_id UUID NOT NULL REFERENCES customers(id),
    make TEXT NOT NULL CHECK (length(trim(make)) > 0),
    model TEXT NOT NULL CHECK (length(trim(model)) > 0),
    registration TEXT NOT NULL UNIQUE CHECK (length(trim(registration)) > 0),
    UNIQUE (id, customer_id)
);

CREATE TABLE service_types (
    id UUID PRIMARY KEY,
    code TEXT NOT NULL UNIQUE,
    name TEXT NOT NULL CHECK (length(trim(name)) > 0),
    duration_minutes INTEGER,
    custom_service BOOLEAN NOT NULL DEFAULT FALSE,
    UNIQUE (id, custom_service),
    CHECK (
        (custom_service AND duration_minutes IS NULL)
        OR
        (NOT custom_service AND duration_minutes BETWEEN 30 AND 480 AND duration_minutes % 30 = 0)
    )
);

CREATE TABLE dealership_services (
    dealership_id UUID NOT NULL REFERENCES dealerships(id),
    service_type_id UUID NOT NULL REFERENCES service_types(id),
    PRIMARY KEY (dealership_id, service_type_id)
);

CREATE TABLE service_bays (
    id UUID PRIMARY KEY,
    dealership_id UUID NOT NULL REFERENCES dealerships(id),
    name TEXT NOT NULL,
    UNIQUE (id, dealership_id),
    UNIQUE (dealership_id, name)
);

CREATE TABLE technicians (
    id UUID PRIMARY KEY,
    dealership_id UUID NOT NULL REFERENCES dealerships(id),
    full_name TEXT NOT NULL CHECK (length(trim(full_name)) > 0),
    UNIQUE (id, dealership_id)
);

CREATE TABLE technician_service_eligibility (
    technician_id UUID NOT NULL REFERENCES technicians(id),
    service_type_id UUID NOT NULL REFERENCES service_types(id),
    PRIMARY KEY (technician_id, service_type_id)
);

CREATE TABLE dealership_business_hours (
    dealership_id UUID NOT NULL REFERENCES dealerships(id),
    iso_day_of_week SMALLINT NOT NULL CHECK (iso_day_of_week BETWEEN 1 AND 7),
    opens_at TIME NOT NULL,
    closes_at TIME NOT NULL,
    PRIMARY KEY (dealership_id, iso_day_of_week),
    CHECK (opens_at < closes_at)
);

CREATE TABLE appointments (
    id UUID PRIMARY KEY,
    customer_id UUID NOT NULL REFERENCES customers(id),
    vehicle_id UUID NOT NULL,
    dealership_id UUID NOT NULL,
    service_type_id UUID NOT NULL,
    custom_service BOOLEAN NOT NULL DEFAULT FALSE,
    custom_service_description TEXT,
    duration_minutes INTEGER NOT NULL CHECK (duration_minutes BETWEEN 30 AND 480 AND duration_minutes % 30 = 0),
    service_bay_id UUID NOT NULL,
    technician_id UUID NOT NULL,
    starts_at TIMESTAMPTZ NOT NULL,
    ends_at TIMESTAMPTZ NOT NULL,
    idempotency_key TEXT NOT NULL CHECK (length(trim(idempotency_key)) BETWEEN 1 AND 200),
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT appointments_vehicle_owner_fk
        FOREIGN KEY (vehicle_id, customer_id) REFERENCES vehicles(id, customer_id),
    CONSTRAINT appointments_dealership_service_fk
        FOREIGN KEY (dealership_id, service_type_id) REFERENCES dealership_services(dealership_id, service_type_id),
    CONSTRAINT appointments_service_kind_fk
        FOREIGN KEY (service_type_id, custom_service) REFERENCES service_types(id, custom_service),
    CONSTRAINT appointments_dealership_bay_fk
        FOREIGN KEY (service_bay_id, dealership_id) REFERENCES service_bays(id, dealership_id),
    CONSTRAINT appointments_dealership_technician_fk
        FOREIGN KEY (technician_id, dealership_id) REFERENCES technicians(id, dealership_id),
    CONSTRAINT appointments_technician_eligibility_fk
        FOREIGN KEY (technician_id, service_type_id)
            REFERENCES technician_service_eligibility(technician_id, service_type_id),
    CONSTRAINT appointments_service_description_ck
        CHECK (
            (custom_service_description IS NULL)
            OR (length(trim(custom_service_description)) BETWEEN 3 AND 200)
        ),
    CONSTRAINT appointments_service_kind_ck
        CHECK (
            (custom_service AND custom_service_description IS NOT NULL
                AND length(trim(custom_service_description)) BETWEEN 3 AND 200)
            OR (NOT custom_service AND custom_service_description IS NULL)
        ),
    CONSTRAINT appointments_interval_ck
        CHECK (ends_at > starts_at AND ends_at - starts_at = make_interval(mins => duration_minutes)),
    CONSTRAINT appointments_customer_idempotency_uk
        UNIQUE (customer_id, idempotency_key),
    CONSTRAINT appointments_bay_no_overlap
        EXCLUDE USING gist (
            service_bay_id WITH =,
            tstzrange(starts_at, ends_at, '[)') WITH &&
        ),
    CONSTRAINT appointments_technician_no_overlap
        EXCLUDE USING gist (
            technician_id WITH =,
            tstzrange(starts_at, ends_at, '[)') WITH &&
        )
);

CREATE INDEX appointments_customer_start_idx ON appointments(customer_id, starts_at);
CREATE INDEX appointments_dealership_start_idx ON appointments(dealership_id, starts_at);
