# Command line

`leaklens` finds exposed credentials from a terminal or a script. It uses the same detection and scoring as the desktop application, but it does not open or change your scan history.

It is part of LEAKLENS from version 2.2.0. The [plan](DEVELOPER_EXPERIENCE_PLAN.md) explains the decisions behind it.

## Install

The installer contains it, see the [installation guide](INSTALLATION.md#use-the-command-line). Then no Java is needed, and the hook file is in the folder `cli` of the program.

Without the installer, you need [Java 21](https://adoptium.net/temurin/releases/?version=21).

1. Run `mvn package`. This creates `target\leaklens-<version>-cli.zip`.
2. Extract it to a folder that only you can change.
3. Add the folder `leaklens-cli` to `PATH`, or start `leaklens.cmd` by its full path.

To remove it, delete the folder and its entry in `PATH`. If you used `--incremental`, also delete [its folder](#large-projects).

## Use

```text
leaklens scan [folder] [options]
leaklens baseline [folder]
leaklens config validate [folder]
leaklens version
leaklens help
```

The [project configuration](CONFIGURATION.md) describes `.leaklens.yml`, suppressions and the baseline.

| Option of `scan` | Meaning |
|---|---|
| `--staged` | Checks only what the next Git commit would add, see [Git](#git) |
| `--incremental` | Does not search unchanged files again if nothing was found in them, see [Large projects](#large-projects) |
| `--format text\|json\|sarif` | Form of the report. The default is `text` |
| `--fail-on SEVERITY` | Least severe finding that gives exit code 1: `critical`, `high`, `medium`, `low` or `informational`. The default is `medium`, or the value in `.leaklens.yml` |
| `--exclude PATTERN` | Leaves out files or folders. Can be used several times |
| `--max-file-size MB` | Largest file to examine, from 1 to 20. The default is 5 |
| `--no-config` | Does not use the file `.leaklens.yml` of the folder |
| `--output FILE` | Writes the report to a file and replaces an older one |

```powershell
leaklens scan .
leaklens scan . --fail-on high --exclude "docs/*.json"
leaklens scan --staged
leaklens scan . --format sarif --output results.sarif
```

Use `--output` for JSON and SARIF. Windows PowerShell 5 changes the encoding of output that is redirected with `>`.

## Exit codes

| Code | Meaning |
|---|---|
| 0 | Everything was examined, and no finding reaches the `--fail-on` severity |
| 1 | Everything was examined, and at least one finding does |
| 2 | The command, `.leaklens.yml` or the baseline is not valid. There is no report |
| 3 | The scan or its report failed |
| 4 | The scan is incomplete or was cancelled, even if there are findings |

- A scan is incomplete if a file or folder could not be read, if a file is larger than the limit, if it has more than 2,000 findings, or if there was nothing to examine. A scan lists at most 100,000 findings.
- With `--staged`, a file with a merge conflict makes it incomplete too. Nothing to examine is normal there and gives 0.
- Excluded folders, unsupported types, binary files and links do not make it incomplete. Every report counts them.
- If a scan is cancelled or fails, no report is written. A report from an earlier run is not deleted, so check the exit code before you use the file.
- Java itself ends with code 1 if it cannot start the program, for example because it is older than version 21. There is no report then.
- When you press Ctrl+C in `leaklens.cmd`, Windows may ask whether to end the batch job. The exit code then depends on the answer.

## Git

`leaklens scan --staged` checks the staged version of each file that the next commit adds or changes, and not the version in the folder. Run it in the top folder of the repository.

It only reports credentials that are **new in their file**, compared with the last commit. In a merge, it compares with both sides. Use `leaklens scan` to find the ones that are already there.

### Check every commit

The file `pre-commit` in the `leaklens-cli` folder stops a commit if there is a finding or if the check is incomplete. LEAKLENS never installs it by itself.

1. Make sure that `leaklens version` works in a new terminal, so the folder is in `PATH`.
2. In your repository, check whether `.git\hooks\pre-commit` already exists. If it does, do not replace it. Add this line to it instead: `leaklens scan --staged || exit 1`
3. If it does not, copy the file:

```powershell
Copy-Item C:\Tools\leaklens-cli\pre-commit .git\hooks\pre-commit
```

In Linux and macOS, the copy has to be executable: `chmod +x .git/hooks/pre-commit`. If your repository sets `core.hooksPath`, use that folder instead of `.git\hooks`.

To remove the check, delete `.git\hooks\pre-commit`, or only the line you added.

If you use the [pre-commit](https://pre-commit.com) framework, add this to `.pre-commit-config.yaml` instead:

```yaml
repos:
  - repo: local
    hooks:
      - id: leaklens
        name: LEAKLENS
        entry: leaklens scan --staged
        language: system
        pass_filenames: false
        always_run: true
```

### What to know

- `git commit --no-verify` skips every hook, so this is a help and not a guarantee. For a false alarm, add a [suppression](CONFIGURATION.md#suppressions) instead.
- If you commit a credential and then use `git commit --amend`, it is no longer new.
- Your repository is not changed, and none of its hooks, settings or filters are used. LEAKLENS reads a copy of the list of staged files.
- Linked worktrees work. Submodules, separate Git folders, the `reftable` format and clones that borrow their objects (`--shared` or `--reference`) end with code 3, so the hook stops the commit.
- For files in Git LFS, only the small text that replaces them is checked.

## Patterns

| Pattern | Leaves out |
|---|---|
| `generated.json` | Files and folders with this name, anywhere |
| `*.min.js` | Files with this ending, anywhere |
| `docs/*.json` | JSON files directly in `docs` |
| `docs/**/*.json` | JSON files in `docs` and all folders below it |
| `docs` or `docs/**` | The folder and everything in it |

Upper and lower case are different, also in Windows. Put patterns in quotes, because a terminal may replace the star. In Git Bash for Windows, also use an equals sign: `--exclude="docs/*.json"`. A pattern that would exclude everything is refused.

These folders are always left out: `.git`, `.svn`, `.hg`, `node_modules`, `target`, `build`, `dist`, `.gradle`, `.venv`, `venv` and `__pycache__`.

## Large projects

A terminal shows how far a scan is. Without one, for example in a build, there is no progress.

`leaklens scan --incremental` remembers which files had nothing to report, and does not search them again while they are unchanged. The report is always the same as that of a full scan.

- Every file is still read and compared by its contents, not by its date. Files with a finding are always searched again.
- A new version of LEAKLENS or a change of the rules in `.leaklens.yml` searches everything again.
- It keeps one file for each project in `%LOCALAPPDATA%\leaklens-cli`, or in `~/.cache/leaklens-cli` on other systems. The file has a random key and keyed hashes of whole files, but no names, findings or credentials. You can delete it at any time. LEAKLENS deletes it if it was not renewed for 90 days.
- It cannot be used with `--staged`, or if that folder is inside the scanned one.
- Do not take the file from a source you do not trust, such as the build cache of a pull request. It decides what is not searched.

Measured with 4 processors in Linux, for an invented project of 20,000 Java files and 133 MB:

| Scan | Time |
|---|---|
| Full | 1.4 seconds |
| Incremental, nothing changed | 0.5 seconds |

To measure on your computer, run `mvn test -Dtest=ScanBenchmark` in the source code.

## Reports

- **Text** is for people and can change in any version.
- **JSON** follows a [schema](schema/leaklens-report-1.schema.json). New fields may be added. Any other change gets a new `schemaVersion`.
- **SARIF 2.1.0** is for code scanning tools. Critical and high findings are errors, medium ones are warnings, and others are notes. Paths are relative to the scanned folder, so scan the top folder of the repository.

The same files always give the same report. It contains no time, no computer name and no path outside the scanned folder.

Each finding has an `id` such as `LL-3A9C21F04B7D`. It is made from the rule, file, name and position, and never from the credential. It stays the same if the credential or the line changes, but not if the file or name does.

If a credential is in several places, the text report names the others below `Same:`, and the JSON report gives them the same `credential` number.

No report contains a credential or its length. If the name of a file contains a credential in a known format, that part is hidden, and the path then does not lead to the file.

Some build systems run commands that they find in a log, and the name of a file could contain one. The text report therefore writes `##` as `# #`, and `::` at the start of a line as `: :`.

## Limits

- Tested automatically in Windows. The effect of Ctrl+C is only tested automatically in Linux, because a test cannot press it in Windows. There it was tried by hand.
- The hook is tested with real commits in Windows and Linux. The pre-commit framework was only tried in Linux, with version 4.7.0.
- Uploading SARIF to GitHub has not been tried yet. The [guide for builds](CONTINUOUS_INTEGRATION.md) lists what was.
- The [limits of detection](TECHNICAL_DOCUMENTATION.md#16-limits) apply here too.
