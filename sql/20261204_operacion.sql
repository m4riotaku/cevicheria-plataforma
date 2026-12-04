CREATE TABLE IF NOT EXISTS user_terms_acceptance (
    user_id BIGINT NOT NULL,
    version VARCHAR(32) NOT NULL,
    accepted_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (user_id, version)
);

ALTER TABLE delivery MODIFY COLUMN driver_name VARCHAR(150) NULL;
