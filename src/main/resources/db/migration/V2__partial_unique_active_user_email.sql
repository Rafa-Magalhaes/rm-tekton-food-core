ALTER TABLE users DROP CONSTRAINT uk_users_email;

DROP INDEX idx_users_email_active;

CREATE UNIQUE INDEX uk_users_email_active ON users (email) WHERE active = TRUE;