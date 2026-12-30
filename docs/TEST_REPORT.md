# Test report for version 2.1.0

Tested on 30 December 2026, on Windows 11 Home with JDK 21.0.13 and Git 2.53.

| Part | Result |
|---|---|
| Automated tests | 433 of 433 passed |
| Upgrading data from versions 1.0.0 and 2.0.0 | Nothing was lost |
| Hostile and very large repositories | Investigated, or refused with an explanation |
| Program from the installer, unpacked | All checks passed |
| Installer, tried by hand | Worked. See the [checklist](#checklist-for-the-installer) for what was recorded |

## Automated tests

`mvn test` runs them all, and `build-installer.ps1` runs them before it builds the installer unless they are skipped. All data in them is invented.

| Area | Main tests |
|---|---|
| Finding files, links, large and unreadable files | `FileDiscoveryEngineTest`, `SourceReaderTest` |
| Detection and harmless values | `DetectionEngineTest`, `SyntheticProjectsTest` |
| Scores, fingerprints and masked values | `RiskCalculatorTest`, `FingerprintTest`, `CredentialMaskTest` |
| Scanning, cancelling and progress | `ScanServiceTest`, `ScanRunnerTest`, `MainViewTest` |
| History, comparison and decisions | `HistoryServiceTest`, `WorkflowTest` |
| Database and upgrades | `UpgradeTest`, `DataFolderTest`, `ReleaseDataTest` |
| Reading Git safely | `GitSafetyTest`, `HostileRepositoryTest` |
| Timelines, lineage and blast radius | `HistoryInvestigatorTest`, `ExposureTimelineServiceTest`, `SpreadTest` |
| Cases, from detection until they are closed | `ExposureCaseServiceTest` |
| Reports | `ReportServiceTest`, `WorkflowTest`, `ExposureCaseServiceTest` |
| Settings and reset | `SettingsTest`, `MainViewTest` |
| Screens, navigation, filters, shortcuts and small windows | `MainViewTest`, `ForensicsViewTest` |
| One copy at a time, and window position | `SingleInstanceTest`, `WindowMemoryTest` |
| Unexpected errors without file contents | `ErrorDetailsTest`, `MainViewTest` |
| Speed | `PerformanceTest` |

## Upgrades

The released versions 1.0.0 and 2.0.0 were built again from their source code. Each scanned the invented online shop three times and recorded two decisions. Version 2.1.0 then opened what they had saved.

| Check | Result |
|---|---|
| Scans, findings, decisions and notes | All still there |
| Backup before the upgrade | Created |
| Original data of version 1.0.0 | Unchanged |
| Scanning again | All 11 findings were recognised, none looked new |
| Investigating the old project | Worked, and the earlier scans stayed |
| Opening an upgraded history with 2.0.0 | Refused with an explanation, as intended |
| Going back to 2.0.0 with the backup | Worked |

## Hostile and very large repositories

LEAKLENS had only 1 GB of memory in these tests, as on a computer with 4 GB. Other programs were using the computer too, so the times are higher than usual.

| Repository | Size on disk | Result |
|---|---|---|
| 100,000 commits, 5,000 files, 100 credentials | 51 MB | Investigated in 73 seconds, with at most 321 MB |
| 20,001 commits, 1,000 files with a credential each | 16 MB | Investigated in 51 seconds, with at most 184 MB |
| Folders that multiply to ten thousand million files | 80 KB | Refused after 10 seconds |
| The same with very long names | 80 KB | Refused after 7 seconds |
| 20 versions of a file with 100,000 credentials | 25 MB | Refused after 46 seconds |
| 9,000 branches and 500 credentials | 594 KB | Refused after 15 seconds |
| A commit that unpacks to 400 MB | 463 KB | Refused after 1 second |
| Eight files of up to 5 MB, made to be slow for text patterns | 266 KB | Investigated in 16 seconds |

These tests found problems in the development version, which are fixed:

- For the folders that multiply, Git used more than 2.8 GB of memory and kept growing.
- Paths with more than 1,000 characters lost their file type, so those files were skipped without a message.
- Files with very many credentials took far too long.

The way histories are read changed because of this. The old and new versions gave identical results for four random histories with 1,200 commits each.

## Program from the installer

The files were unpacked from the finished installer package without installing it. The program then ran with folders of its own, without Java or Maven on its path. A script operated the window on a separate Windows desktop.

| Check | Result |
|---|---|
| History from version 2.0.0 | Upgraded, with a backup. All three scans were there |
| Investigating a repository | 9 commits and 2 credentials, as expected |
| All six forensic screens | Opened |
| Stating that a credential was rotated | Saved, and still there after a restart |
| Secrets | None of the project's secrets was in any file that LEAKLENS wrote |
| Closing | The program ended by itself |

## Contents of the installer

These were read from the installer package:

| Item | Value |
|---|---|
| Name and version | LEAKLENS 2.1.0 |
| Rights | For one user, no administrator rights |
| Folder | `%LOCALAPPDATA%\Programs\LEAKLENS`, separate from the scan history |
| Shortcuts | Desktop and Start menu |
| Updates | It has the same upgrade code as 2.0.0, so Windows should replace that version |
| Digital signature | None, so Windows shows a warning |

## Checklist for the installer

Version 2.1.0 was installed and tried by hand with this list, and no problems were reported. The result was not recorded for each step. Only the ticked one was also checked afterwards in the list of installed programs. Use the list again for a new installer, because these steps change Windows itself and are not automated:

- [ ] `LEAKLENS-2.1.0.exe` installs over 2.0.0 without asking for administrator rights
- [x] Windows lists LEAKLENS only once under **Installed apps**, with version 2.1.0
- [ ] The desktop and the Start menu show LEAKLENS with its icon
- [ ] LEAKLENS opens from both, and shows the earlier history
- [ ] **Browse...** chooses a folder, and the scan shows findings
- [ ] **Exposure Overview** investigates a Git repository
- [ ] After closing and opening LEAKLENS again, the scan is still there
- [ ] After uninstalling, the program and its shortcuts are gone, but `%LOCALAPPDATA%\LEAKLENS` is still there
- [ ] After installing again, the history is still there

## Not covered

- Other versions of Windows, and computers with an ARM processor
- Other versions of Git
- Screen readers. Tables and fields have names for them, but none was tried
- A separate record that 2.0.0 was still installed when 2.1.0 was installed
