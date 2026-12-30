# Release audit of LEAKLENS 2.1.0

Audited on 30 December 2026: commit `c8b3b5a` (tag `v2.1.0`), before any change on the branch `release/2.1.0-hardening`. This document describes that state and is not updated when problems are fixed. The current state is in the [release readiness checklist](RELEASE_READINESS_CHECKLIST.md).

**Verdict: not ready for the Microsoft Store.** One defect can produce a wrong forensic result (A1), and there is no Store package yet.

How to read the evidence:

| Word | Meaning |
|---|---|
| Reproduced | The problem was made to happen with the released program and invented data |
| Inspected | Seen in the code, the package or the settings |
| Microsoft | Stated in Microsoft's documentation, linked at the end |

## 1. Current architecture

One Java 21 program with 228 main and 63 test source files. It has no server, no user account and no background service.

| Layer | Packages | Task |
|---|---|---|
| Interface | `controller`, FXML, CSS | 14 JavaFX screens. Slow work runs on other threads |
| Services | `service` | Scans, investigations, cases, history and reports |
| Analysis | `scanner`, `detection`, `analysis`, `forensics` | Find files, detect candidates, score them and build timelines |
| Git | `git` | Starts the installed Git with read commands in an empty repository of its own |
| Storage | `database` | SQLite with four upgrade scripts. Every use is one transaction |
| Output | `reports`, `remediation` | CSV, PDF and advice |

Released as a `.exe` made with jpackage and WiX. It includes Java and installs for one user.

## 2. Implementation status

| Function | Status | Evidence |
|---|---|---|
| Scan, detection, risk score, comparison | Implemented and tested | Automated tests |
| Git investigation, replay, lineage, blast radius | Implemented and tested | Automated tests, hostile repositories up to 100,000 commits |
| Cases and closure | Implemented, **with defect A1** | Reproduced |
| CSV and PDF reports | Implemented and tested | Automated tests |
| Upgrades from 1.0.0 and 2.0.0 | Implemented and tested | Data that those versions really wrote |
| Installer | Released | Tried by hand by the publisher on one computer |
| Store package, CI, signing | Missing | Inspected |

The complete suite passed on this commit's content: 433 of 433 tests.

## 3. Existing defects

| ID | Severity | Defect | Evidence |
|---|---|---|---|
| A1 | **Critical** | If `fingerprint.key` is missing, LEAKLENS creates a new one without a word. A credential that is still in the files and in the history is then recorded as **absent from both** in its existing case, which supports closing it as cleaned up | Reproduced |
| A2 | High | After the same loss, a scan reports every old finding as "not detected" and the same findings as new | Reproduced |
| A3 | High | The message for a damaged key tells the user to delete it, which leads to A1 | Inspected |
| A4 | Medium | A damaged database is explained as a full disk or a file in use, and there is no way forward in the program | Reproduced |
| A5 | Medium | Damage inside the database is only noticed later, on some screen | Reproduced |
| A6 | Medium | A database that was emptied to 0 bytes opens as a new history without a warning | Reproduced |

## 4. Security

No way was found to run code from a scanned project, and no detected value was found in anything that LEAKLENS wrote.

| ID | Severity | Point | Evidence |
|---|---|---|---|
| S1 | Medium | JavaFX and SQLite unpack their DLLs to `%USERPROFILE%\.openjfx` and to the temporary folder, and load them from there. Other programs of the same user can write there. The files also stay after uninstalling | Inspected |
| S2 | Medium | If Java itself crashes, it writes a report of its own (`hs_err_pid*.log`). It can contain pieces of memory, and so of scanned text | Inspected |
| S3 | Low | The key file gets the permissions of its folder. In `%LOCALAPPDATA%` these are correct, but LEAKLENS does not ensure it | Inspected |
| S4 | Low | The key is stored as plain bytes. See the decision below | Inspected |
| S5 | Low | "Opens no network connections" was only checked by reading the code | Inspected |
| S6 | Low | The search for leaked values covers the data folder and reports, but not console output, temporary files and failed exports together | Inspected |
| S7 | Low | If the program is stopped by force, a small folder `leaklens-git…` stays in the temporary folder. It holds only object names and fixed settings | Reproduced |

What was checked and found sound:

