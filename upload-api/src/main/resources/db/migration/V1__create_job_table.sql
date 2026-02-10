CREATE TABLE job (
    id UUID PRIMARY KEY,
    job_status VARCHAR(20) NOT NULL,
    bucket VARCHAR(255) NOT NULL,
    object_key VARCHAR(1024) NOT NULL,
    original_filename VARCHAR(512),
    content_type VARCHAR(128),
    content_length BIGINT,
    created_at TIMESTAMP NOT NULL,
    updated_at TIMESTAMP
);
