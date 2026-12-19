-- Products the administrator marks to see, in Sales, how much each one generated in a date range.
-- New column only: every existing product starts unmarked.
ALTER TABLE products ADD COLUMN track_revenue BOOLEAN NOT NULL DEFAULT FALSE;
