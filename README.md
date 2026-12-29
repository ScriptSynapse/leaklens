# LEAKLENS

**Credential Exposure Detection & Risk Intelligence Platform**

A Java-based credential exposure detection and risk intelligence platform that scans local codebases for leaked secrets, analyses contextual risk, tracks exposure history, and provides actionable remediation guidance.

> **Status: in development.** Phases 1 and 2 are in place. File discovery works and is tested, but it is not connected to the window yet. Secret detection is not implemented yet.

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
- [ ] Phase 3: Detection engine
- [ ] Phase 4: Database
- [ ] Phase 5: JavaFX interface
- [ ] Phase 6: Advanced functionality
- [ ] Phase 7: Testing and polish
- [ ] Phase 8: Final delivery

## License

[MIT](LICENSE)
