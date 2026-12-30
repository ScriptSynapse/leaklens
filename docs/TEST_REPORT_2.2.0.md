# Test report for version 2.2.0

Tested on 30 and 31 December 2026 on the branch `release/2.2.0`. Earlier reports cover [2.1.1](RELEASE_TEST_REPORT.md) and [2.1.0](TEST_REPORT.md).

## Results

All of these ran in [one build](https://github.com/ScriptSynapse/leaklens/actions/runs/52839522159) on a computer of GitHub with Windows Server. It has JDK 21 and Git, so it is **not a clean Windows 11**.

| Part | Result |
|---|---|
| Automated tests | 792: 787 passed, 5 skipped, none failed |
| Packed command line `leaklens-cli` | Exit codes, reports, configuration, baseline, hook and Git Bash work |
| Extension for VS Code | 11 tests passed, and its test in a real VS Code |
| Installer: the released 2.1.1 was installed and started, then updated | 2.2.0 is the only installed version. It opened the history with the same key. The history was still empty |
| Installed command line, without `JAVA_HOME` or Java in `PATH` | Works, also as a hook of Git |
| Uninstalling | The program is gone, and the history is kept |
| Store package with an invented identity | Packed, registered as a test package, used with `leaklens`, and removed |

The publisher also tried the state before the change of the version number on Windows 11, started from the source code, and reported that everything works. This included **Open file** and **Show folder** in Developer Mode, the progress line and Ctrl+C. Single steps were not recorded.

## What the tests cover

| Area | Tests |
|---|---|
| Commands, exit codes, Windows paths, staged files, incremental scans | `CommandLineTest`, `StagedCheckTest`, `LargeProjectTest` |
| JSON, SARIF against the official schema, text | `OutputFormatTest` |
| Configuration, own rules, expired suppressions, baseline | `ProjectConfigTest`, `CustomRuleTest`, `ProjectCheckTest` |
| No credential in reports, messages or saved files | `CommandLineTest`, `SecretCanaryTest` |
| Same results as before the faster search | Compared by hand on 31,080 real files and 1.2 million random texts |

## Not tested

- The final installer on a clean Windows 11
- Updating a large real history to 2.2.0. The database did not change since 2.1.1
- Installing the package from the Microsoft Store
- Uploading SARIF to GitHub code scanning, the example for GitHub Actions as a whole, GitLab, Azure DevOps and Jenkins
- The Java libraries were not compared automatically with a list of known weaknesses
- Screen readers, other versions of Windows, and ARM processors
