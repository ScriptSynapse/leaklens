# Release test report for version 2.1.1

Tested on 30 December 2026 on the branch `release/2.1.0-hardening`. The [test report for 2.1.0](TEST_REPORT.md) also contains the measurements with hostile and very large repositories, which were not repeated.

## Environment

| Item | Value |
|---|---|
| Windows | 11 Home, build 26320 (a preview version). Other programs were running |
| Java | Eclipse Temurin 21.0.13 |
| Maven | 3.9.16 |
| Git | 2.53 |

This is a developer's computer and **not a clean Windows**. The tests did run from a clean copy: only the files of the repository, without any earlier build output. Libraries came from Maven's local store.

## Results

| Run | Tests | Result |
|---|---|---|
| Released state of 2.1.0, before any change | 433 | All passed |
| 2.1.1 from a clean copy | 444 | All passed, without compiler warnings |
| 2.1.1 on a [computer of GitHub](https://github.com/ScriptSynapse/leaklens/actions/runs/52746218888) with Windows | 444 | All passed |

The plain command is `mvn clean test`. To save time, the same tests ran in 13 groups, five at a time. Each group was started like this, after one `mvn test-compile`:

```powershell
mvn -o -B surefire:test "-Dtest=LostHistoryTest,SecretCanaryTest"
```

## Failures and corrections

| What failed | Cause | Correction |
|---|---|---|
| After deleting `fingerprint.key`, a credential that was still there was recorded as absent | A missing key was replaced silently | The history remembers its key. Without it, LEAKLENS stops and explains |
| Damaged history: wrong explanation, or an error only later | The file was not checked at the start | `PRAGMA quick_check` at the start, and a way to begin again without deleting anything |
| `SecretCanaryTest`: a note with the password of *another* finding was saved | A note was only compared with its own credential | It is compared with every credential of the project |
| JavaFX and SQLite loaded libraries from folders that other programs can change | Their usual behaviour | The build puts the libraries into the program folder |
| Three existing tests | They expected the earlier table list or kind of error | Adapted to the intended new behaviour |

## New tests

| Test | Checks |
|---|---|
| `LostHistoryTest` | Missing, damaged and foreign key, damaged and emptied database, new history without losing the old files |
| `SecretCanaryTest` | Five invented credentials go through scans, investigations, notes, reports and failed exports. Then the database, reports, console, temporary files, messages and printed objects are searched, also for Base64, hexadecimal, reversed and hashed forms |
| `FingerprintTest` | A needed key is never replaced, and only the user can open the file |
| `UpgradeTest` | Upgrade from version 4 of the database |
| `DataFolderTest` | Data folder of the Store edition |
| `MainViewTest` | A new history starts only after confirmation |

## Coverage of the required areas

| Area | Tests |
|---|---|
| Secret detection, false alarms, masking | `DetectionEngineTest`, `SyntheticProjectsTest`, `EntropyTest`, `CredentialMaskTest` |
| Commits, branches, tags, deleted and renamed files, reappearance, removal with remaining history | `HistoryInvestigatorTest` |
| Shallow clones, missing, damaged and unreachable objects | `HistoryInvestigatorTest` |
| Malformed and very large repositories | `GitSafetyTest`, `HostileRepositoryTest`, `PerformanceTest` |
| Replay, lineage, blast radius, incomplete evidence | `ExposureTimelineServiceTest`, `SpreadTest`, `ForensicsViewTest` |
| Remediation, cases, export of cases | `ExposureCaseServiceTest` |
| New database, upgrades, damage, rollback, simultaneous use | `DatabaseTest`, `UpgradeTest`, `ReleaseDataTest`, `LostHistoryTest`, `SingleInstanceTest` |
| Start, navigation, cancelling, errors, reports, settings, closing | `MainViewTest`, `WorkflowTest`, `SettingsTest`, `ScanRunnerTest` |

## Packaged program

See the [Windows installation tests](WINDOWS_INSTALLATION_TESTS.md) and [Microsoft Store packaging](MICROSOFT_STORE_PACKAGING.md).

## Not tested

- A clean Windows 11. The 2.1.1 installer was only tried on the publisher's computer
- Saving the report of a case with the installed program, as far as could be confirmed
- Updating through the Microsoft Store, and uninstalling that edition. It was [installed from there](WINDOWS_INSTALLATION_TESTS.md) after this report
- Screen readers, other versions of Windows, and ARM processors
