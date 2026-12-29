-- LEAKLENS database, version 1.
--
-- Statements are separated by a semicolon at the end of a line.
-- Times are milliseconds since 1970 in UTC, so they sort correctly in every time zone.

CREATE TABLE projects (
    id             INTEGER PRIMARY KEY,
    name           TEXT    NOT NULL CHECK (length(name) > 0),
    root_directory TEXT    NOT NULL UNIQUE,
    created_at     INTEGER NOT NULL
);

CREATE TABLE scans (
    id                 INTEGER PRIMARY KEY,
    project_id         INTEGER NOT NULL REFERENCES projects (id) ON DELETE CASCADE,
    started_at         INTEGER NOT NULL,
    finished_at        INTEGER NOT NULL CHECK (finished_at >= started_at),
    files_scanned      INTEGER NOT NULL CHECK (files_scanned >= 0),
    files_skipped      INTEGER NOT NULL CHECK (files_skipped >= 0),
    bytes_scanned      INTEGER NOT NULL CHECK (bytes_scanned >= 0),
    ignored_candidates INTEGER NOT NULL CHECK (ignored_candidates >= 0)
);

CREATE INDEX idx_scans_project ON scans (project_id, finished_at);
CREATE INDEX idx_scans_finished ON scans (finished_at);

-- What one scan saw. The fingerprint check only accepts 64 hexadecimal characters, so the
-- database itself refuses a raw credential in that column.
CREATE TABLE findings (
    id              INTEGER PRIMARY KEY,
    scan_id         INTEGER NOT NULL REFERENCES scans (id) ON DELETE CASCADE,
    credential_type TEXT    NOT NULL,
    relative_path   TEXT    NOT NULL,
    line_number     INTEGER NOT NULL CHECK (line_number >= 1),
    risk_score      INTEGER NOT NULL CHECK (risk_score BETWEEN 0 AND 100),
    fingerprint     TEXT    NOT NULL
        CHECK (length(fingerprint) = 64 AND fingerprint NOT GLOB '*[^0-9a-f]*')
);

CREATE INDEX idx_findings_scan ON findings (scan_id);
CREATE INDEX idx_findings_fingerprint ON findings (fingerprint);

-- The parts that explain each risk score, in display order.
CREATE TABLE risk_factors (
    finding_id  INTEGER NOT NULL REFERENCES findings (id) ON DELETE CASCADE,
    position    INTEGER NOT NULL,
    name        TEXT    NOT NULL,
    points      INTEGER NOT NULL,
    maximum     INTEGER NOT NULL,
    explanation TEXT    NOT NULL,
    PRIMARY KEY (finding_id, position),
    CHECK (points BETWEEN 0 AND maximum)
) WITHOUT ROWID;

-- What the user decided. This belongs to the project rather than to one scan, so a decision
-- still applies when a later scan finds the same secret in the same file.
CREATE TABLE remediations (
    id            INTEGER PRIMARY KEY,
    project_id    INTEGER NOT NULL REFERENCES projects (id) ON DELETE CASCADE,
    fingerprint   TEXT    NOT NULL
        CHECK (length(fingerprint) = 64 AND fingerprint NOT GLOB '*[^0-9a-f]*'),
    relative_path TEXT    NOT NULL,
    status        TEXT    NOT NULL
        CHECK (status IN ('OPEN', 'UNDER_REVIEW', 'RESOLVED', 'ACCEPTED_RISK', 'FALSE_POSITIVE')),
    note          TEXT    NOT NULL,
    updated_at    INTEGER NOT NULL,
    UNIQUE (project_id, fingerprint, relative_path)
);

-- A record of changes. Entries stay when their project is deleted.
CREATE TABLE audit_logs (
    id         INTEGER PRIMARY KEY,
    project_id INTEGER REFERENCES projects (id) ON DELETE SET NULL,
    action     TEXT    NOT NULL,
    detail     TEXT    NOT NULL,
    created_at INTEGER NOT NULL
);

CREATE INDEX idx_audit_logs_project ON audit_logs (project_id);
