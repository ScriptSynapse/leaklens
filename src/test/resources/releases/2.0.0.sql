-- Fingerprint key: f1c3a6cb1117b72815f6109d3f284cb56c50b69be5137cadc0d81e3a680e3db4
PRAGMA user_version=2;
BEGIN TRANSACTION;
CREATE TABLE audit_logs (
    id         INTEGER PRIMARY KEY,
    project_id INTEGER REFERENCES projects (id) ON DELETE SET NULL,
    action     TEXT    NOT NULL,
    detail     TEXT    NOT NULL,
    created_at INTEGER NOT NULL
);
INSERT INTO "audit_logs" VALUES(1,1,'SCAN_SAVED','online-shop: 8 files scanned, 11 findings',1798625187929);
INSERT INTO "audit_logs" VALUES(2,1,'SCAN_SAVED','online-shop: 9 files scanned, 12 findings',1798625188975);
INSERT INTO "audit_logs" VALUES(3,1,'SCAN_SAVED','online-shop: 8 files scanned, 11 findings',1798625189394);
INSERT INTO "audit_logs" VALUES(4,1,'FINDING_UPDATED','API key in .env.production set to Resolved',1798625189601);
INSERT INTO "audit_logs" VALUES(5,1,'FINDING_UPDATED','Cloud access key in src/main/java/shop/StorageClient.java set to False Positive',1798625189662);
CREATE TABLE findings (
    id              INTEGER PRIMARY KEY,
    scan_id         INTEGER NOT NULL REFERENCES scans (id) ON DELETE CASCADE,
    credential_type TEXT    NOT NULL,
    relative_path   TEXT    NOT NULL,
    line_number     INTEGER NOT NULL CHECK (line_number >= 1),
    risk_score      INTEGER NOT NULL CHECK (risk_score BETWEEN 0 AND 100),
    fingerprint     TEXT    NOT NULL
        CHECK (length(fingerprint) = 64 AND fingerprint NOT GLOB '*[^0-9a-f]*')
, confidence INTEGER NOT NULL DEFAULT 0
    CHECK (confidence BETWEEN 0 AND 100), masked_preview TEXT NOT NULL DEFAULT ''
    CHECK (masked_preview = ''
           OR (length(masked_preview) <= 40 AND masked_preview LIKE '%••••••••')));
