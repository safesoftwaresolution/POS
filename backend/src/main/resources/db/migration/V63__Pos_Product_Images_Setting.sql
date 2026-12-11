-- Whether the point of sale draws product pictures. TRUE keeps what every store has today.
ALTER TABLE settings ADD COLUMN show_pos_images BOOLEAN NOT NULL DEFAULT TRUE;
