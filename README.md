# LEAKLENS

**Credential Exposure Detection & Risk Intelligence Platform**

A Java-based credential exposure detection and risk intelligence platform that scans local codebases for leaked secrets, analyses contextual risk, tracks exposure history, and provides actionable remediation guidance.

> **Status: in development.** Phases 1 to 7 are in place: every planned feature works and has been tested. Screenshots and the final documentation are still to come.

## Technology

| Technology | Purpose |
|---|---|
| Java 21 | Core language |
| JavaFX 21 | Desktop interface, styled with CSS |
| SQLite and JDBC | Local database |
| Apache PDFBox | PDF reports |
| Maven | Build management |
| JUnit 5 | Testing |

## Requirements

- Windows 11
- JDK 21, with `JAVA_HOME` pointing to it
- Maven 3.9 or later, on `PATH`

Check both with `mvn -version`. It should report Java 21. The build stops with an explanation if a different Java version is active.

## Run

```powershell
mvn javafx:run
```

In VS Code, open the project folder and start the **Run LEAKLENS** configuration with `F5`.

## Screens

| Screen | Purpose |
|---|---|
| Dashboard | The latest scan of every project: totals, open risks by severity, the trend of the last scanned project, and recent scans |
| New Scan | Choose a folder, follow or cancel the scan, and see what was found and what was skipped |
| Findings | Filter and search findings, see why each one was reported and how to fix it, and save a status and note |
| Remediation | Follow each exposure through all scans until it is dealt with |
| Scan History | Open, compare, report or delete the latest 200 scans |
| Compare Scans | See what changed between two scans of a project |
| Reports | Save a scan as a PDF or CSV file |
| Settings | Choose file types, skipped folders, the largest file size and the report folder |

The dashboard counts a finding as "to fix" while its status is Open or Under Review.

## Test

```powershell
mvn test
```

This takes one to two minutes. No windows open, because the interface is tested in memory.

| Tests | Check |
|---|---|
| Unit tests | Detection rules, context, scoring, fingerprints, settings, comparison and remediation advice |
| Integration tests | `WorkflowTest` follows a project through scanning, saving, fixing, rescanning, comparing and reporting, then searches every written file for secrets |
| Synthetic projects | `SyntheticProjectsTest` checks exactly what is found in two invented projects |
| Error handling | Locked and deleted files, a damaged or busy database, a damaged key or settings file, and cancelled scans |
| Interface tests | `MainViewTest` uses every screen, and checks that text fits in the smallest window |
| Performance | `PerformanceTest` fails if a large scan or a long history becomes much slower |

To test one class:

```powershell
mvn test "-Dtest=WorkflowTest"
```

### Sample projects

To try LEAKLENS without a project of your own, scan [`src/test/resources/projects/online-shop`](src/test/resources/projects). It should show 6 findings. The tests find 11, because they first fill in credentials that are not stored in this repository.

The project `secure-service`, next to it, handles credentials correctly and should show none.

### Speed

Detection was measured on the source code of Java itself: 8,616 files, 137 MB, using one processor core. It took about 9 seconds. A scan uses up to four cores, but also has to find and read the files.

## File discovery

Discovery searches one selected folder and its subfolders.

- **Included types:** `.java`, `.py`, `.js`, `.ts`, `.json`, `.xml`, `.yaml`, `.yml`, `.properties`, `.env`, `.config` and `.txt`. Variants such as `.env.local` count as `.env`.
- **Skipped folders:** `.git`, `.svn`, `.hg`, `node_modules`, `target`, `build`, `dist`, `.gradle`, `.venv`, `venv` and `__pycache__`.
- **Skipped files:** other file types, files over 5 MB, binary files and unreadable files.
- **Links:** symbolic links and Windows junctions are reported but never followed, so a scan cannot leave the selected folder.

Every skipped file or folder is recorded with a reason, so gaps in coverage are visible.

## Detection

| Rule | Finds |
|---|---|
| Known formats | AWS, Google, Stripe, GitHub, GitLab and Slack keys, bearer tokens, and passwords in connection strings |
| JWT | JSON Web Tokens with a valid header |
| Private key | PEM keys that contain key material |
| Named value | Values assigned to names such as `DB_PASSWORD` or `jwt.secret` |
| High entropy | Random-looking values that no other rule identifies |

