# LEAKLENS

**Credential Exposure Detection & Risk Intelligence Platform**

A Java-based credential exposure detection and risk intelligence platform that scans local codebases for leaked secrets, analyses contextual risk, tracks exposure history, and provides actionable remediation guidance.

> **Status: in development.** Phases 1 to 3 are in place. The scanning engine finds, scores and fingerprints potential credentials and is tested, but it is not connected to the window yet.

## Technology

| Technology | Purpose |
|---|---|
| Java 21 | Core language |
| JavaFX 21 | Desktop interface, styled with CSS |
| SQLite and JDBC | Local database |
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

## Test

```powershell
mvn test
```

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

## Project structure

```text
src/main/java/com/leaklens/
  Main.java          Entry point
  LeakLensApp.java   Creates the JavaFX window
  model/             Data types shared by every layer
  exception/         Failures that can be explained to the user
  scanner/           File discovery
  detection/         Secret detection rules
  analysis/          Context analysis and risk scoring
  remediation/       Remediation advice and tracking
  database/          SQLite access through JDBC
  reports/           CSV and PDF export
  service/           Coordinates the other layers
  controller/        JavaFX controllers
  util/              Shared helpers
src/main/resources/  FXML views, CSS and icons
src/test/java/       JUnit tests
reports/             Default folder for exported reports (contents not committed)
```

Packages for later phases currently contain only a description of their purpose.

## Progress

- [x] Phase 1: Environment setup
- [x] Phase 2: Java foundation
- [x] Phase 3: Detection engine
- [ ] Phase 4: Database
- [ ] Phase 5: JavaFX interface
- [ ] Phase 6: Advanced functionality
- [ ] Phase 7: Testing and polish
- [ ] Phase 8: Final delivery

## License

[MIT](LICENSE)
