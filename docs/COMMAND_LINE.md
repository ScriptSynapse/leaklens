# Command line

`leaklens` finds exposed credentials from a terminal or a script. It uses the same detection and scoring as the desktop application, but it does not open or change your scan history.

It is in development and not part of a release yet. Scanning staged Git changes and the project file `.leaklens.yml` will follow, see the [plan](DEVELOPER_EXPERIENCE_PLAN.md).

## Install

You need [Java 21](https://adoptium.net/temurin/releases/?version=21).

1. Run `mvn package`. This creates `target\leaklens-<version>-cli.zip`.
2. Extract it to a folder that only you can change.
3. Add the folder `leaklens-cli` to `PATH`, or start `leaklens.cmd` by its full path.

To remove it, delete the folder and its entry in `PATH`. Nothing else is stored.

## Use

```text
leaklens scan [folder] [options]
leaklens version
leaklens help
```

| Option of `scan` | Meaning |
|---|---|
| `--format text\|json\|sarif` | Form of the report. The default is `text` |
| `--fail-on SEVERITY` | Least severe finding that gives exit code 1: `critical`, `high`, `medium`, `low` or `informational`. The default is `medium` |
| `--exclude PATTERN` | Leaves out files or folders. Can be used several times |
| `--max-file-size MB` | Largest file to examine, from 1 to 20. The default is 5 |
| `--output FILE` | Writes the report to a file and replaces an older one |

```powershell
leaklens scan .
leaklens scan . --fail-on high --exclude "docs/*.json"
leaklens scan . --format sarif --output results.sarif
```

Use `--output` for JSON and SARIF. Windows PowerShell 5 changes the encoding of output that is redirected with `>`.

## Exit codes

| Code | Meaning |
|---|---|
| 0 | Everything was examined, and no finding reaches the `--fail-on` severity |
| 1 | Everything was examined, and at least one finding does |
| 2 | The command is not valid. Nothing was scanned |
| 3 | The scan or its report failed |
| 4 | The scan is incomplete or was cancelled, even if there are findings |

- A scan is incomplete if a file or folder could not be read, if a file is larger than the limit, or if there was nothing to examine.
- Excluded folders, unsupported types, binary files and links do not make it incomplete. Every report counts them.
- If a scan is cancelled or fails, no report is written. A report from an earlier run is not deleted, so check the exit code before you use the file.
- Java itself ends with code 1 if it cannot start the program, for example because it is older than version 21. There is no report then.
- When you press Ctrl+C in `leaklens.cmd`, Windows may ask whether to end the batch job. The exit code then depends on the answer.

## Patterns

| Pattern | Leaves out |
|---|---|
| `generated.json` | Files and folders with this name, anywhere |
| `*.min.js` | Files with this ending, anywhere |
| `docs/*.json` | JSON files directly in `docs` |
| `docs/**/*.json` | JSON files in `docs` and all folders below it |
| `docs` or `docs/**` | The folder and everything in it |

Upper and lower case are different, also in Windows. Put patterns in quotes, because a terminal may replace the star. A pattern that would exclude everything is refused.

These folders are always left out: `.git`, `.svn`, `.hg`, `node_modules`, `target`, `build`, `dist`, `.gradle`, `.venv`, `venv` and `__pycache__`.

## Reports

- **Text** is for people and can change in any version.
- **JSON** follows a [schema](schema/leaklens-report-1.schema.json). New fields may be added. Any other change gets a new `schemaVersion`.
- **SARIF 2.1.0** is for code scanning tools. Critical and high findings are errors, medium ones are warnings, and others are notes. Paths are relative to the scanned folder, so scan the top folder of the repository.

The same files always give the same report. It contains no time, no computer name and no path outside the scanned folder.

Each finding has an `id` such as `LL-3A9C21F04B7D`. It is made from the rule, file, name and position, and never from the credential. It stays the same if the credential or the line changes, but not if the file or name does.

No report contains a credential or its length. If the name of a file contains a credential in a known format, that part is hidden, and the path then does not lead to the file.

## Limits

- Tested automatically in Windows. The effect of Ctrl+C is only tested in Linux, because a test cannot press it in Windows.
- Uploading SARIF to GitHub has not been tried yet. The reports are checked against the official schema.
- The [limits of detection](TECHNICAL_DOCUMENTATION.md#16-limits) apply here too.
