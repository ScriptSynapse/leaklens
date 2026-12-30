-- Upgrades a database from version 3 to version 4, which adds what is needed to follow a
-- credential until it is dealt with. Nothing that is already saved changes.

-- 1 if only the value gave the credential away, because its name looks harmless.
ALTER TABLE exposure_events ADD COLUMN by_value INTEGER NOT NULL DEFAULT 0
    CHECK (by_value IN (0, 1));
ALTER TABLE exposure_locations ADD COLUMN by_value INTEGER NOT NULL DEFAULT 0
    CHECK (by_value IN (0, 1));