- Git is started by its full path with a list of arguments, an emptied environment, no user or system configuration, no network protocols, no lazy download, a time limit and a memory limit.
- All SQL uses parameters. The two texts that are not parameters are fixed scripts and a number.
- CSV cells that start like a formula are made harmless.
- Only reports and LEAKLENS's own folder can be opened from the program, never a scanned file.
- Unexpected errors are shown without their message.
- No library has a known vulnerability in the [OSV database](https://osv.dev), as of the date of this audit.

**Windows DPAPI for the key (S4).** DPAPI ties a key to one Windows account. It would protect a key file that is copied away, but not against programs of the same user, which can ask Windows to decrypt it. In return, copying the data folder to a new computer, which the guide describes as a backup, would lose every match with the history. Java 21 also has no finished way to call it without another library. Recommendation: keep the file, restrict its permissions and detect a wrong key.

## 5. Build problems

| ID | Severity | Point |
|---|---|---|
| B1 | High | No continuous integration. Tests only run on the publisher's computer |
| B2 | High | 2.1.0 is already public. A corrected program needs a **new version number**, because Windows does not treat an equal version as an update |
| B3 | Low | Two builds of the same source give installers with different SHA-256 values |

## 6. Testing gaps

- No test for a missing or replaced key when a history exists, or for damage inside the database
- No test that watches network connections of the running program
- No test on a clean Windows. This computer has Windows 11 **Home**, which has no Windows Sandbox
- Screen readers, other Windows versions and ARM processors

## 7. Windows packaging problems

| ID | Severity | Point | Evidence |
|---|---|---|---|
| W1 | High | No MSIX package, manifest or Store images | Inspected |
| W2 | High | Files that a packaged program creates in `AppData` go to a private folder, but files that already exist there are changed in place. With both editions installed, SQLite's journal and database could end up in different places | Microsoft |
| W3 | High | Uninstalling an MSIX package deletes that private folder, and so the scan history. The `.exe` keeps it. Users must be told | Microsoft |
| W4 | Medium | S1 also applies to a package: DLLs should be part of it | Microsoft |
| W5 | Medium | The tools `makeappx` and `signtool` and the App Certification Kit are not on this computer | Inspected |

## 8. Microsoft Store gaps

| ID | Severity | Policy | Gap |
|---|---|---|---|
| M1 | High | Package identity | Partner Center assigns the name and publisher. There is no account yet, as far as this repository shows |
| M2 | High | 10.5.1 | A privacy policy at a public address is needed, because Git author names and addresses are processed |
| M3 | Medium | 10.2.4 | That investigations need Git must be stated **at the beginning** of the description |
| M4 | Medium | 10.2.7 | Users must be told how to remove the product cleanly |
| M5 | Medium | 10.1.3 | At most seven search terms, without words about the price |
| M6 | Medium | Capabilities | `runFullTrust` is restricted. Its use has to be explained during submission |
| M7 | Medium | Listing | Text, screenshots of at least 1366 × 768 and a 300 × 300 icon are missing |

If the `.exe` were submitted instead, policy 10.2.9 would require a paid certificate for it and every program file in it. The Store signs MSIX packages itself, so **MSIX is recommended**.

## 9. Dependencies and licences

| Component | Version | Licence | Concern |
|---|---|---|---|
| OpenJDK (Temurin) | 21.0.13 | GPLv2 with Classpath Exception | None. Texts are included |
| OpenJFX | 21.0.13 | GPLv2 with Classpath Exception | Includes parts by others and Microsoft's C++ runtime, which the notices do not name |
| SQLite JDBC | 3.55.0.0 | Apache 2.0, parts BSD | The BSD part is not named |
| PDFBox, FontBox, **PDFBox IO** | 3.0.8 | Apache 2.0 | PDFBox IO is not named |
| Commons Logging | 1.4.0 | Apache 2.0 | None |
| JUnit | 5.14.5 | EPL 2.0 | Only for tests, not shipped |

LEAKLENS itself is under the MIT License, which fits all of these. No change is proposed.

Missing for an open-source project: `SECURITY.md`, `CONTRIBUTING.md`, `CHANGELOG.md` and a privacy policy.

## 10. Prioritised release blockers

| Order | Blocker | IDs | Who |
|---|---|---|---|
| 1 | Never replace a lost key silently, and never call a credential absent because of it | A1, A2, A3 | Development |
| 2 | Recognise a damaged history and offer a way forward without deleting it | A4, A5, A6 | Development |
| 3 | Ship DLLs with the program, prevent crash reports with memory contents, restrict the key file | S1, S2, S3 | Development |
| 4 | Release as 2.1.1, not again as 2.1.0 | B2 | Publisher decides |
| 5 | Build an MSIX package with its own data folder | W1, W2, W3, W5 | Development. Downloading the tools needs approval |
| 6 | Continuous integration | B1 | Development |
| 7 | Privacy policy at a public address | M2 | Publisher publishes |
| 8 | Partner Center account, package identity, submission | M1 | Publisher |
| 9 | Test on a clean Windows 11 | Testing gaps | Publisher, or a separate computer |

**About the published 2.1.0:** A1 affects anyone who loses only the key file, for example by restoring a partial backup. This is unlikely, but the result is wrong without a warning. Until a corrected version is out, always keep `leaklens.db` and `fingerprint.key` together.

## Sources

- [How packaged desktop apps run on Windows](https://learn.microsoft.com/en-us/windows/msix/desktop/desktop-to-uwp-behind-the-scenes)
- [Prepare to package a desktop application](https://learn.microsoft.com/en-us/windows/msix/desktop/desktop-to-uwp-prepare)
- [Microsoft Store Policies](https://learn.microsoft.com/en-us/windows/apps/publish/store-policies)
- [App package requirements](https://learn.microsoft.com/en-us/windows/apps/publish/publish-your-app/msix/app-package-requirements)
- [Screenshots and images](https://learn.microsoft.com/en-us/windows/apps/publish/publish-your-app/msix/screenshots-and-images)
