-- Upgrades a database from version 4 to version 5, which remembers the key of its fingerprints.
-- With another key, LEAKLENS would recognise nothing and could call a credential removed that is
-- still there.

-- The fingerprint of a fixed text, never of a credential. It shows whether a key is the right one
-- without revealing it.
CREATE TABLE key_check (
    id          INTEGER PRIMARY KEY CHECK (id = 1),
    fingerprint TEXT    NOT NULL
        CHECK (length(fingerprint) = 64 AND fingerprint NOT GLOB '*[^0-9a-f]*')
);
