# Test report for version 2.0.0

Tested on 30 December 2026, on Windows 11 Home with JDK 21.0.13.

| Part | Result |
|---|---|
| Automated tests | 361 of 361 passed |
| Program from the installer, unpacked | All checks passed |
| Installing, opening and uninstalling | Worked when tried by hand on Windows 11 |
| Updating an installed version | **Not tested.** See [what is not covered](#not-covered) |

## Automated tests

`mvn test` runs them all, and `build-installer.ps1` runs them before it builds the installer. All data in them is invented.

| Area | Main tests |
|---|---|
| Finding files, links, large and unreadable files | `FileDiscoveryEngineTest`, `SourceReaderTest` |
| Detection and harmless values | `DetectionEngineTest`, `SyntheticProjectsTest` |
| Scores, fingerprints and masked values | `RiskCalculatorTest`, `FingerprintTest`, `CredentialMaskTest` |
| Scanning, cancelling and progress | `ScanServiceTest`, `ScanRunnerTest`, `MainViewTest` |
| History, comparison and decisions | `HistoryServiceTest`, `WorkflowTest` |
| Database, upgrades and data from version 1 | `UpgradeTest`, `DataFolderTest` |
| Reports | `ReportServiceTest`, `WorkflowTest` |
| Settings and reset | `SettingsTest`, `MainViewTest` |
| Screens, navigation, filters, shortcuts and small windows | `MainViewTest` |
| One copy at a time, and window position | `SingleInstanceTest`, `WindowMemoryTest` |
| Unexpected errors without file contents | `ErrorDetailsTest`, `MainViewTest` |
| Speed | `PerformanceTest` |

## Program from the installer

The files were unpacked from the finished installer package without installing it. The program then ran with empty folders of its own, and without Java or Maven on its path. A script operated the real window.

| Check | Result |
|---|---|
| First start | The window opened and the database was created |
| History from version 1 | It was copied and upgraded, with a backup. The original files did not change |
| Scan of `online-shop` | 6 findings in 8 files, as expected |
| Reports | Saved as PDF and CSV |
| Secrets | None of the project's secrets was in the database, settings or reports |
| Restart | The scan was still there |
| Closing | The program ended by itself |

## Contents of the installer

These were read from the installer package:

| Item | Value |
|---|---|
| Name and version | LEAKLENS 2.0.0 |
| Rights | For one user, no administrator rights |
| Folder | `%LOCALAPPDATA%\Programs\LEAKLENS`, separate from the scan history |
| Shortcuts | Desktop and Start menu |
| Icon | The LEAKLENS icon in the installer and the program |
| Updates | Replaces older versions |
| Digital signature | None, so Windows shows a warning |

## Checklist for the installer

Installing, opening and uninstalling LEAKLENS 2.0.0 were tried by hand, and all worked. The result was not recorded for each step below. Use this list to check a new installer, because these steps change Windows itself and are not automated:

- [ ] `LEAKLENS-2.0.0.exe` installs without asking for administrator rights
- [ ] The desktop and the Start menu show LEAKLENS with its icon
- [ ] LEAKLENS opens from both, and shows the history of version 1 if there was one
- [ ] **Browse...** chooses a folder, and the scan shows findings
- [ ] After closing and opening LEAKLENS again, the scan is still there
- [ ] After uninstalling, the program and its shortcuts are gone, but `%LOCALAPPDATA%\LEAKLENS` is still there
- [ ] After installing again, the history is still there

## Not covered

- Other versions of Windows, and computers with an ARM processor
- Screen readers. Tables and fields have names for them, but none was tried
- Updating from an installed version, because this is the first one with an installer
