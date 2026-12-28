-- V60__Store_Uses_Pos.sql
-- A store can hide the point of sale from its menu (UI preference only). Every existing store keeps it.
ALTER TABLE stores ADD COLUMN uses_pos BOOLEAN NOT NULL DEFAULT TRUE;
