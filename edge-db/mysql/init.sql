CREATE TABLE edge_credentials
(
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    facility_id VARCHAR(255),
    access_token TEXT,
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE edge_auth_sessions
(
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    session_id VARCHAR(255),
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE edge_local_audit_log
(
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    event_type VARCHAR(255),
    details TEXT,
    event_time TIMESTAMP DEFAULT CURRENT_TIMESTAMP
);