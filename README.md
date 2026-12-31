# LEAKLENS

**Credential Exposure Detection & Risk Intelligence Platform**

> Find the secrets. Understand the exposure. Prioritise the risk. Prevent the next leak.

LEAKLENS is a Windows desktop application, written in Java, that finds passwords, API keys and other credentials left in source code. It explains how risky each one is, recommends how to fix it, and checks in later scans whether it is really gone.

Everything happens on your computer. Files are never uploaded, and detected secrets are never stored.

**[Get LEAKLENS from the Microsoft Store](https://apps.microsoft.com/detail/9NFW62029HNP)** or [download the installer from GitHub](https://github.com/ScriptSynapse/leaklens/releases/latest). Both are free.

The **[LEAKLENS website](https://leaklens-website.vercel.app)** introduces LEAKLENS with an interactive preview of its screens.

![Dashboard with risk distribution, findings per scan and recent scans](docs/screenshots/dashboard.png)

## Contents

- [The problem](#the-problem)
- [Features](#features)
- [Screenshots](#screenshots)
- [Technology](#technology)
- [Installation](#installation)
- [Running from the source code](#running-from-the-source-code)
- [Using LEAKLENS](#using-leaklens)
- [Sample projects](#sample-projects)
- [How detection works](#how-detection-works)
- [Risk score](#risk-score)
- [Scan history and comparison](#scan-history-and-comparison)
- [Remediation](#remediation)
- [LEAKLENS FORENSICS](#leaklens-forensics)
- [Reports](#reports)
- [Settings](#settings)
- [Security and privacy](#security-and-privacy)
- [Architecture](#architecture)
- [Database](#database)
- [Java concepts](#java-concepts)
- [Testing](#testing)
- [Performance](#performance)
- [Limits](#limits)
- [Possible next steps](#possible-next-steps)
- [More documentation](#more-documentation)
- [Privacy, vulnerabilities and contributions](#privacy-vulnerabilities-and-contributions)
- [License](#license)

## The problem

Developers often leave API keys, database passwords, cloud keys, tokens and private keys in source code and configuration files. Anyone who gets the code can then use them. Large projects have thousands of files, so checking them by hand is not realistic.

Searching for secrets is not a new idea. LEAKLENS combines it with context analysis, scores that can be explained, history across scans and remediation, in one application that works locally.

## Features

| Area | What LEAKLENS does |
|---|---|
| File discovery | Searches a folder and its subfolders, and records every file it skips with the reason |
| Detection | Recognises credentials by format, by the name they are assigned to, and by how random they look |
| Context analysis | Dismisses harmless values such as `${DB_PASSWORD}` and `your-api-key`, and adjusts confidence for the rest |
| Risk score | Gives each finding a score from 0 to 100 and explains the five factors behind it |
| History | Saves every scan and shows what is new, recurring, unchanged or no longer detected |
| Remediation | Recommends steps for each type of credential, and keeps your status and notes |
| Forensics | Reads the Git history of a project: when a credential appeared, how it spread, and whether it is really gone |
| Reports | Saves a scan or a case as PDF or CSV, without the secrets |
| Command line | Scans in a terminal, a build or before a Git commit, with text, JSON and SARIF reports |
| Project rules | `.leaklens.yml` holds exclusions, own rules, suppressions with a reason and a baseline for old findings |
| Developer Mode | Shows what is new, existing, resolved or suppressed in a project you are working on |
| Dashboard | Shows what needs action, totals, risks, recent exposures, recent scans and the trend of the last scanned project |
| Settings | Lets you choose a dark or light theme, file types, skipped folders, the largest file size and the report folder |

## Screenshots

The screenshots show an invented project.

**Findings:** why each one was reported and what to do about it

![List of findings next to the details, decision and recommended steps of one finding](docs/screenshots/findings.png)

**Compare Scans:** what changed since an earlier scan

![Counts and a list of new, recurring, unchanged and no longer detected findings](docs/screenshots/comparison.png)

<details>
<summary>More screenshots</summary>

**New Scan**

![Result of a scan](docs/screenshots/new-scan.png)

**Remediation**

![Exposures followed through all scans](docs/screenshots/remediation.png)

**Scan History**

![List of earlier scans](docs/screenshots/history.png)

**Reports**

![Options for saving a report](docs/screenshots/reports.png)

**First page of a PDF report**

![PDF report with severity, resolution and changes](docs/screenshots/report.png)

**Settings**

![Settings for new scans](docs/screenshots/settings.png)

</details>

## Technology

| Technology | Version | Purpose |
|---|---|---|
| Java | 21 | Core language |
| JavaFX | 21 | Desktop interface, styled with CSS |
| SQLite, through JDBC | sqlite-jdbc 3.55 | Local database |
| Apache PDFBox | 3.0 | PDF reports |
| SnakeYAML Engine and RE2/J | 3.2 and 1.9 | Configuration of a project and its patterns |
| Maven | 3.9 or later | Build management |
| JUnit | 5.14 | Testing |
| jpackage and WiX | JDK 21, WiX 3.14 | Windows installer |

## Installation

LEAKLENS runs on 64-bit Windows 11. You need neither Java nor administrator rights.

**From the Microsoft Store (recommended):** open [LEAKLENS in the Store](https://apps.microsoft.com/detail/9NFW62029HNP) and install it. Microsoft has signed this edition, so Windows shows no warning, and the Store updates it. New versions can appear there later than on GitHub.

**With the installer:** download `LEAKLENS-2.2.0.exe` from the [latest release](https://github.com/ScriptSynapse/leaklens/releases/latest), run it and follow the steps. LEAKLENS then appears on the desktop and in the Start menu.

Uninstalling the Store edition also deletes its scan history. The installer's edition keeps it.

You can also [build the installer](docs/INSTALLATION.md#build-the-installer-yourself) with one script. The [installation guide](docs/INSTALLATION.md) also explains the Windows warning about unknown publishers, updating and uninstalling.

The database needs no setup. LEAKLENS creates it the first time it starts.

## Running from the source code

You need:

- [JDK 21](https://adoptium.net/temurin/releases/?version=21), with `JAVA_HOME` pointing to it
- [Maven 3.9 or later](https://maven.apache.org/download.cgi), with its `bin` folder on `PATH`
- [Git](https://git-scm.com/downloads), or download the project as a ZIP file from GitHub

1. Check the tools. The answer should mention Java 21:

   ```powershell
   mvn -version
   ```

2. Download the project:

   ```powershell
   git clone https://github.com/ScriptSynapse/leaklens.git
   ```

3. Open its folder:

   ```powershell
   cd leaklens
   ```

4. Start LEAKLENS:

   ```powershell
   mvn javafx:run
   ```

The first start needs an internet connection, because Maven downloads the libraries. LEAKLENS itself never uses one.

In VS Code, open the project folder, install the recommended Java extensions and start the **Run LEAKLENS** configuration with `F5`.

If something does not work, see [troubleshooting](docs/TROUBLESHOOTING.md).

## Using LEAKLENS

1. Open **New Scan**, choose a project folder and select **Start scan**.
2. Select **View findings**, then a finding to see its score, reasons and recommended steps.
3. Replace the exposed credential wherever it is used, and take it out of the code.
4. Set the finding's status, add a note if you like, and select **Save**.
5. Scan the folder again, then select **Compare with previous** to see what changed.

The [user guide](docs/USER_GUIDE.md) explains each step.

| Screen | Purpose |
|---|---|
| Dashboard | An overview of the latest scan of every project |
| New Scan | Choose a folder, use other options for one scan if needed, follow or cancel it, and see what was found and skipped |
| Findings | Filter by scan, type, severity and status, search, see the explanation and masked value, and save a decision |
| Remediation | Follow each exposure through all scans until it is dealt with, and look back at your decisions under **Activity** |
| Scan History | See the latest 200 scans, including cancelled and failed ones. Open, compare, report or delete them |
| Compare Scans | See what changed between two scans of a project |
| Reports | Save a scan as a PDF or CSV file |
| Settings | Change what is scanned and where reports are saved |

Six more screens are in the section [LEAKLENS FORENSICS](#leaklens-forensics) of the sidebar.

**Shortcuts:** `Ctrl+1` to `Ctrl+9` open the screens in the order of the sidebar, `Ctrl+Shift+1` to `Ctrl+Shift+6` open the forensic ones, `Ctrl+N` opens New Scan, and `F5` loads the open screen again.

You can keep working on another screen during a scan. A message in the corner tells you when it has finished. Messages disappear after a few seconds, but errors stay until you close them.

## Sample projects

The repository contains two invented projects, so you can try LEAKLENS without a project of your own.

| Folder | Expected result |
|---|---|
| `src/test/resources/projects/online-shop` | 6 findings |
| `src/test/resources/projects/secure-service` | No findings, because it handles credentials correctly |

## How detection works

### 1. Find the files

- **Included types:** `.java`, `.py`, `.js`, `.ts`, `.json`, `.xml`, `.yaml`, `.yml`, `.properties`, `.env`, `.config` and `.txt`. Variants such as `.env.local` count as `.env`.
- **Skipped folders:** `.git`, `.svn`, `.hg`, `node_modules`, `target`, `build`, `dist`, `.gradle`, `.venv`, `venv` and `__pycache__`.
- **Skipped files:** other file types, files over 5 MB, binary files and unreadable files. If a file was too large, could not be read or has more than 2,000 findings, the result is called incomplete.
- **Links:** symbolic links and Windows junctions are reported but never followed, so a scan cannot leave the selected folder.

### 2. Detect candidates

| Rule | Finds |
|---|---|
| Known formats | AWS, Google, Stripe, GitHub, GitLab and Slack keys, other keys that start with `sk-`, bearer tokens, and passwords in connection strings |
| JWT | JSON Web Tokens with a valid header |
| Private key | PEM keys that contain key material |
| Named value | Values assigned to names such as `DB_PASSWORD` or `jwt.secret` |
| High entropy | Random-looking values that no other rule identifies |

The patterns and names are in [`patterns.properties`](src/main/resources/detection/patterns.properties), so formats can be added without changing Java code.

### 3. Check the context

A match is only a suspicion. References, placeholders, checksums and ordinary sentences are dismissed and counted separately. For the rest, confidence goes up if the value looks random or connection details are nearby. It goes down for test files, typical test values and values that repeat their own name.

## Risk score

| Factor | Maximum | Based on |
|---|---:|---|
| Credential type and potential impact | 30 | Damage the credential could allow |
| Detection confidence | 25 | Rule, value and surroundings |
| File context | 20 | Production, configuration, source or test file |
| Exposure context | 15 | Use of Git, and the same secret in several places |
| Additional evidence | 10 | Nearby connection details, known format, randomness |

| Severity | Score |
|---|---|
| Critical | 80 to 100 |
| High | 60 to 79 |
| Medium | 40 to 59 |
| Low | 20 to 39 |
| Informational | 0 to 19 |

Scores are estimates. LEAKLENS never tests whether a credential works.

## Scan history and comparison

Every completed scan is saved. Two findings match if they have the same secret in the same file. Line numbers are ignored, so moving code does not create new findings.

| Change | Meaning |
|---|---|
| New | Not found in any earlier scan |
| Recurring | Missing from the earlier scan, but found by one before it |
| Unchanged | Found in both scans |
| No longer detected | Found only in the earlier scan |

"No longer detected" does not mean safe. The file may have been skipped, and an exposed credential still has to be replaced.

## Remediation

Each finding has one of five statuses: Open, Under Review, Resolved, Accepted Risk or False Positive. A status and note belong to the same secret in the same file, so they still apply in later scans of that project.

The recommended steps depend on the type. For an API key, for example, they are to revoke it, check its usage, move the new key out of the code, and review the Git history.

The Remediation screen points out two cases:

- **Found after resolving:** a secret was marked as Resolved, but a later scan found it again.
- **Gone, but not closed:** a secret is no longer in the files, but its status is still open.

## LEAKLENS FORENSICS

Deleting a credential from a file does not delete it from the Git history. This section investigates the history of a project that uses Git. [Git](https://git-scm.com/downloads) must be installed. The rest of LEAKLENS works without it.

| Screen | Purpose |
|---|---|
| Exposure Overview | Investigate a repository, and see every credential that was found in it |
| Exposure Replay | Go through the commits that added, moved, removed or returned a credential |
| Secret Lineage | See how a credential is connected with commits, files, branches, tags and other credentials |
| Blast Radius | See how far it spread inside the repository, from 0 to 100, with the evidence for each point |
| Remediation Closure | Work through the steps until the case can be closed |
| Exposure Casebook | Keep one case for each credential, add notes, and save a report |

![Credentials that were found in the files and history of a repository](docs/screenshots/exposure-overview.png)

A credential is recognised by its value, so it is still found under another name, such as `banner.label`.

**What you state and what is verified stay apart.** Three facts decide whether a case can be closed:

| Fact | Who establishes it |
|---|---|
| The credential was rotated, so the old value no longer works | Only you. LEAKLENS never contacts the service behind it |
| It is gone from the current files | An investigation made after you stated the rotation |
| It is gone from the Git history | An investigation. If the value stays there, you can still close the case by giving a reason, and it is shown as "Closed, history remains" |

If something could not be examined, the result is "Not verified" and never "absent". A case opens again by itself if the value returns. LEAKLENS never rewrites history. You do that yourself with a tool of your choice.

The blast radius describes one copy of a repository. It does not show whether anyone outside saw or used a credential.

Case reports leave out your notes, and names and email addresses from commits, unless you include them.

## Reports

PDF is best for reading and printing. CSV opens in Excel for sorting and filtering. Both contain:

- project details, scan date and files scanned
- findings by severity and resolution figures
- changes since the previous scan
- every finding with its ID, score, confidence and masked value, and the recommended steps

Reports contain the project's folder path, which can include your Windows user name. Your notes are left out unless you include them.

## Settings

You can change the file types, skipped folders, largest file size and suggested report folder. Changes to scanning apply to new scans. A new theme is used and saved at once. If the settings file is damaged, LEAKLENS uses the default settings and says so. **Reset all settings** returns everything to its original value after you confirm it.

The screen also shows where the database is, the version and facts about LEAKLENS.

## Security and privacy

- **Local only:** the application opens no network connections.
- **Read only:** scanned files are never run or changed.
- **Isolated Git:** to read history, LEAKLENS starts the installed Git program with read commands only. It never uses a repository's own settings, hooks or attributes, because those can start other programs.
- **No stored secrets:** each value is replaced by an HMAC-SHA256 fingerprint, made with a random key. The same secret can be recognised later without knowing its value.
- **Masked previews:** LEAKLENS stores a preview that shows only the public start of a known format, such as `ghp_••••••••`. Passwords are only dots, and the number of dots never shows the length.
- **No secrets in output:** screens, error messages and reports never contain detected values, and the application writes no logs. The details of an unexpected error name only the kind of error and the place in the code. They are never sent anywhere.
- **Checked notes:** a note is refused if it contains any secret that was found in the project, or a value in a known credential format. Other passwords cannot be recognised, so do not paste credentials into notes.
- **Untrusted input:** scanned text cannot run as SQL or as a spreadsheet formula. Patterns, memory and time are limited, so that hostile files and repositories cannot block the computer.

LEAKLENS keeps its data in `%LOCALAPPDATA%\LEAKLENS` and never changes your source code. In a scanned project, it only writes the baseline, and only if you ask for it.

| File | Contents |
|---|---|
| `leaklens.db` | Scan history, investigations, cases, statuses and notes |
| `fingerprint.key` | The key for fingerprints. Only you can open it. Without it, LEAKLENS refuses to use the history, because it could no longer recognise anything |
| `settings.properties` | Your settings |
| `window.properties` | The size and position of the window |
| `leaklens.lock` | Prevents two copies of LEAKLENS from running at once |
| `leaklens-backup-v1.db`, `leaklens-backup-v2.db` and so on | Your history as it was before an upgrade. The number is the old database version |

A version that is still being developed uses `%LOCALAPPDATA%\LEAKLENS-dev`, so it cannot change the data of the installed version.

Version 1 used the `.leaklens` folder in your user folder. The first time a newer version starts, it copies that history, key and settings. The old folder is never changed, so version 1 still works, but new scans are only added to the new folder.

## Architecture

Each layer only uses the layers below it.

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

```text
leaklens/
  pom.xml                      Maven configuration
  docs/                        Documentation and screenshots
  packaging/                   Installer script, icon and third-party licenses
  reports/                     A place for your own reports (contents not committed)
  src/main/java/com/leaklens/
    Main.java                  Entry point
    LeakLensApp.java           Creates the JavaFX window
    model/                     Data types shared by every layer
    exception/                 Failures that can be explained to the user
    config/                    Settings
    scanner/                   File discovery
    detection/                 Secret detection rules
    analysis/                  Context, risk scoring, fingerprints and comparison
    git/                       Safe reading of Git history
    forensics/                 Exposure timelines from Git history
    remediation/               Remediation advice
    database/                  SQLite access through JDBC
    reports/                   PDF and CSV export
    service/                   Coordinates the other layers
    controller/                JavaFX controllers
    util/                      Shared helpers
  src/main/resources/          Screens, styles, icons, patterns and database schema
  src/test/java/               JUnit tests
  src/test/resources/          Sample projects
```

Up to four threads analyse files at the same time. Scans and database work never run on the interface thread, so the window stays responsive.

## Database

| Table | Contents |
|---|---|
| `projects` | Scanned folders, each stored once |
| `scans` | When each scan ran and how much it covered |
| `findings` | What each scan found: type, file, line, confidence, masked preview, score and fingerprint |
| `risk_factors` | The factors that explain each score |
| `remediations` | The user's status and note for a finding |
| `audit_logs` | Saved scans and investigations, decisions, steps in cases, deletions and exported reports |
| `investigations`, `investigation_gaps` | What was examined in a Git history, and what could not be |
| `git_commits` | Commits that are evidence, without their messages |
| `exposures`, `exposure_events`, `exposure_refs`, `exposure_locations` | The timeline of each credential, the branches and tags that lead to it, and where it is now |
| `key_check` | Shows whether a key belongs to this history, without revealing it |
| `exposure_cases`, `case_events` | One case for each credential, and everything that happened to it. Events are only ever added |

- A scan is saved completely or not at all.
- All values are passed to SQL through prepared statements.
- The database rejects any fingerprint that is not 64 hexadecimal characters, so a raw secret cannot be stored there by mistake.

The tables are defined by the scripts in [`database`](src/main/resources/database).

## Java concepts

| Concept | Example |
|---|---|
| File handling and I/O | `FileDiscoveryEngine` walks folders, and `SourceReader` reads files |
| Regular expressions and strings | `PatternRule`, `AssignmentParser` and `SensitiveNames` recognise credentials |
| Hashing | `Fingerprinter` creates keyed fingerprints |
| Multithreading | `ScanService` analyses files in parallel |
| Streams | `ScanService` combines and sorts findings |
| Abstraction, inheritance and polymorphism | `DetectionEngine` runs every kind of `DetectionRule` in the same way |
| Interfaces | `FileRule`, `ReportWriter` and `ScanListener` |
| Encapsulation | Only the status and note of a `Finding` can change |
| Collections | `ArrayList`, `HashMap`, `HashSet` and `TreeMap` |
| Exception handling | Every expected failure extends `LeakLensException` and suggests what to do. Unexpected errors are reported without closing the window |
| JDBC | DAO classes, prepared statements and transactions |

The [technical documentation](docs/TECHNICAL_DOCUMENTATION.md#12-java-concepts) links each concept to its code and explains why it is used.

## Testing

```powershell
mvn test
```

This runs 792 tests in a few minutes. No windows open. The tests for Git history need [Git](https://git-scm.com).

| Tests | Check |
|---|---|
| Unit tests | Detection rules, context, scoring, fingerprints, settings, comparison and remediation advice |
| Integration tests | A project is scanned, saved, fixed, rescanned, compared and reported. Every written file is then searched for secrets |
| Sample projects | Exactly the expected findings, and no false alarms |
| Error handling | Locked and deleted files, a damaged or busy database, a damaged key or settings file, and cancelled scans |
| Git history | Timelines of invented repositories are compared with what Git itself finds. Hostile, damaged and incomplete repositories are included |
| Upgrades | Data written by the released versions 1.0.0 and 2.0.0 is upgraded, and nothing is lost |
| Cases | Credentials are followed from detection until they are closed, and the reports are searched for secrets |
| Interface tests | Every screen works, and text fits in the smallest window |
| Performance | Large scans and long histories stay fast |

To run one class:

```powershell
mvn test "-Dtest=WorkflowTest"
```

All credentials in the tests are invented and have never worked anywhere. The tests find 11 secrets in `online-shop` instead of 6, because they first fill in credentials that are not stored in this repository.

## Performance

Detection was measured on the source code of Java itself: 8,616 files, 137 MB, using one processor core. It took about 9 seconds. A scan uses up to four cores, but also has to find and read the files. Version 2.2.0 is about twice as fast on real projects.

An invented Git history with 100,000 commits and 5,000 files took 73 seconds and at most 321 MB of memory, on a laptop that was busy with other programs.

## Limits

- The names of files, folders and branches are saved and reported as they are. LEAKLENS does not notice a credential inside a name.
- No scanner finds everything, and some findings will be false alarms.
- Scans only cover the current files. Investigations also cover the Git history, but only of this copy of the repository, not of servers, forks or other copies.
- An investigation finds values that detection recognised at least once. A value that always had a harmless name stays unknown.
- Unnamed hexadecimal values are not reported, because they are usually checksums.
- Passphrases made only of words and spaces are treated as ordinary text.
- Values built from several joined strings are not reassembled, except private keys.
- Algorithm names that look random can still be reported, normally as Low.

## Possible next steps

- A digital signature for the installer

## More documentation

- [Installation guide](docs/INSTALLATION.md): install, update, uninstall and build the installer
- [User guide](docs/USER_GUIDE.md): from the first scan to a closed case
- [Troubleshooting](docs/TROUBLESHOOTING.md): problems and what to do
- [Test report for 2.2.0](docs/TEST_REPORT_2.2.0.md): what was tested, and what was not. Earlier reports cover [2.1.1](docs/RELEASE_TEST_REPORT.md) and [2.1.0](docs/TEST_REPORT.md)
- [Changelog](CHANGELOG.md): what is new in each version
- [Command line](docs/COMMAND_LINE.md): scans for terminals and scripts, with JSON and SARIF reports and a check before each Git commit
- [Project configuration](docs/CONFIGURATION.md): exclusions, own rules, suppressions and a baseline
- [Developer Mode](docs/USER_GUIDE.md#use-developer-mode): new, existing, resolved and suppressed findings of a project in the desktop application
- [Guide for builds](docs/CONTINUOUS_INTEGRATION.md): LEAKLENS in GitHub Actions and other systems
- [Extension for VS Code](vscode/README.md), in development and not in the Marketplace
- [Technical documentation](docs/TECHNICAL_DOCUMENTATION.md): architecture, detection, scoring, database, security and design decisions
- [Demonstration script](docs/DEMO_SCRIPT.md): a 10-minute tour of LEAKLENS

For the release in the Microsoft Store: [audit](docs/RELEASE_AUDIT.md), [readiness](docs/RELEASE_READINESS_CHECKLIST.md), [packaging](docs/MICROSOFT_STORE_PACKAGING.md), [signing](docs/RELEASE_SIGNING.md), [installation tests](docs/WINDOWS_INSTALLATION_TESTS.md) and [listing](docs/MICROSOFT_STORE_LISTING.md).

## Privacy, vulnerabilities and contributions

- The [privacy policy](PRIVACY.md) explains what LEAKLENS processes, where it is saved and how to delete it.
- Please report vulnerabilities as described in the [security policy](SECURITY.md), and not in a public issue.
- Contributions are welcome. The [guide for contributors](CONTRIBUTING.md) explains how.

## License

LEAKLENS is available under the [MIT License](LICENSE). The installer also contains Java, JavaFX and other libraries with [their own licenses](packaging/THIRD_PARTY_NOTICES.txt).
