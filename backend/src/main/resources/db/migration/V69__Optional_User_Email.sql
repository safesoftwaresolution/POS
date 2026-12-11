-- The user email is optional: cashiers without one sign in with their username.
-- NULL (never an empty string) means "no email", so the unique constraint still applies to real addresses.
ALTER TABLE users ALTER COLUMN email DROP NOT NULL;
UPDATE users SET email = NULL WHERE TRIM(email) = '';
