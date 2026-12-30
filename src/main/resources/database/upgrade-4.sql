-- Upgrades a database from version 3 to version 4, which adds what is needed to follow a
-- credential until it is dealt with. Nothing that is already saved changes.

-- 1 if only the value gave the credential away, because its name looks harmless.
ALTER TABLE exposure_events ADD COLUMN by_value INTEGER NOT NULL DEFAULT 0
    CHECK (by_value IN (0, 1));
ALTER TABLE exposure_locations ADD COLUMN by_value INTEGER NOT NULL DEFAULT 0
    CHECK (by_value IN (0, 1));

-- Highest score of its findings in the current files, or empty if there were none.
ALTER TABLE exposures ADD COLUMN risk_score INTEGER
    CHECK (risk_score IS NULL OR risk_score BETWEEN 0 AND 100);

-- One case for each credential in a project, whatever files it is in.
CREATE TABLE exposure_cases (
    id              INTEGER PRIMARY KEY,
    project_id      INTEGER NOT NULL REFERENCES projects (id) ON DELETE CASCADE,
    fingerprint     TEXT    NOT NULL
        CHECK (length(fingerprint) = 64 AND fingerprint NOT GLOB '*[^0-9a-f]*'),
    credential_type TEXT    NOT NULL,
    masked_preview  TEXT    NOT NULL
        CHECK (length(masked_preview) <= 40 AND masked_preview LIKE '%••••••••'),
    UNIQUE (project_id, fingerprint)
);

-- What happened to a case. Rows are only ever added, so the history cannot be rewritten.
-- by_user separates what the user stated from what an investigation verified.
CREATE TABLE case_events (
    id               INTEGER PRIMARY KEY,
    case_id          INTEGER NOT NULL REFERENCES exposure_cases (id) ON DELETE CASCADE,
    kind             TEXT    NOT NULL,
    by_user          INTEGER NOT NULL CHECK (by_user IN (0, 1)),
    current_result   TEXT    CHECK (current_result IN ('PRESENT', 'ABSENT', 'INCONCLUSIVE')),
    history_result   TEXT    CHECK (history_result IN ('PRESENT', 'ABSENT', 'INCONCLUSIVE')),
    detail           TEXT    NOT NULL,
    created_at       INTEGER NOT NULL,
    CHECK ((kind = 'CHECKED') = (current_result IS NOT NULL AND history_result IS NOT NULL)),
    CHECK (kind <> 'CHECKED' OR by_user = 0)
);

CREATE INDEX idx_case_events_case ON case_events (case_id);