INSERT INTO "findings" VALUES(1,1,'API_KEY','.env.production',5,83,'cd0c7d08e030dad190b77dc7ed27e133dea1a4031dc9aa6a441bdcec8ee8cd91',95,'sk_live_••••••••');
INSERT INTO "findings" VALUES(2,1,'CLOUD_ACCESS_KEY','src/main/java/shop/StorageClient.java',6,80,'bfa4c4cc43a929c9a4dd0d774658da03ea9005d522b51a8be9298b0d5d359cbe',95,'AKIA••••••••');
INSERT INTO "findings" VALUES(3,1,'DATABASE_PASSWORD','.env.production',4,77,'9f663947e805cf04689b76ef91bd3d364cf79eb6bdef7e68d68e9614b4622cd8',65,'••••••••');
INSERT INTO "findings" VALUES(4,1,'API_KEY','web/config.js',3,77,'790c247c4cb8575230d6196b680e09265bf818ffd44d37d0a5900d9654857233',95,'AIza••••••••');
INSERT INTO "findings" VALUES(5,1,'DATABASE_PASSWORD','scripts/backup.py',4,76,'ef95e082b9d7ce0b514f029dab237e4ab71e5becd70231895e49e87fff6d8f69',90,'••••••••');
INSERT INTO "findings" VALUES(6,1,'DATABASE_PASSWORD','scripts/backup.py',3,71,'9f663947e805cf04689b76ef91bd3d364cf79eb6bdef7e68d68e9614b4622cd8',65,'••••••••');
INSERT INTO "findings" VALUES(7,1,'PRIVATE_KEY','keys/deploy.txt',1,70,'e77b8475286713e106456836d53be6c603e3f7b5f672a4b3dde910d54c25b1ed',95,'••••••••');
INSERT INTO "findings" VALUES(8,1,'JWT_SIGNING_SECRET','src/main/resources/application.yml',10,68,'f399f81986a179cb1f4f76c2aad346179aa4ab73ec6013c8613541a8a4048be7',65,'••••••••');
INSERT INTO "findings" VALUES(9,1,'PASSWORD','src/main/resources/application.yml',8,63,'b28d7e454eeeb91b9b3294eae4f41fbdb360e172303f473e9638132493c20ff4',65,'••••••••');
INSERT INTO "findings" VALUES(10,1,'PASSWORD','src/test/java/shop/LoginTest.java',5,41,'4d5267c90e7835477dacbb6fdc1109a1f81857e44dbde79aa3ce26d7f3a2d4c2',20,'••••••••');
INSERT INTO "findings" VALUES(11,1,'HIGH_ENTROPY_STRING','web/config.js',6,37,'d91e3e566255cfa54a3fa2340db7588ba0d4379cb26bf6ca2b621b0fd1e0ee52',35,'••••••••');
INSERT INTO "findings" VALUES(12,2,'API_KEY','.env.production',5,83,'cd0c7d08e030dad190b77dc7ed27e133dea1a4031dc9aa6a441bdcec8ee8cd91',95,'sk_live_••••••••');
INSERT INTO "findings" VALUES(13,2,'CLOUD_ACCESS_KEY','src/main/java/shop/StorageClient.java',6,80,'bfa4c4cc43a929c9a4dd0d774658da03ea9005d522b51a8be9298b0d5d359cbe',95,'AKIA••••••••');
INSERT INTO "findings" VALUES(14,2,'DATABASE_PASSWORD','.env.production',4,77,'9f663947e805cf04689b76ef91bd3d364cf79eb6bdef7e68d68e9614b4622cd8',65,'••••••••');
INSERT INTO "findings" VALUES(15,2,'API_KEY','web/config.js',3,77,'790c247c4cb8575230d6196b680e09265bf818ffd44d37d0a5900d9654857233',95,'AIza••••••••');
INSERT INTO "findings" VALUES(16,2,'DATABASE_PASSWORD','scripts/backup.py',4,76,'ef95e082b9d7ce0b514f029dab237e4ab71e5becd70231895e49e87fff6d8f69',90,'••••••••');
INSERT INTO "findings" VALUES(17,2,'DATABASE_PASSWORD','scripts/backup.py',3,71,'9f663947e805cf04689b76ef91bd3d364cf79eb6bdef7e68d68e9614b4622cd8',65,'••••••••');
INSERT INTO "findings" VALUES(18,2,'PRIVATE_KEY','keys/deploy.txt',1,70,'e77b8475286713e106456836d53be6c603e3f7b5f672a4b3dde910d54c25b1ed',95,'••••••••');
INSERT INTO "findings" VALUES(19,2,'JWT_SIGNING_SECRET','src/main/resources/application.yml',10,68,'f399f81986a179cb1f4f76c2aad346179aa4ab73ec6013c8613541a8a4048be7',65,'••••••••');
INSERT INTO "findings" VALUES(20,2,'PASSWORD','src/main/resources/application.yml',8,63,'b28d7e454eeeb91b9b3294eae4f41fbdb360e172303f473e9638132493c20ff4',65,'••••••••');
INSERT INTO "findings" VALUES(21,2,'PASSWORD','old.properties',1,58,'73dc6d5f41cf68cc50f002cf812b268764f482b87edbd5d7e028cd21cd94f27d',60,'••••••••');
INSERT INTO "findings" VALUES(22,2,'PASSWORD','src/test/java/shop/LoginTest.java',5,41,'4d5267c90e7835477dacbb6fdc1109a1f81857e44dbde79aa3ce26d7f3a2d4c2',20,'••••••••');
INSERT INTO "findings" VALUES(23,2,'HIGH_ENTROPY_STRING','web/config.js',6,37,'d91e3e566255cfa54a3fa2340db7588ba0d4379cb26bf6ca2b621b0fd1e0ee52',35,'••••••••');
INSERT INTO "findings" VALUES(24,3,'API_KEY','.env.production',5,83,'cd0c7d08e030dad190b77dc7ed27e133dea1a4031dc9aa6a441bdcec8ee8cd91',95,'sk_live_••••••••');
INSERT INTO "findings" VALUES(25,3,'CLOUD_ACCESS_KEY','src/main/java/shop/StorageClient.java',6,80,'bfa4c4cc43a929c9a4dd0d774658da03ea9005d522b51a8be9298b0d5d359cbe',95,'AKIA••••••••');
INSERT INTO "findings" VALUES(26,3,'DATABASE_PASSWORD','.env.production',4,77,'9f663947e805cf04689b76ef91bd3d364cf79eb6bdef7e68d68e9614b4622cd8',65,'••••••••');
INSERT INTO "findings" VALUES(27,3,'API_KEY','web/config.js',3,77,'790c247c4cb8575230d6196b680e09265bf818ffd44d37d0a5900d9654857233',95,'AIza••••••••');
INSERT INTO "findings" VALUES(28,3,'DATABASE_PASSWORD','scripts/backup.py',4,76,'ef95e082b9d7ce0b514f029dab237e4ab71e5becd70231895e49e87fff6d8f69',90,'••••••••');
INSERT INTO "findings" VALUES(29,3,'DATABASE_PASSWORD','scripts/backup.py',3,71,'9f663947e805cf04689b76ef91bd3d364cf79eb6bdef7e68d68e9614b4622cd8',65,'••••••••');
INSERT INTO "findings" VALUES(30,3,'PRIVATE_KEY','keys/deploy.txt',1,70,'e77b8475286713e106456836d53be6c603e3f7b5f672a4b3dde910d54c25b1ed',95,'••••••••');
INSERT INTO "findings" VALUES(31,3,'JWT_SIGNING_SECRET','src/main/resources/application.yml',10,68,'f399f81986a179cb1f4f76c2aad346179aa4ab73ec6013c8613541a8a4048be7',65,'••••••••');
INSERT INTO "findings" VALUES(32,3,'PASSWORD','src/main/resources/application.yml',8,63,'b28d7e454eeeb91b9b3294eae4f41fbdb360e172303f473e9638132493c20ff4',65,'••••••••');
INSERT INTO "findings" VALUES(33,3,'PASSWORD','src/test/java/shop/LoginTest.java',5,41,'4d5267c90e7835477dacbb6fdc1109a1f81857e44dbde79aa3ce26d7f3a2d4c2',20,'••••••••');
INSERT INTO "findings" VALUES(34,3,'HIGH_ENTROPY_STRING','web/config.js',6,37,'d91e3e566255cfa54a3fa2340db7588ba0d4379cb26bf6ca2b621b0fd1e0ee52',35,'••••••••');
CREATE TABLE projects (
    id             INTEGER PRIMARY KEY,
    name           TEXT    NOT NULL CHECK (length(name) > 0),
    root_directory TEXT    NOT NULL UNIQUE,
    created_at     INTEGER NOT NULL
);
INSERT INTO "projects" VALUES(1,'online-shop','C:\work\online-shop',1798625187929);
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
INSERT INTO "remediations" VALUES(1,1,'cd0c7d08e030dad190b77dc7ed27e133dea1a4031dc9aa6a441bdcec8ee8cd91','.env.production','RESOLVED','Replaced in the vault',1798625189601);
INSERT INTO "remediations" VALUES(2,1,'bfa4c4cc43a929c9a4dd0d774658da03ea9005d522b51a8be9298b0d5d359cbe','src/main/java/shop/StorageClient.java','FALSE_POSITIVE','Only an example',1798625189662);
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
INSERT INTO "risk_factors" VALUES(1,0,'Credential type and potential impact',24,30,'API key');
INSERT INTO "risk_factors" VALUES(1,1,'Detection confidence',24,25,'95% confident: matches a known credential format; connection or login details nearby');
INSERT INTO "risk_factors" VALUES(1,2,'File context',20,20,'Production file');
INSERT INTO "risk_factors" VALUES(1,3,'Exposure context',5,15,'stored as readable text');
INSERT INTO "risk_factors" VALUES(1,4,'Additional evidence',10,10,'connection or login details nearby; recognised credential format; value looks randomly generated');
INSERT INTO "risk_factors" VALUES(2,0,'Credential type and potential impact',30,30,'Cloud access key');
INSERT INTO "risk_factors" VALUES(2,1,'Detection confidence',24,25,'95% confident: matches a known credential format; connection or login details nearby');
INSERT INTO "risk_factors" VALUES(2,2,'File context',14,20,'Source code');
INSERT INTO "risk_factors" VALUES(2,3,'Exposure context',5,15,'stored as readable text');
INSERT INTO "risk_factors" VALUES(2,4,'Additional evidence',7,10,'connection or login details nearby; recognised credential format');
INSERT INTO "risk_factors" VALUES(3,0,'Credential type and potential impact',27,30,'Database password');
INSERT INTO "risk_factors" VALUES(3,1,'Detection confidence',16,25,'65% confident: variable name suggests a credential; connection or login details nearby');
INSERT INTO "risk_factors" VALUES(3,2,'File context',20,20,'Production file');
INSERT INTO "risk_factors" VALUES(3,3,'Exposure context',10,15,'stored as readable text; found in 2 places');
INSERT INTO "risk_factors" VALUES(3,4,'Additional evidence',4,10,'connection or login details nearby');
INSERT INTO "risk_factors" VALUES(4,0,'Credential type and potential impact',24,30,'API key');
INSERT INTO "risk_factors" VALUES(4,1,'Detection confidence',24,25,'95% confident: matches a known credential format; connection or login details nearby');
INSERT INTO "risk_factors" VALUES(4,2,'File context',14,20,'Source code');
INSERT INTO "risk_factors" VALUES(4,3,'Exposure context',5,15,'stored as readable text');
INSERT INTO "risk_factors" VALUES(4,4,'Additional evidence',10,10,'connection or login details nearby; recognised credential format; value looks randomly generated');
INSERT INTO "risk_factors" VALUES(5,0,'Credential type and potential impact',27,30,'Database password');
INSERT INTO "risk_factors" VALUES(5,1,'Detection confidence',23,25,'90% confident: matches a known credential format; connection or login details nearby');
INSERT INTO "risk_factors" VALUES(5,2,'File context',14,20,'Source code');
INSERT INTO "risk_factors" VALUES(5,3,'Exposure context',5,15,'stored as readable text');
INSERT INTO "risk_factors" VALUES(5,4,'Additional evidence',7,10,'connection or login details nearby; recognised credential format');
INSERT INTO "risk_factors" VALUES(6,0,'Credential type and potential impact',27,30,'Database password');
INSERT INTO "risk_factors" VALUES(6,1,'Detection confidence',16,25,'65% confident: variable name suggests a credential; connection or login details nearby');
INSERT INTO "risk_factors" VALUES(6,2,'File context',14,20,'Source code');
INSERT INTO "risk_factors" VALUES(6,3,'Exposure context',10,15,'stored as readable text; found in 2 places');
INSERT INTO "risk_factors" VALUES(6,4,'Additional evidence',4,10,'connection or login details nearby');
INSERT INTO "risk_factors" VALUES(7,0,'Credential type and potential impact',30,30,'Private key');
INSERT INTO "risk_factors" VALUES(7,1,'Detection confidence',24,25,'95% confident: matches a known credential format');
INSERT INTO "risk_factors" VALUES(7,2,'File context',8,20,'Plain text file');
INSERT INTO "risk_factors" VALUES(7,3,'Exposure context',5,15,'stored as readable text');
INSERT INTO "risk_factors" VALUES(7,4,'Additional evidence',3,10,'recognised credential format');
INSERT INTO "risk_factors" VALUES(8,0,'Credential type and potential impact',27,30,'JWT signing secret');
INSERT INTO "risk_factors" VALUES(8,1,'Detection confidence',16,25,'65% confident: variable name suggests a credential; connection or login details nearby');
INSERT INTO "risk_factors" VALUES(8,2,'File context',16,20,'Configuration file');
INSERT INTO "risk_factors" VALUES(8,3,'Exposure context',5,15,'stored as readable text');
INSERT INTO "risk_factors" VALUES(8,4,'Additional evidence',4,10,'connection or login details nearby');
INSERT INTO "risk_factors" VALUES(9,0,'Credential type and potential impact',22,30,'Password');
INSERT INTO "risk_factors" VALUES(9,1,'Detection confidence',16,25,'65% confident: variable name suggests a credential; connection or login details nearby');
INSERT INTO "risk_factors" VALUES(9,2,'File context',16,20,'Configuration file');
INSERT INTO "risk_factors" VALUES(9,3,'Exposure context',5,15,'stored as readable text');
INSERT INTO "risk_factors" VALUES(9,4,'Additional evidence',4,10,'connection or login details nearby');
INSERT INTO "risk_factors" VALUES(10,0,'Credential type and potential impact',22,30,'Password');
INSERT INTO "risk_factors" VALUES(10,1,'Detection confidence',5,25,'20% confident: variable name suggests a credential; connection or login details nearby; value resembles a default or test value; test or example file');
INSERT INTO "risk_factors" VALUES(10,2,'File context',5,20,'Test or example file');
INSERT INTO "risk_factors" VALUES(10,3,'Exposure context',5,15,'stored as readable text');
INSERT INTO "risk_factors" VALUES(10,4,'Additional evidence',4,10,'connection or login details nearby');
INSERT INTO "risk_factors" VALUES(11,0,'Credential type and potential impact',5,30,'Suspicious high-entropy string');
INSERT INTO "risk_factors" VALUES(11,1,'Detection confidence',9,25,'35% confident: looks random, but nothing else identifies it; connection or login details nearby');
INSERT INTO "risk_factors" VALUES(11,2,'File context',14,20,'Source code');
INSERT INTO "risk_factors" VALUES(11,3,'Exposure context',5,15,'stored as readable text');
INSERT INTO "risk_factors" VALUES(11,4,'Additional evidence',4,10,'connection or login details nearby');
INSERT INTO "risk_factors" VALUES(12,0,'Credential type and potential impact',24,30,'API key');
INSERT INTO "risk_factors" VALUES(12,1,'Detection confidence',24,25,'95% confident: matches a known credential format; connection or login details nearby');
INSERT INTO "risk_factors" VALUES(12,2,'File context',20,20,'Production file');
INSERT INTO "risk_factors" VALUES(12,3,'Exposure context',5,15,'stored as readable text');
INSERT INTO "risk_factors" VALUES(12,4,'Additional evidence',10,10,'connection or login details nearby; recognised credential format; value looks randomly generated');
INSERT INTO "risk_factors" VALUES(13,0,'Credential type and potential impact',30,30,'Cloud access key');
INSERT INTO "risk_factors" VALUES(13,1,'Detection confidence',24,25,'95% confident: matches a known credential format; connection or login details nearby');
INSERT INTO "risk_factors" VALUES(13,2,'File context',14,20,'Source code');
INSERT INTO "risk_factors" VALUES(13,3,'Exposure context',5,15,'stored as readable text');
INSERT INTO "risk_factors" VALUES(13,4,'Additional evidence',7,10,'connection or login details nearby; recognised credential format');
INSERT INTO "risk_factors" VALUES(14,0,'Credential type and potential impact',27,30,'Database password');
INSERT INTO "risk_factors" VALUES(14,1,'Detection confidence',16,25,'65% confident: variable name suggests a credential; connection or login details nearby');
INSERT INTO "risk_factors" VALUES(14,2,'File context',20,20,'Production file');
INSERT INTO "risk_factors" VALUES(14,3,'Exposure context',10,15,'stored as readable text; found in 2 places');
INSERT INTO "risk_factors" VALUES(14,4,'Additional evidence',4,10,'connection or login details nearby');
INSERT INTO "risk_factors" VALUES(15,0,'Credential type and potential impact',24,30,'API key');
INSERT INTO "risk_factors" VALUES(15,1,'Detection confidence',24,25,'95% confident: matches a known credential format; connection or login details nearby');
INSERT INTO "risk_factors" VALUES(15,2,'File context',14,20,'Source code');
INSERT INTO "risk_factors" VALUES(15,3,'Exposure context',5,15,'stored as readable text');
INSERT INTO "risk_factors" VALUES(15,4,'Additional evidence',10,10,'connection or login details nearby; recognised credential format; value looks randomly generated');
INSERT INTO "risk_factors" VALUES(16,0,'Credential type and potential impact',27,30,'Database password');
INSERT INTO "risk_factors" VALUES(16,1,'Detection confidence',23,25,'90% confident: matches a known credential format; connection or login details nearby');
INSERT INTO "risk_factors" VALUES(16,2,'File context',14,20,'Source code');
INSERT INTO "risk_factors" VALUES(16,3,'Exposure context',5,15,'stored as readable text');
INSERT INTO "risk_factors" VALUES(16,4,'Additional evidence',7,10,'connection or login details nearby; recognised credential format');
INSERT INTO "risk_factors" VALUES(17,0,'Credential type and potential impact',27,30,'Database password');
INSERT INTO "risk_factors" VALUES(17,1,'Detection confidence',16,25,'65% confident: variable name suggests a credential; connection or login details nearby');
INSERT INTO "risk_factors" VALUES(17,2,'File context',14,20,'Source code');
INSERT INTO "risk_factors" VALUES(17,3,'Exposure context',10,15,'stored as readable text; found in 2 places');
INSERT INTO "risk_factors" VALUES(17,4,'Additional evidence',4,10,'connection or login details nearby');
INSERT INTO "risk_factors" VALUES(18,0,'Credential type and potential impact',30,30,'Private key');
INSERT INTO "risk_factors" VALUES(18,1,'Detection confidence',24,25,'95% confident: matches a known credential format');
INSERT INTO "risk_factors" VALUES(18,2,'File context',8,20,'Plain text file');
INSERT INTO "risk_factors" VALUES(18,3,'Exposure context',5,15,'stored as readable text');
INSERT INTO "risk_factors" VALUES(18,4,'Additional evidence',3,10,'recognised credential format');
INSERT INTO "risk_factors" VALUES(19,0,'Credential type and potential impact',27,30,'JWT signing secret');
INSERT INTO "risk_factors" VALUES(19,1,'Detection confidence',16,25,'65% confident: variable name suggests a credential; connection or login details nearby');
INSERT INTO "risk_factors" VALUES(19,2,'File context',16,20,'Configuration file');
INSERT INTO "risk_factors" VALUES(19,3,'Exposure context',5,15,'stored as readable text');
INSERT INTO "risk_factors" VALUES(19,4,'Additional evidence',4,10,'connection or login details nearby');
INSERT INTO "risk_factors" VALUES(20,0,'Credential type and potential impact',22,30,'Password');
INSERT INTO "risk_factors" VALUES(20,1,'Detection confidence',16,25,'65% confident: variable name suggests a credential; connection or login details nearby');
INSERT INTO "risk_factors" VALUES(20,2,'File context',16,20,'Configuration file');
INSERT INTO "risk_factors" VALUES(20,3,'Exposure context',5,15,'stored as readable text');
INSERT INTO "risk_factors" VALUES(20,4,'Additional evidence',4,10,'connection or login details nearby');
INSERT INTO "risk_factors" VALUES(21,0,'Credential type and potential impact',22,30,'Password');
INSERT INTO "risk_factors" VALUES(21,1,'Detection confidence',15,25,'60% confident: variable name suggests a credential');
INSERT INTO "risk_factors" VALUES(21,2,'File context',16,20,'Configuration file');
INSERT INTO "risk_factors" VALUES(21,3,'Exposure context',5,15,'stored as readable text');
INSERT INTO "risk_factors" VALUES(21,4,'Additional evidence',0,10,'none');
INSERT INTO "risk_factors" VALUES(22,0,'Credential type and potential impact',22,30,'Password');
INSERT INTO "risk_factors" VALUES(22,1,'Detection confidence',5,25,'20% confident: variable name suggests a credential; connection or login details nearby; value resembles a default or test value; test or example file');
INSERT INTO "risk_factors" VALUES(22,2,'File context',5,20,'Test or example file');
INSERT INTO "risk_factors" VALUES(22,3,'Exposure context',5,15,'stored as readable text');
INSERT INTO "risk_factors" VALUES(22,4,'Additional evidence',4,10,'connection or login details nearby');
INSERT INTO "risk_factors" VALUES(23,0,'Credential type and potential impact',5,30,'Suspicious high-entropy string');
INSERT INTO "risk_factors" VALUES(23,1,'Detection confidence',9,25,'35% confident: looks random, but nothing else identifies it; connection or login details nearby');
INSERT INTO "risk_factors" VALUES(23,2,'File context',14,20,'Source code');
INSERT INTO "risk_factors" VALUES(23,3,'Exposure context',5,15,'stored as readable text');
INSERT INTO "risk_factors" VALUES(23,4,'Additional evidence',4,10,'connection or login details nearby');
INSERT INTO "risk_factors" VALUES(24,0,'Credential type and potential impact',24,30,'API key');
INSERT INTO "risk_factors" VALUES(24,1,'Detection confidence',24,25,'95% confident: matches a known credential format; connection or login details nearby');
INSERT INTO "risk_factors" VALUES(24,2,'File context',20,20,'Production file');
INSERT INTO "risk_factors" VALUES(24,3,'Exposure context',5,15,'stored as readable text');
INSERT INTO "risk_factors" VALUES(24,4,'Additional evidence',10,10,'connection or login details nearby; recognised credential format; value looks randomly generated');
INSERT INTO "risk_factors" VALUES(25,0,'Credential type and potential impact',30,30,'Cloud access key');
INSERT INTO "risk_factors" VALUES(25,1,'Detection confidence',24,25,'95% confident: matches a known credential format; connection or login details nearby');
INSERT INTO "risk_factors" VALUES(25,2,'File context',14,20,'Source code');
INSERT INTO "risk_factors" VALUES(25,3,'Exposure context',5,15,'stored as readable text');
INSERT INTO "risk_factors" VALUES(25,4,'Additional evidence',7,10,'connection or login details nearby; recognised credential format');
INSERT INTO "risk_factors" VALUES(26,0,'Credential type and potential impact',27,30,'Database password');
INSERT INTO "risk_factors" VALUES(26,1,'Detection confidence',16,25,'65% confident: variable name suggests a credential; connection or login details nearby');
INSERT INTO "risk_factors" VALUES(26,2,'File context',20,20,'Production file');
INSERT INTO "risk_factors" VALUES(26,3,'Exposure context',10,15,'stored as readable text; found in 2 places');
INSERT INTO "risk_factors" VALUES(26,4,'Additional evidence',4,10,'connection or login details nearby');
INSERT INTO "risk_factors" VALUES(27,0,'Credential type and potential impact',24,30,'API key');
INSERT INTO "risk_factors" VALUES(27,1,'Detection confidence',24,25,'95% confident: matches a known credential format; connection or login details nearby');
INSERT INTO "risk_factors" VALUES(27,2,'File context',14,20,'Source code');
INSERT INTO "risk_factors" VALUES(27,3,'Exposure context',5,15,'stored as readable text');
INSERT INTO "risk_factors" VALUES(27,4,'Additional evidence',10,10,'connection or login details nearby; recognised credential format; value looks randomly generated');
INSERT INTO "risk_factors" VALUES(28,0,'Credential type and potential impact',27,30,'Database password');
INSERT INTO "risk_factors" VALUES(28,1,'Detection confidence',23,25,'90% confident: matches a known credential format; connection or login details nearby');
INSERT INTO "risk_factors" VALUES(28,2,'File context',14,20,'Source code');
INSERT INTO "risk_factors" VALUES(28,3,'Exposure context',5,15,'stored as readable text');
INSERT INTO "risk_factors" VALUES(28,4,'Additional evidence',7,10,'connection or login details nearby; recognised credential format');
INSERT INTO "risk_factors" VALUES(29,0,'Credential type and potential impact',27,30,'Database password');
INSERT INTO "risk_factors" VALUES(29,1,'Detection confidence',16,25,'65% confident: variable name suggests a credential; connection or login details nearby');
INSERT INTO "risk_factors" VALUES(29,2,'File context',14,20,'Source code');
INSERT INTO "risk_factors" VALUES(29,3,'Exposure context',10,15,'stored as readable text; found in 2 places');
INSERT INTO "risk_factors" VALUES(29,4,'Additional evidence',4,10,'connection or login details nearby');
INSERT INTO "risk_factors" VALUES(30,0,'Credential type and potential impact',30,30,'Private key');
INSERT INTO "risk_factors" VALUES(30,1,'Detection confidence',24,25,'95% confident: matches a known credential format');
INSERT INTO "risk_factors" VALUES(30,2,'File context',8,20,'Plain text file');
INSERT INTO "risk_factors" VALUES(30,3,'Exposure context',5,15,'stored as readable text');
INSERT INTO "risk_factors" VALUES(30,4,'Additional evidence',3,10,'recognised credential format');
INSERT INTO "risk_factors" VALUES(31,0,'Credential type and potential impact',27,30,'JWT signing secret');
INSERT INTO "risk_factors" VALUES(31,1,'Detection confidence',16,25,'65% confident: variable name suggests a credential; connection or login details nearby');
INSERT INTO "risk_factors" VALUES(31,2,'File context',16,20,'Configuration file');
INSERT INTO "risk_factors" VALUES(31,3,'Exposure context',5,15,'stored as readable text');
INSERT INTO "risk_factors" VALUES(31,4,'Additional evidence',4,10,'connection or login details nearby');
INSERT INTO "risk_factors" VALUES(32,0,'Credential type and potential impact',22,30,'Password');
INSERT INTO "risk_factors" VALUES(32,1,'Detection confidence',16,25,'65% confident: variable name suggests a credential; connection or login details nearby');
INSERT INTO "risk_factors" VALUES(32,2,'File context',16,20,'Configuration file');
INSERT INTO "risk_factors" VALUES(32,3,'Exposure context',5,15,'stored as readable text');
INSERT INTO "risk_factors" VALUES(32,4,'Additional evidence',4,10,'connection or login details nearby');
INSERT INTO "risk_factors" VALUES(33,0,'Credential type and potential impact',22,30,'Password');
INSERT INTO "risk_factors" VALUES(33,1,'Detection confidence',5,25,'20% confident: variable name suggests a credential; connection or login details nearby; value resembles a default or test value; test or example file');
INSERT INTO "risk_factors" VALUES(33,2,'File context',5,20,'Test or example file');
INSERT INTO "risk_factors" VALUES(33,3,'Exposure context',5,15,'stored as readable text');
INSERT INTO "risk_factors" VALUES(33,4,'Additional evidence',4,10,'connection or login details nearby');
INSERT INTO "risk_factors" VALUES(34,0,'Credential type and potential impact',5,30,'Suspicious high-entropy string');
INSERT INTO "risk_factors" VALUES(34,1,'Detection confidence',9,25,'35% confident: looks random, but nothing else identifies it; connection or login details nearby');
INSERT INTO "risk_factors" VALUES(34,2,'File context',14,20,'Source code');
INSERT INTO "risk_factors" VALUES(34,3,'Exposure context',5,15,'stored as readable text');
INSERT INTO "risk_factors" VALUES(34,4,'Additional evidence',4,10,'connection or login details nearby');
CREATE TABLE scans (
    id                 INTEGER PRIMARY KEY,
    project_id         INTEGER NOT NULL REFERENCES projects (id) ON DELETE CASCADE,
    started_at         INTEGER NOT NULL,
    finished_at        INTEGER NOT NULL CHECK (finished_at >= started_at),
    files_scanned      INTEGER NOT NULL CHECK (files_scanned >= 0),
    files_skipped      INTEGER NOT NULL CHECK (files_skipped >= 0),
    bytes_scanned      INTEGER NOT NULL CHECK (bytes_scanned >= 0),
    ignored_candidates INTEGER NOT NULL CHECK (ignored_candidates >= 0)
, status TEXT NOT NULL DEFAULT 'COMPLETED'
    CHECK (status IN ('COMPLETED', 'CANCELLED', 'FAILED')));
INSERT INTO "scans" VALUES(1,1,1798625186813,1798625187871,8,2,1670,2,'COMPLETED');
INSERT INTO "scans" VALUES(2,1,1798625188316,1798625188972,9,2,1695,2,'COMPLETED');
INSERT INTO "scans" VALUES(3,1,1798625189105,1798625189390,8,2,1670,2,'COMPLETED');
CREATE INDEX idx_scans_project ON scans (project_id, finished_at);
CREATE INDEX idx_scans_finished ON scans (finished_at);
CREATE INDEX idx_findings_scan ON findings (scan_id);
CREATE INDEX idx_findings_fingerprint ON findings (fingerprint);
CREATE INDEX idx_audit_logs_project ON audit_logs (project_id);
COMMIT;
