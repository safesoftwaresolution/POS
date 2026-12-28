-- Custom footer printed at the bottom of the sale ticket (e.g. a legal notice). NULL keeps the default thank-you line.
ALTER TABLE settings ADD COLUMN ticket_footer VARCHAR(600);
