# LEAKLENS technical documentation

This document explains how LEAKLENS is built and why. To install and use it, see the [installation guide](INSTALLATION.md) and the [user guide](USER_GUIDE.md). To present it, use the [demonstration script](DEMO_SCRIPT.md).

1. [Overview](#1-overview)
2. [Architecture](#2-architecture)
3. [How a scan works](#3-how-a-scan-works)
4. [Detection](#4-detection)
5. [Context and risk](#5-context-and-risk)
6. [Database](#6-database)
7. [History and remediation](#7-history-and-remediation)
8. [Reports](#8-reports)
9. [User interface and threads](#9-user-interface-and-threads)
10. [Error handling](#10-error-handling)
11. [Security](#11-security)
12. [Java concepts](#12-java-concepts)
13. [Testing](#13-testing)
14. [Packaging](#14-packaging)
15. [Design decisions](#15-design-decisions)
16. [Limits](#16-limits)
17. [Git history](#17-git-history)

## 1. Overview

Developers often leave passwords, API keys and private keys in source code and configuration files. LEAKLENS scans a folder that the user selects, reports likely credentials, explains how risky each one is, and follows them until they are dealt with.

Searching for secrets is not a new idea. LEAKLENS combines it with context analysis, scores that can be explained, history across scans, and remediation, in one application that works entirely on the user's computer.

## 2. Architecture

The application has layers. Each layer only uses the layers below it, so the detection code, for example, knows nothing about the database or the window.

```mermaid
flowchart TD
    UI["controller + FXML + CSS<br/>JavaFX screens"] --> S["service<br/>coordinates the work"]
    S --> R["reports<br/>PDF and CSV"]
    S --> DB["database<br/>JDBC and SQLite"]
    S --> A["analysis<br/>context, risk, fingerprints, comparison"]
    S --> F["forensics<br/>exposure timelines"]
    F --> G["git<br/>reads history safely"]
    F --> A
    G --> M
    S --> C["config<br/>settings"]
    A --> D["detection<br/>rules"]
    D --> SC["scanner<br/>finds and reads files"]
    C --> SC
    R --> RE["remediation<br/>advice"]
    SC --> M["model, exception, util<br/>shared by every layer"]
    RE --> M
    DB --> M
```

| Package | Main classes |
|---|---|
| `controller` | `MainController`, one controller for each screen, `ForensicsContext`, `Background`, `ScanTask`, `InvestigationTask` |
| `service` | `ApplicationServices`, `ScanRunner`, `ScanService`, `HistoryService`, `ExposureTimelineService`, `SecretLineageService`, `BlastRadiusService`, `RemediationVerificationService`, `ExposureCaseService`, `ReportService`, `NoteGuard`, `DataFolder` |
| `project` | `ProjectCheck`, `CheckReport`: a check without the scan history |
| `output` | `OutputFormat` with one class each for text, JSON and SARIF |
| `cli` | `LeakLensCli`, `CommandLine`, `ScanCommand`, `ExitCode`: the [command line](COMMAND_LINE.md) |
| `scanner` | `FileDiscoveryEngine`, `FileRule`, `SourceReader`, `DirectoryValidator` |
| `detection` | `DetectionEngine`, `DetectionRule` and its subclasses, `PatternCatalog`, `Entropy`, `CredentialMask` |
| `git` | `GitProgram`, `GitRepository`, `GitCommands`, `GitHistoryReader` |
| `forensics` | `HistoryInvestigator`, `HistoryScanner`, `TimelineBuilder` |
| `analysis` | `SourceAnalyzer`, `ContextAnalyzer`, `RiskCalculator`, `Fingerprinter`, `ScanComparator` |
| `database` | `Database`, `SchemaManager`, `AbstractDao` and seven DAOs |
| `reports` | `ReportWriter`, `PdfReportWriter`, `CsvReportWriter`, `CaseReportWriter` and its two writers |
| `remediation` | `RemediationAdvisor` |
| `config` | `Settings`, `SettingsStore`, `Theme`, `WindowStateStore`, `AppInfo` |

[`ApplicationServices`](../src/main/java/com/leaklens/service/ApplicationServices.java) creates the services and connects them. The controllers receive it and never run SQL themselves.

## 3. How a scan works

```mermaid
sequenceDiagram
    participant U as New Scan screen
    participant T as ScanTask
    participant X as ScanRunner
    participant S as ScanService
    participant W as Worker threads (up to 4)
    participant H as HistoryService
    U->>T: start with the chosen folder
    T->>X: run(folder)
    X->>S: scan(folder)
    S->>S: find files and record skipped ones
    S->>W: one job for each file
    W->>W: read, detect, check context
    W-->>S: fingerprints and masked previews, never raw values
    S->>S: count repeated secrets and score findings
    S-->>X: ScanResult
    X->>H: save in one transaction
    X-->>U: saved scan and changes since the previous one
```

- **Repeatable:** results are collected in file order, so scanning the same files twice gives the same report.
- **Cancellable:** cancelling interrupts the thread. Discovery and analysis both check for this, and a cancelled scan saves no findings. `ScanRunner` only records that it was cancelled, or that it failed.
- **Short-lived secrets:** a worker replaces each raw value with its fingerprint and a masked preview before it returns its result.

### Which files are scanned

- **Included types:** `.java`, `.py`, `.js`, `.ts`, `.json`, `.xml`, `.yaml`, `.yml`, `.properties`, `.env`, `.config` and `.txt`. Variants such as `.env.local` count as `.env`.
- **Skipped folders:** `.git`, `.svn`, `.hg`, `node_modules`, `target`, `build`, `dist`, `.gradle`, `.venv`, `venv` and `__pycache__`.
- **Skipped files:** other file types, files over 5 MB, binary files and unreadable files.
- **Order:** files are sorted by their names, because each file system lists a folder differently.
- **Limits:** a scan lists 2,000 findings for each file and 100,000 in total. A file with more is listed as skipped, so the scan is incomplete.
- **Links:** symbolic links and Windows junctions are reported but never followed, so a scan cannot leave the selected folder.

`ScanOptions.forDevelopers()` is a longer list with other languages, scripts and key files. Only `ProjectCheck` uses it, so new scans of the desktop application can still be compared with earlier ones.

Every skipped file or folder is recorded with a reason. The types, folders and size limit can be changed on the Settings screen. They are saved in `settings.properties` in the data folder.

### A check without the scan history

`ProjectCheck` runs the same scan with a random key that only exists in memory, and saves nothing. Its `CheckReport` contains the `Coverage`: a file that is unreadable or too large leaves a gap, and a check with a gap, or without any file, is never clean.

Each finding of a new scan has a `FindingPlace` with the rule, the column and an identifier such as `LL-3A9C21F04B7D`. The identifier is made from the rule, file, name and position among equals, and never from the credential. The scan history does not keep it yet.

`ConfigReader` turns `.leaklens.yml` into a `ProjectConfig`. `StrictYaml` only accepts the expected values, never creates objects and never quotes the file. `ProjectCheck` applies suppressions and the baseline after the scan, and a `ConfigEffect` in the report counts what they removed. `CustomRule` uses RE2/J with a time limit, and `DetectionEngine` makes sure that such a rule never hides a built-in match.

`CleanFiles` makes a scan incremental. It recognises a file by an HMAC of its contents, its type, the rules of the project and the hash of the program itself, so nothing has to be reset after an update. It only contains files without any match, and all others are analysed again. That is why nothing about a finding has to be stored. `CleanFileStore` keeps it for the command line, outside the project.

`StagedCheck` does the same for `--staged`. `StagedChanges` copies Git's list of staged files into the empty repository of `GitCommands` and compares it with the last commit there. Earlier versions are only read for files with a finding, and a finding is removed if the earlier version has the same fingerprint.

`CommandLine` runs one command and returns an `ExitCode`. `LeakLensCli` starts it and handles Ctrl+C: Java then runs a second thread, which interrupts the scan, waits until it has stopped and ends the program with code 4. `PathExclusions` compares patterns without regular expressions, so no pattern can take very long.

## 4. Detection

```mermaid
classDiagram
    class DetectionRule {
        <<abstract>>
        +id() String
        +detect(SourceText) List~Candidate~
    }
    class AssignmentRule {
        <<abstract>>
        #examine(SourceText, List~Assignment~) List~Candidate~
    }
    DetectionRule <|-- PatternRule
    DetectionRule <|-- PrivateKeyRule
    DetectionRule <|-- AssignmentRule
    PatternRule <|-- JwtRule
    AssignmentRule <|-- NamedValueRule
    AssignmentRule <|-- HighEntropyRule
    DetectionEngine o-- DetectionRule
```

| Rule | How it decides |
|---|---|
| `PatternRule` | A regular expression for a published format, such as `AKIA` plus 16 characters |
| `JwtRule` | A pattern, and the first part must decode to a JWT header |
| `PrivateKeyRule` | A PEM header followed by real key material |
| `NamedValueRule` | The name a value is assigned to, such as `DB_PASSWORD`, including parent keys in YAML |
| `HighEntropyRule` | How random a value looks |

The patterns are in [`patterns.properties`](../src/main/resources/detection/patterns.properties), so a new format can be added without changing Java code. If several rules match the same text, only the match with the highest confidence is kept.

**Entropy** is the average number of bits needed for each character: `H = -Σ p · log2(p)`, where `p` is the share of each character. The text `aaaa` scores 0. Mixed text must reach 3.8, contain digits and both upper and lower case letters, and switch often between kinds of character. That last check rejects long technical names made of words.

**Speed:** regular expressions are slow when they are tried at every position. `AssignmentParser` therefore only tries its most used patterns in lines where a quote follows `=`, `:`, `>` or an opening bracket. Each format therefore lists text that every match contains, and files without that text are skipped. Named values are found once for each file and shared by both rules that need them. Together, these changes reduced detection from 42 to 9 seconds for 137 MB of Java source code (8,616 files), measured on one processor core. A scan uses up to four cores, but also has to find and read the files.

## 5. Context and risk

[`ContextAnalyzer`](../src/main/java/com/leaklens/analysis/ContextAnalyzer.java) first dismisses values that are clearly harmless: references such as `${DB_PASSWORD}`, placeholders, checksums and ordinary sentences. It then adjusts the confidence of the rest.

| Evidence | Change in confidence |
|---|---:|
| A named value also looks random | +20 |
| Connection or login details nearby | +5 |
| Resembles a test value, such as `test1234` | -30 |
| Repeats its own name | -30 |
| In a test or example file | -15 |

[`RiskCalculator`](../src/main/java/com/leaklens/analysis/RiskCalculator.java) adds five factors. Every factor is stored and shown with its explanation.

| Factor | Maximum | How points are given |
|---|---:|---|
| Credential type and potential impact | 30 | From 30 for a private key to 5 for an unidentified random value |
| Detection confidence | 25 | Confidence × 25 ÷ 100 |
| File context | 20 | Production or environment file 20, configuration 16, source code 14, text 8, test 5 |
| Exposure context | 15 | Readable text 5, project uses Git 5, same secret in several places 5 |
| Additional evidence | 10 | Connection details nearby 4, known format 3, looks random 3 |

| Severity | Score |
|---|---|
| Critical | 80 to 100 |
| High | 60 to 79 |
| Medium | 40 to 59 |
| Low | 20 to 39 |
| Informational | 0 to 19 |

**Example:** the database password in the sample project's `.env.production` file scores 77, which is High.

| Factor | Points | Reason |
|---|---:|---|
| Type | 27 | Database password |
| Confidence | 16 | 65% confident |
| File | 20 | Production file |
| Exposure | 10 | Readable text, found in 2 places |
| Evidence | 4 | Connection details nearby |

Scores are estimates. LEAKLENS never tests whether a credential works.

## 6. Database

SQLite stores everything in one file, `leaklens.db`, in the data folder `%LOCALAPPDATA%\LEAKLENS`.

```mermaid
erDiagram
    projects ||--o{ scans : has
    scans ||--o{ findings : contains
    findings ||--o{ risk_factors : "is explained by"
    projects ||--o{ remediations : has
    projects |o--o{ audit_logs : "is mentioned in"
    projects {
        INTEGER id PK
        TEXT name
        TEXT root_directory UK
        INTEGER created_at
    }
    scans {
        INTEGER id PK
        INTEGER project_id FK
        TEXT status
        INTEGER started_at
        INTEGER finished_at
        INTEGER files_scanned
        INTEGER files_skipped
        INTEGER bytes_scanned
        INTEGER ignored_candidates
    }
    findings {
        INTEGER id PK
        INTEGER scan_id FK
        TEXT credential_type
        TEXT relative_path
        INTEGER line_number
        INTEGER confidence
        TEXT masked_preview
        INTEGER risk_score
        TEXT fingerprint
    }
    risk_factors {
        INTEGER finding_id PK, FK
        INTEGER position PK
        TEXT name
        INTEGER points
        INTEGER maximum
        TEXT explanation
    }
    remediations {
        INTEGER id PK
        INTEGER project_id FK
        TEXT fingerprint
        TEXT relative_path
        TEXT status
        TEXT note
        INTEGER updated_at
    }
    audit_logs {
        INTEGER id PK
        INTEGER project_id FK
        TEXT action
        TEXT detail
        INTEGER created_at
    }
```

**Creating the database.** No setup is needed. On the first start, [`SchemaManager`](../src/main/java/com/leaklens/database/SchemaManager.java) runs [`schema.sql`](../src/main/resources/database/schema.sql) in one transaction, followed by the scripts [`upgrade-2.sql`](../src/main/resources/database/upgrade-2.sql), [`upgrade-3.sql`](../src/main/resources/database/upgrade-3.sql), [`upgrade-4.sql`](../src/main/resources/database/upgrade-4.sql) and [`upgrade-5.sql`](../src/main/resources/database/upgrade-5.sql), and saves the schema version inside the file. A database made by a newer version is refused and left unchanged.

**Upgrading.** The saved version shows which scripts still have to run. An older database is first copied to a file such as `leaklens-backup-v1.db`, named after its version. All missing scripts then run in one transaction, so a failed upgrade changes nothing. If the backup fails, there is no upgrade. New databases run the same scripts, so both always have the same tables.

**The key belongs to the history.** `key_check` holds the fingerprint of a fixed text, made with the same key as all others. If `fingerprint.key` is missing, damaged or belongs to another history, LEAKLENS stops with `HistoryUnusableException`. It must not continue with a new key: nothing would be recognised, and a credential that is still in a project would be recorded as absent. A new key is only created while nothing was saved with it.

**Damage.** `PRAGMA quick_check` runs at every start, before an upgrade could copy the damage into the backup. It takes about a second for a history of 128 MB. The user can put back a backup or start a new history. The old files are then moved to a folder `set-aside-<time>`, and nothing is deleted.

**Data from version 1.** Version 1 used `.leaklens` in the user folder. [`DataFolder`](../src/main/java/com/leaklens/service/DataFolder.java) copies the key, the settings and then the database, once. The old folder is opened for reading only. The database is copied last, so an interrupted copy starts again the next time.

**Unfinished scans.** A cancelled or failed scan has a row in `scans` but no findings. It is left out of every list, comparison and count of completed scans, where it would look like a clean project. Only `HistoryService.findScanLog` includes it, for the Scan History screen. There it can be deleted, but not opened, compared or reported.

**Access.** Each table has a DAO, except `risk_factors`, which `FindingDao` handles together with findings, and the tables for Git history, which all belong to `InvestigationDao`. `CaseDao` handles cases and their events. Values are always passed as parameters of prepared statements. A plain `Statement` is only used for the fixed text that creates the tables.

**Transactions.** `Database.inTransaction` saves all changes or none. If another program is writing, it waits up to five seconds.

**Constraints.** Foreign keys delete a project's scans and findings with it. `CHECK` constraints limit scores to 0 to 100 and only accept fingerprints of 64 hexadecimal characters, so the database itself would refuse a raw secret there. A masked preview must end in eight dots.

`remediations` belongs to a project and not to a scan. A decision therefore still applies when a later scan finds the same secret in the same file.

`audit_logs` records saved and stopped scans, saved investigations, decisions, steps in cases, deletions and exported reports. The Remediation screen lists the decisions under **Activity**. Any SQLite viewer can show the rest.

## 7. History and remediation

Two findings are the same if they have the same fingerprint and the same file. The line number is ignored, so moving code does not create new findings.

| Change | Earlier scan | Later scan | Found before the earlier scan |
|---|---|---|---|
| New | No | Yes | No |
| Recurring | No | Yes | Yes |
| Unchanged | Yes | Yes | Not relevant |
| No longer detected | Yes | No | Not relevant |

"No longer detected" does not mean safe. The file may have been skipped, for example after a change in the settings, and an exposed credential still has to be replaced.

The Remediation screen looks at all scans together. It points out secrets that were found again after they were marked as Resolved, and secrets that disappeared while their status was still open.

**Finding ID.** The short ID, such as `20A8DAB9`, is the start of a SHA-256 hash of the keyed fingerprint and the file path. It is the same in every scan and report, and it does not reveal the secret. Two findings could share one by chance, so the program compares full fingerprints instead.

**Options for one scan.** New Scan can use other file types, skipped folders and sizes without changing the saved settings. A scan that covers fewer files can make earlier findings look as if they were gone, and the screen says so.

The dashboard counts a finding as "to fix" while its status is Open or Under Review.

## 8. Reports

Both formats contain the project details, scan date, files scanned, findings by severity, resolution figures, changes since the previous scan, every finding with its score, and the recommended steps. Notes are only included if the user chooses to.

`ReportWriter` is an interface with a PDF and a CSV implementation, so another format can be added without changing `ReportService`. Reports use the same stored data as the screens, which contains no raw secrets. A CSV cell that a spreadsheet would run as a formula is made harmless. If saving fails, no incomplete file is left behind.

## 9. User interface and threads

Each screen has an FXML file for its layout and a controller for its behaviour. One stylesheet, [`leaklens.css`](../src/main/resources/css/leaklens.css), sets the appearance. Bright colours are used mainly for risk levels, so they stand out.

| Thread | Work |
|---|---|
| JavaFX thread | Drawing and input only |
| `ScanTask` thread | One scan and saving its result |
| `InvestigationTask` thread | One investigation of a Git history and saving its result |
| Up to 4 worker threads | Reading and analysing files |
| `leaklens-background` | Database queries, reports and saved decisions, one at a time and in order |

The window therefore never freezes, and an old query result cannot replace a newer one.

### The window

| Behaviour | How it works |
|---|---|
| Themes | `leaklens.css` holds the shapes and the dark colours. `light.css` is added after it and only replaces colours |
| Window position | `WindowMemory` saves the size and position when LEAKLENS closes. They are ignored if that place is no longer on a screen |
| One copy at a time | `SingleInstance` locks a file in the data folder. Windows releases the lock even after a crash. A second copy creates a small request file, the first copy shows its window, and the second one ends. No network port is used |
| Closing | `MainController.findLosses` lists a running scan or investigation and unsaved changes. If there are any, LEAKLENS asks first, and Enter chooses "Keep open" |
| Notifications | `Notifications` shows up to three short messages in the corner, only if the open screen does not show the same thing. They wait while LEAKLENS is in the background. Errors stay until they are closed |
| Confirmations | Closing with unsaved work, deleting a scan and resetting the settings ask first, in the same kind of dialog. Enter chooses the button that changes nothing. Controllers ask through the `Questions` interface, so tests can answer |
| Failed start | `Main` shows a message with Swing, because JavaFX itself may be what failed |

### Developer Mode

`DeveloperController` runs the same `ProjectCheck` as the command line. The only difference is the `Fingerprinter`: it has the key of the scan history, so a finding can be matched with its case in LEAKLENS FORENSICS. Nothing is saved in the database.

`BaselineMatch` decides what became of an old finding. It only counts as resolved if its file was examined or is gone, and its rule still exists. `BaselineUpdate` writes the baseline for both the command line and the desktop application.

Windows runs a script if it is asked to open it. `TextEditor` therefore starts Visual Studio Code or Notepad directly, and refuses links and paths that lead out of the project.

## 10. Error handling

Every expected failure extends [`LeakLensException`](../src/main/java/com/leaklens/exception/LeakLensException.java), which requires a message and a suggestion.

| Problem | What happens |
|---|---|
| The folder is missing or is not a folder | `InvalidDirectoryException`, explained on the New Scan screen |
| A file is locked, deleted or unreadable | The file is listed as skipped and the scan continues |
| A file type is not supported, or a file is too large or binary | The file is listed as skipped, with the reason |
| The database cannot be opened | `DatabaseException`, explained on the screen, with **Try again** |
| The database is damaged, or the key is damaged, missing or the wrong one | `HistoryUnusableException`. Neither file is replaced. **Start a new history...** sets them aside after a question |
| The settings file is damaged | The default settings are used and the Settings screen says so |
| Settings contain invalid values | `SettingsException`, and nothing is saved |
| A note contains a secret | `SecretInNoteException`, and nothing is saved |
| Something unexpected | `MainController.reportUnexpected` shows a notification, and the window stays open. **Details** shows the kinds of error and the places in the code, which the user can copy |

`LeakLensApp` installs a handler for errors that no other code caught, on any thread. `ErrorDetails` leaves out exception messages, both on the screen and in the console, because they could quote text from a scanned file.

## 11. Security

| Requirement | How it is met | Checked by |
|---|---|---|
| Work locally, upload nothing | No code opens a network connection | Code review |
| Never run scanned files | Files are only read, as text. Git runs isolated from the repository's settings and hooks, see [Git history](#17-git-history) | `GitSafetyTest`, code review |
| Never store raw secrets | Only fingerprints and masked previews are saved. A note is refused if it contains any secret that was found in the project | `SecretCanaryTest`, `CredentialMaskTest`, `WorkflowTest`, `HistoryServiceTest`, `NoteGuardTest` |
| No secrets in logs | The application writes no logs, and `Candidate` hides its value when printed. The installed program also suppresses the crash reports of Java, which can contain memory | `SecretCanaryTest`, `DetectionEngineTest` |
| No secrets in error messages | Messages never include file contents, and unexpected errors are shown without their message | `NoteGuardTest`, `ErrorDetailsTest`, `MainViewTest` |
| No secrets in reports | Reports are made from stored data only | `ReportServiceTest`, `WorkflowTest` |
| No secrets from the command line | Reports only have what `CheckReport` contains. The file for incremental scans has keyed hashes of files without any match | `CommandLineTest.leavesNoTraceOfACredential` |
| Names of files cannot control a build system | `BuildLog` separates texts such as `##vso[`, which some systems run when they are in a log | `CommandLineTest` |
| Prepared SQL statements | All values are parameters | `HistoryServiceTest` |
| Links and large files | Links are never followed, and size is checked again while reading | `FileDiscoveryEngineTest`, `SourceReaderTest` |
| Scanned text is untrusted | Patterns have limited repetition | `DetectionEngineTest` |
| Keyed fingerprints | HMAC-SHA256 with a random 256-bit key. Only the user can open the key file, and a history is never used with another key | `FingerprintTest`, `LostHistoryTest` |
| Synthetic test secrets | Test values are invented and joined when the tests run | `SyntheticSecrets` |

**Why HMAC and not a plain hash?** Many passwords are easy to guess. With plain SHA-256, anyone who had the database could hash common passwords and compare the results. HMAC also needs the key, which is stored in a separate file.

**Why is the key not encrypted with Windows DPAPI?** DPAPI ties data to one Windows account. Other programs of the same user could still ask Windows to decrypt the key, so it would only help if the key file alone were copied. In return, a backup of the folder could not be used on a new computer. Java 21 also cannot call DPAPI without another library.

**What this does not protect against:** someone with access to the user's Windows account can read the database, the key and the scanned projects themselves. The fingerprint protects a database that is shared or copied without its key.

## 12. Java concepts

| Concept | Where it is used | Why |
|---|---|---|
| File handling and I/O | [`FileDiscoveryEngine`](../src/main/java/com/leaklens/scanner/FileDiscoveryEngine.java), [`SourceReader`](../src/main/java/com/leaklens/scanner/SourceReader.java) | Walk folders and read files safely |
| Regular expressions | [`PatternRule`](../src/main/java/com/leaklens/detection/PatternRule.java), [`AssignmentParser`](../src/main/java/com/leaklens/detection/AssignmentParser.java) | Recognise formats and named values |
| String manipulation | [`SensitiveNames`](../src/main/java/com/leaklens/detection/SensitiveNames.java) | Treat `DB_PASSWORD` and `dbPassword` alike |
| Hashing | [`Fingerprinter`](../src/main/java/com/leaklens/analysis/Fingerprinter.java) | Identify a secret without storing it |
| Multithreading | [`ScanService`](../src/main/java/com/leaklens/service/ScanService.java), [`Background`](../src/main/java/com/leaklens/controller/Background.java) | Scan faster and keep the window responsive |
| Streams | [`ScanService`](../src/main/java/com/leaklens/service/ScanService.java) | Combine and sort findings |
| Encapsulation | [`Finding`](../src/main/java/com/leaklens/model/Finding.java) | Only the status and note can change |
| Constructors | [`DetectionRule`](../src/main/java/com/leaklens/detection/DetectionRule.java) | Refuse invalid rules when they are created |
| Abstraction and inheritance | [`DetectionRule`](../src/main/java/com/leaklens/detection/DetectionRule.java), [`AbstractDao`](../src/main/java/com/leaklens/database/AbstractDao.java) | Share common behaviour |
| Polymorphism and overriding | [`DetectionEngine`](../src/main/java/com/leaklens/detection/DetectionEngine.java) | Run every rule through the same method |
| Interfaces | [`FileRule`](../src/main/java/com/leaklens/scanner/FileRule.java), [`ReportWriter`](../src/main/java/com/leaklens/reports/ReportWriter.java), [`ScanListener`](../src/main/java/com/leaklens/service/ScanListener.java) | Replace one part without changing others |
| Enums and records | [`Severity`](../src/main/java/com/leaklens/model/Severity.java), [`RiskFactor`](../src/main/java/com/leaklens/model/RiskFactor.java) | Fixed choices and unchangeable data |
| `ArrayList` | [`FileDiscoveryEngine`](../src/main/java/com/leaklens/scanner/FileDiscoveryEngine.java) | Collect files in order |
| `HashMap` | [`ScanService`](../src/main/java/com/leaklens/service/ScanService.java) | Count how often each secret occurs |
| `HashSet` | [`FindingDao`](../src/main/java/com/leaklens/database/FindingDao.java) | Look up quickly whether a secret was seen before |
| `TreeMap` | [`DiscoveryResult`](../src/main/java/com/leaklens/model/DiscoveryResult.java) | List scanned file types in alphabetical order on the New Scan screen |
| Exceptions | [`exception`](../src/main/java/com/leaklens/exception) | Explain failures to the user |
| JDBC, DAO and transactions | [`Database`](../src/main/java/com/leaklens/database/Database.java), [`ProjectDao`](../src/main/java/com/leaklens/database/ProjectDao.java) | Store the history reliably |

**CRUD:** saving a scan creates rows, every screen reads them, saving a decision updates `remediations`, and Scan History deletes scans.

## 13. Testing

`mvn test` runs 792 tests. Those for Git history need Git.

| Tests | Check |
|---|---|
| Structure | `ArchitectureTest` fails if anything but the user interface uses JavaFX, or if a project check uses the database |
| Unit tests | Detection rules, context, scoring, fingerprints, settings, comparison and remediation advice |
| Configuration | `ConfigReaderTest` tries more than 50 mistakes and hostile files. `ProjectConfigTest` checks expiry on the exact day, the baseline and severities. `CustomRuleTest` tries slow patterns and rules that would hide a finding |
| Developer Mode | `DeveloperViewTest` uses the real screen with a baseline, suppressions, incomplete scans and an investigated repository. `TextEditorTest` checks that a file is only given to an editor |
| VS Code extension | In `vscode/test`. The unit tests use reports that the command line wrote. `suite.ts` runs in a real VS Code in the Windows build |
| Staged changes | `StagedCheckTest` uses real repositories, including damaged and hostile ones. `PreCommitTest` makes real commits with the hook |
| Command line | `LeakLensCliTest` starts the program and checks its exit codes. `OutputFormatTest` compares reports with the official SARIF schema and the published JSON schema |
| Integration tests | `WorkflowTest` follows a project through scanning, saving, fixing, rescanning, comparing and reporting |
| Sample projects | `SyntheticProjectsTest` checks exactly what is found in two invented projects |
| Error handling | Locked and deleted files, a damaged or busy database, a damaged key or settings file, and cancelled scans |
| Interface tests | `MainViewTest` uses every screen |
| Upgrades | `ReleaseDataTest` upgrades data that the released versions 1.0.0 and 2.0.0 really wrote. `UpgradeTest` covers every database version, and `DataFolderTest` copies earlier data |
| Git history | `HistoryInvestigatorTest` compares timelines with what `git grep` finds in every commit. `GitSafetyTest` and `HostileRepositoryTest` use repositories that try to start programs, leave the project folder, or use up memory and time |
| Performance | `PerformanceTest` fails if a large scan or a long history becomes much slower. `LargeProjectTest` checks that full, repeated and incremental scans of 5,000 files give the same reports, and that cancelling works. `AssignmentParserTest` compares the fast search with the plain patterns. `ScanBenchmark` only measures, and has to be started by its name |

To run one class:

```powershell
mvn test "-Dtest=WorkflowTest"
```

Some details are worth knowing:

- **Two sample projects** are compared with an exact list of expected findings. This catches both missed secrets and new false alarms. The tests find 11 secrets in `online-shop`, but the application finds 6, because the tests first fill in credentials that are not stored in the repository.
- **The workflow test** searches every file that LEAKLENS wrote for each secret in the sample project.
- **Hostile input**, such as a megabyte of repeated quotation marks, must be scanned within a time limit.
- **Interface tests** use the real screens without opening a window, and check that no label or button is cut off in the smallest window.

## 14. Packaging

[`build-installer.ps1`](../packaging/build-installer.ps1) builds the installer from the source code.

```mermaid
flowchart LR
    M["Maven<br/>tests, .jar and libraries"] --> I["jpackage<br/>program folder with Java"]
    I --> W["jpackage and WiX<br/>.msi inside an .exe"]
    W --> H["SHA-256 file"]
```

| Decision | Reason |
|---|---|
| The program folder is built first, and the installer from that folder | What is tested is what is installed |
| Only the needed parts of Java are included | The installer is about 51 MB, and users do not need Java |
| Installed for one user, in `%LOCALAPPDATA%\Programs\LEAKLENS` | No administrator rights are needed |
| Program and data are in separate folders | Updating or uninstalling cannot delete the scan history. jpackage would normally use `%LOCALAPPDATA%\LEAKLENS`, which holds the data |
| `leaklens-cli.exe` is a second launcher in the same installation | A program for windows cannot write to a terminal. Both use the same Java. The folder `cli` only holds the short name, so nothing else gets into `PATH` |
| The upgrade code never changes | Windows recognises a newer version and replaces the old one |
| One rule is added to the template of jpackage | Without it, WiX refuses to build, because nothing removes the folder `Programs`. Windows only removes it if it is empty |
| The Windows libraries of JavaFX and SQLite are in the folder `bin` | Otherwise both unpack them into folders of the user at every start, where another program could replace them, and leave them there |
| The installer is not signed | A certificate costs money. Windows therefore warns about it, and users can check the SHA-256 value |

The version comes from `pom.xml` and appears in the application, the installer and Windows. [`IconMaker`](../packaging/IconMaker.java) draws the icon in every size, so the window, shortcuts and installer look the same.

## 15. Design decisions

| Decision | Reason |
|---|---|
| JavaFX desktop application | Files never have to leave the computer |
| SQLite | No database server to install, and the data is one file |
| Patterns in a properties file | They can be changed without changing code |
| Fingerprints instead of encrypted secrets | Encrypted secrets could be decrypted. LEAKLENS only needs to recognise them |
| A preview shows only the public start of a known format | Even two real characters or the length would help someone guess a password |
| Decisions belong to a project | The user does not have to repeat them after each scan |
| At most 4 scanning threads | Faster, while the computer stays usable |
| No dependency injection framework | One class connects the services, which is enough for this size |
| PDFBox | Java cannot create PDF files itself |

## 16. Limits

- Finding every secret cannot be guaranteed, and some findings will be false alarms.
- Scans only cover the current files. Section 17 describes the limits of investigations.
- Credentials are not tested, so a finding may already be invalid.
- Only Windows 11 has been tested.
- Unnamed hexadecimal values are not reported, because they are usually checksums.
- Passphrases made only of words and spaces are treated as ordinary text.
- Values built from several joined strings are not reassembled, except private keys.
- Algorithm names that look random can still be reported, normally as Low.

A possible next step is a digital signature for the installer.

## 17. Git history

`ExposureTimelineService` scans the current files of a project, reads its Git history, and saves when each credential appeared, moved, disappeared and returned. The section LEAKLENS FORENSICS in the sidebar shows the results.

### Reading a repository safely

A repository can contain settings that start programs or open files on another computer. Ordinary commands such as `git status` and `git log` can use them. LEAKLENS therefore works like this:

- **Its own repository.** Git starts in an empty temporary repository that only borrows the object folder of the scanned one. It never sees the scanned repository's settings, hooks or attributes.
- **Read commands only.** `rev-list`, `diff-tree` and `cat-file` are started with a list of arguments, without a command shell and without any setting of the user or computer.
- **The installed Git.** It is started by its full path. A `git.exe` inside the scanned project is never used.
- **No other places.** LEAKLENS reads the lists of branches and tags itself. It refuses links, linked worktrees and history borrowed from another folder. Missing objects are never downloaded.
- **Checked contents.** The hash of every file version is calculated again, so contents that were swapped do not count as evidence.
- **Limits.** Commits, changes, data and time are limited. Cancelling stops Git too.
- **One folder at a time.** Git normally collects all changes of a commit before it prints them. In a repository of 80 KB, whose folders contain the same folder again and again, that list needs gigabytes. [`ChangeReader`](../src/main/java/com/leaklens/git/ChangeReader.java) therefore lets Git compare single folders, each pair once, and joins the results itself. Its limits apply before the memory is used.

| Limit | Value | When it is reached |
|---|---|---|
| Commits | 200,000 | The oldest are left out, and the result says so |
| File changes | 2,000,000 | The investigation stops with an explanation |
| Folders inside each other | 100 | The investigation stops |
| Contents of old versions | 4 GB | The rest is listed as not examined |
| Credentials in all versions | 1,000,000 | The investigation stops |
| Credentials, counted for each branch and tag | 1,000,000 | The investigation stops |
| Branches and tags | 10,000 | The investigation stops |
| Memory for one Git object | 256 MB | Git stops, and the history counts as damaged |
| Reading with Git | 30 minutes | The rest is listed as not examined, or the investigation stops |

### Building a timeline

1. List every commit that a branch, tag or other name leads to.
2. Compare each commit with its first parent to see which files changed.
3. Analyse each different file version once, with the same rules and file choices as a scan.
4. Read the versions and current files again, and compare the fingerprint of every named value with the known ones. This finds a credential whose variable got a harmless name. Values shorter than six characters are left out, because they are often equal by chance.
5. Visit the commits from old to new and record what each one did to each credential. What a commit contained is only kept until the commits that follow it have been visited, so a long history needs little memory.

| Event | Meaning |
|---|---|
| Introduced | No earlier commit on this line had it. Separate branches can each introduce it |
| Already present | The oldest commit that is available had it, so it may be older |
| Added to another file, Moved | It was also, or only, in another file before |
| File changed | The file has a new version that still contains it |
| Removed, Returned | It left a file, or came back later |
| Arrived or removed through a merge | Another branch had already made this change |
| Could not be checked | The new version is too large or damaged, so this is not counted as a removal |

The order comes from the commits' parents and never from their times, because the person who creates a commit chooses its times and names.

### What the result can and cannot show

An investigation lists its gaps, such as a shallow clone, a damaged object or a limit that was reached. **Only one without gaps can show that a credential is absent**, and only for the file types, folders and rules it used. Those settings are saved with it.

- It covers this copy of the repository, not the server, forks or other copies.
- Objects that no name leads to are left out, although Git may keep them for some time.
- A credential must be recognised by detection at least once, in any version or in an earlier investigation. Otherwise its value is not known.
- Two accounts with the same password look like one credential.

Commit messages are never read. Author names and addresses are saved in the local database. Credentials with a known format are hidden in the names of files, branches and authors.

### Lineage graph

`SecretLineageService` turns a saved timeline into nodes and links. A link exists only for something the investigation saved: an event links a commit with a file, a path links a file with a credential, and a branch or tag that leads to the credential links it with that name. Large graphs show the most important nodes first and state how many are left out.

### Blast radius

`BlastRadiusService` adds seven factors:

| Factor | Most points | Full points for |
|---|---|---|
| Current code | 20 | Any place in the files on disk |
| Files | 15 | 5 files |
| Branches and tags | 15 | 8 names |
| Git history | 15 | Any commit |
| Deployment files | 15 | Production, environment and deployment files. A configuration file gives 8 |
| Commits | 10 | 100 commits |
| Duration | 10 | 365 days |

Counted factors rise in three steps. Without usable commit times, the duration gives no points. The weights are estimates, chosen so that each factor can be explained. The score is separate from the risk score of a finding, which describes the credential itself.

### Cases

Every credential has one case in its project. A case stores only events, and [`CaseProgress`](../src/main/java/com/leaklens/model/CaseProgress.java) works out the state from them, so the state cannot disagree with its history.

| State | When |
|---|---|
| Detected, Investigating, Rotation requested | Until the user states that the credential was rotated |
| Rotation stated by you | No investigation has verified the current files since then |
| Current-code absence verified | Current files are clean, but the history could not be checked completely |
| Historical cleanup required | Current files are clean, and old commits still contain the value |
| Historical cleanup verified | Neither contains it |
| Closed | The user closed it. This needs a stated rotation, a later check of the current files, and a reason if the history is not verified |

`RemediationVerificationService` decides what an investigation proves. Finding a credential is always proof. Not finding it counts as absence only if nothing was skipped, and if the investigation covered at least the file types, folders and sizes of every earlier one that found it. An investigation that began before the user stated the rotation does not count as a check of it.

A case can also be dismissed as not being a real credential, which needs a reason. A closed case opens again if the value returns to the current files, or to a history that was verified as clean.
