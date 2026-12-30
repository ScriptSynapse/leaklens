-- Upgrades a database from version 1 to version 2.

-- Version 1 only saved completed scans, so that is what every existing scan is.
ALTER TABLE scans ADD COLUMN status TEXT NOT NULL DEFAULT 'COMPLETED'
    CHECK (status IN ('COMPLETED', 'CANCELLED', 'FAILED'));

ALTER TABLE findings ADD COLUMN confidence INTEGER NOT NULL DEFAULT 0
    CHECK (confidence BETWEEN 0 AND 100);

-- Version 1 only had the confidence as text, such as "65% confident: ...". Converting that text
-- to a number reads the digits at its start.
UPDATE findings
SET confidence = (SELECT min(100, max(0, CAST(explanation AS INTEGER)))
                  FROM risk_factors
                  WHERE finding_id = findings.id AND name = 'Detection confidence')
WHERE EXISTS (SELECT 1 FROM risk_factors
              WHERE finding_id = findings.id AND name = 'Detection confidence');

-- Empty for findings from version 1, whose values were never kept. The check only accepts text
-- that ends in eight dots, so the database itself refuses a complete credential here.
ALTER TABLE findings ADD COLUMN masked_preview TEXT NOT NULL DEFAULT ''
    CHECK (masked_preview = ''
           OR (length(masked_preview) <= 40 AND masked_preview LIKE '%••••••••'));
