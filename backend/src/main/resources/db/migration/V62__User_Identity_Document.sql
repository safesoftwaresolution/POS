-- Optional identity document of a user. Both columns are filled together or left empty.
ALTER TABLE users ADD COLUMN document_type VARCHAR(3);
ALTER TABLE users ADD COLUMN document_number VARCHAR(20);
