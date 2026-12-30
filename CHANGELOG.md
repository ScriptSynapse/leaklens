# Changelog

## 2.2.0, 31 December 2026

- [Command line](docs/COMMAND_LINE.md) `leaklens scan` with text, JSON and SARIF reports, exclusions, and exit codes for scripts. It does not use the scan history, and an incomplete scan never passes
- `leaklens scan --staged` finds credentials that the next Git commit would add, with a [hook](docs/COMMAND_LINE.md#git) that stops the commit
- [Project configuration](docs/CONFIGURATION.md) `.leaklens.yml` with exclusions, own rules, severities, suppressions that need a reason and can expire, and a baseline for old findings
- [Developer Mode](docs/USER_GUIDE.md#use-developer-mode) in the desktop application, which shows what is new, existing, resolved or suppressed in a project
- Scans are about twice as fast, with the same results. `leaklens scan --incremental` does not search unchanged files again
- **New Scan** no longer says that nothing was found if files were too large or could not be read. It calls the scan incomplete
- A scan lists at most 2,000 findings for each file and 100,000 in total, and is incomplete if there are more
- Reports and Developer Mode show where the same credential is also used, and files are always listed in the same order
- [Extension for VS Code](vscode/README.md) that shows the findings of the command line in the Problems panel
- `leaklens-cli.exe` in the installer and in the Microsoft Store package, so that the command line needs no separate Java
- [Guide for builds](docs/CONTINUOUS_INTEGRATION.md) with an example for GitHub Actions
- Two libraries: SnakeYAML Engine reads the configuration, and RE2/J runs its patterns
- Settings can include more file types with their own syntax, such as Go, shell scripts, Dockerfiles, `.ini` and `.npmrc`
- `Dockerfile` and SSH keys such as `id_ed25519` are recognised by their names, as the types `dockerfile` and `key`

The history of 2.1.1 is used as it is, without an upgrade.

## 2.1.1, 30 December 2026

### Corrected

- **Wrong result after losing the key:** without `fingerprint.key`, version 2.1.0 silently created a new key. A credential that was still in a project could then be recorded as absent. LEAKLENS now refuses to use a history without its own key. It cannot recognise a key that was already replaced before the update.
- A damaged or emptied history is noticed at the start and explained correctly. A new history can be started from there, and the old files are kept.
- A note is refused if it contains any credential that was found in the project, and not only the one it is about.

### Security

- The libraries of JavaFX and SQLite are loaded from the program's folder. They are no longer unpacked into folders where other programs could replace them.
- Java's own crash reports are suppressed, because they can contain memory with scanned text.
- Only the user can open a newly created key file.

### Added

- Privacy policy, security policy, guide for contributors and complete notices of other software
- Automatic tests on GitHub for every change
- Script and manifest for a Microsoft Store package. That edition keeps its data in the folder that Windows reserves for it

The first start upgrades the history and saves a backup. Version 2.1.0 cannot open an upgraded history.

## 2.1.0, 30 December 2026

- LEAKLENS FORENSICS: exposure overview, replay, lineage, blast radius, remediation closure and casebook, based on the Git history
- Reports for single cases

## 2.0.0, 30 December 2026

- Windows installer that includes Java
- Redesigned desktop application with a dashboard, themes, notifications and shortcuts
- Options for a single scan, more filters, finding IDs and masked values

## 1.0.0

- Scanning, risk scores, history, comparison, remediation advice, and PDF and CSV reports. It was only available as source code