The patterns and names are in [`patterns.properties`](src/main/resources/detection/patterns.properties).

Context then raises or lowers the confidence of each match. References such as `${DB_PASSWORD}`, placeholders such as `your-api-key`, checksums and ordinary sentences are dismissed and counted separately.

### Risk score

| Factor | Maximum | Based on |
|---|---:|---|
| Credential type and potential impact | 30 | Damage the credential could allow |
| Detection confidence | 25 | Rule, value and surroundings |
| File context | 20 | Production, configuration, source or test file |
| Exposure context | 15 | Use of Git, and the same secret in several places |
| Additional evidence | 10 | Nearby connection details, known format, randomness |

Scores are estimates. LEAKLENS never tests whether a credential works.

### Protecting detected secrets

Detected values exist only briefly in memory. Findings keep an HMAC-SHA256 fingerprint instead, made with a random key stored on this computer.

### Known limits

- Unnamed hexadecimal values are not reported, because they are usually checksums.
- Passphrases made only of words and spaces are treated as ordinary text.
- Values built from several joined strings are not reassembled, except private keys.
- Algorithm names that look random can still be reported, normally as Low.

## Scan history

Completed scans are saved in a SQLite database in the `.leaklens` folder of the user's home folder. Nothing is written inside scanned projects.

| Table | Contents |
|---|---|
| `projects` | Scanned folders, each stored once |
| `scans` | When each scan ran and how much it covered |
| `findings` | What each scan found: type, file, line, score and fingerprint |
| `risk_factors` | The factors that explain each score |
| `remediations` | The user's status and note for a finding |
| `audit_logs` | Saved scans, changed findings and deletions |

- A scan is saved completely or not at all.
- A status or note belongs to the same secret in the same file, so it still applies in later scans of that project.
- Detected values are never stored. The database also rejects any fingerprint that is not 64 hexadecimal characters.
- A note is refused if it contains the finding's own secret or a value with a known credential format. Other passwords cannot be recognised, so do not paste credentials into notes.

The tables are defined in [`schema.sql`](src/main/resources/database/schema.sql).

## Comparing scans

Two findings match if they have the same secret in the same file. Line numbers are ignored, so moving code does not create new findings.

| Change | Meaning |
|---|---|
| New | Not found in any earlier scan |
| Recurring | Missing from the earlier scan, but found by one before it |
| Unchanged | Found in both scans |
| No longer detected | Found only in the earlier scan |

"No longer detected" does not mean safe. The file may have been skipped, for example after a change in the settings, and an exposed credential still has to be replaced.

The Remediation screen points out two cases: secrets that a scan found again after they were marked as Resolved, and secrets that are gone but still have an open status.

## Reports

Both formats contain the project details, scan date, files scanned, findings by severity, resolution figures, changes since the previous scan, every finding with its score, and the recommended steps.

- Detected values are never included, because LEAKLENS does not store them.
- Your notes are left out unless you choose to include them.
- Reports do contain the project's folder path, which can include your Windows user name.
- In CSV files, text that a spreadsheet could run as a formula is made harmless.

## Settings

Settings are saved in `settings.properties` in the `.leaklens` folder and apply to new scans. If the file is damaged, LEAKLENS uses the default settings and says so on the Settings screen.

## Project structure

```text
src/main/java/com/leaklens/
  Main.java          Entry point
  LeakLensApp.java   Creates the JavaFX window
  model/             Data types shared by every layer
  exception/         Failures that can be explained to the user
  config/            Settings
  scanner/           File discovery
  detection/         Secret detection rules
  analysis/          Context analysis and risk scoring
  remediation/       Remediation advice
  database/          SQLite access through JDBC
  reports/           CSV and PDF export
  service/           Coordinates the other layers
  controller/        JavaFX controllers
  util/              Shared helpers
src/main/resources/  FXML views, CSS and icons
src/test/java/       JUnit tests
src/test/resources/  Synthetic projects for tests and demonstrations
reports/             A place for your own exported reports (contents not committed)
```

## Progress

- [x] Phase 1: Environment setup
- [x] Phase 2: Java foundation
- [x] Phase 3: Detection engine
- [x] Phase 4: Database
- [x] Phase 5: JavaFX interface
- [x] Phase 6: Advanced functionality
- [x] Phase 7: Testing and polish
- [ ] Phase 8: Final delivery

## License

[MIT](LICENSE)
