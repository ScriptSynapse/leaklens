-- Upgrades a database from version 2 to version 3, which adds the evidence from Git history.
-- Nothing in the existing tables changes.

-- One examination of a project's current files and Git history. The scope is saved with it,
-- because "not found" only means something together with what was searched.
CREATE TABLE investigations (
    id                   INTEGER PRIMARY KEY,
    project_id           INTEGER NOT NULL REFERENCES projects (id) ON DELETE CASCADE,
    started_at           INTEGER NOT NULL,
    finished_at          INTEGER NOT NULL CHECK (finished_at >= started_at),
    extensions           TEXT    NOT NULL,
    excluded_directories TEXT    NOT NULL,
    max_file_size        INTEGER NOT NULL CHECK (max_file_size > 0),
    head_branch          TEXT    NOT NULL,
    commits              INTEGER NOT NULL CHECK (commits >= 0),
    versions             INTEGER NOT NULL CHECK (versions >= 0)
);

CREATE INDEX idx_investigations_project ON investigations (project_id, finished_at);

-- What could not be examined. An investigation without rows here is complete.
CREATE TABLE investigation_gaps (
    investigation_id INTEGER NOT NULL REFERENCES investigations (id) ON DELETE CASCADE,
    reason           TEXT    NOT NULL,
    amount           INTEGER NOT NULL CHECK (amount > 0),
    PRIMARY KEY (investigation_id, reason)
) WITHOUT ROWID;

-- Only commits that are evidence for something. Their messages are never read or saved, because
-- a message can contain a credential. Names and times are claims made by the commit's author.
CREATE TABLE git_commits (
    id               INTEGER PRIMARY KEY,
    investigation_id INTEGER NOT NULL REFERENCES investigations (id) ON DELETE CASCADE,
    hash             TEXT    NOT NULL
        CHECK (length(hash) IN (40, 64) AND hash NOT GLOB '*[^0-9a-f]*'),
    parents          TEXT    NOT NULL CHECK (parents NOT GLOB '*[^0-9a-f ]*'),
    author_name      TEXT    NOT NULL,
    author_email     TEXT    NOT NULL,
    authored_at      INTEGER,
    committed_at     INTEGER,
    UNIQUE (investigation_id, hash)
);

-- One credential in one investigation.
CREATE TABLE exposures (
    id               INTEGER PRIMARY KEY,
    investigation_id INTEGER NOT NULL REFERENCES investigations (id) ON DELETE CASCADE,
    fingerprint      TEXT    NOT NULL
        CHECK (length(fingerprint) = 64 AND fingerprint NOT GLOB '*[^0-9a-f]*'),
    credential_type  TEXT    NOT NULL,
    masked_preview   TEXT    NOT NULL
        CHECK (length(masked_preview) <= 40 AND masked_preview LIKE '%••••••••'),
    commits          INTEGER NOT NULL CHECK (commits >= 0),
    last_commit_id   INTEGER REFERENCES git_commits (id),
    UNIQUE (investigation_id, fingerprint)
);

CREATE INDEX idx_exposures_fingerprint ON exposures (fingerprint);
CREATE INDEX idx_exposures_last_commit ON exposures (last_commit_id);

CREATE TABLE exposure_events (
    exposure_id   INTEGER NOT NULL REFERENCES exposures (id) ON DELETE CASCADE,
    position      INTEGER NOT NULL,
    commit_id     INTEGER NOT NULL REFERENCES git_commits (id) ON DELETE CASCADE,
    kind          TEXT    NOT NULL,
    relative_path TEXT    NOT NULL,
    previous_path TEXT    NOT NULL,
    line_number   INTEGER NOT NULL CHECK (line_number >= 0),
    occurrences   INTEGER NOT NULL CHECK (occurrences >= 0),
    blob          TEXT    NOT NULL CHECK (blob NOT GLOB '*[^0-9a-f]*'),
    PRIMARY KEY (exposure_id, position)
) WITHOUT ROWID;

CREATE INDEX idx_exposure_events_commit ON exposure_events (commit_id);

-- Branches, tags and other names that lead to a credential.
CREATE TABLE exposure_refs (
    exposure_id INTEGER NOT NULL REFERENCES exposures (id) ON DELETE CASCADE,
    position    INTEGER NOT NULL,
    name        TEXT    NOT NULL,
    kind        TEXT    NOT NULL,
    commit_hash TEXT    NOT NULL CHECK (commit_hash NOT GLOB '*[^0-9a-f]*'),
    at_tip      INTEGER NOT NULL CHECK (at_tip IN (0, 1)),
    PRIMARY KEY (exposure_id, position)
) WITHOUT ROWID;

-- Where a credential was in the files on disk.
CREATE TABLE exposure_locations (
    exposure_id   INTEGER NOT NULL REFERENCES exposures (id) ON DELETE CASCADE,
    position      INTEGER NOT NULL,
    relative_path TEXT    NOT NULL,
    line_number   INTEGER NOT NULL CHECK (line_number >= 1),
    PRIMARY KEY (exposure_id, position)
) WITHOUT ROWID;
