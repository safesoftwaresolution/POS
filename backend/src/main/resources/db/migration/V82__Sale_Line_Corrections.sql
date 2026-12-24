-- Lines a correction request asks the sale to have, as JSON; null for the other request types.
ALTER TABLE sale_correction_requests ADD COLUMN requested_items VARCHAR(8000);
