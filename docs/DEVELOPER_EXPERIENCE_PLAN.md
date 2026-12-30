# Developer experience: architecture audit and plan

Status: **approved**, with option A and the other recommendations in section 5. Phases 2a to 6 are done.

The goal is a command line, a pre-commit check, a project configuration file, CI output and a Developer Mode in the desktop application, all using the detection engine that exists now.

## 1. What the audit found

### Ready to reuse

| Part | Finding |
|---|---|
| Detection, context, risk | `SourceAnalyzer` already serves both current files and old Git versions. It works on text, wherever that came from, so staged content needs no second engine |
| Independence of JavaFX | Only `controller` and the start classes in `com.leaklens` use it. A test program ran `ScanService` with no library at all on the class path |
| Scan without a history | `ScanService` needs no database. Only `ScanRunner` saves |
| Reading Git | `GitCommands` runs Git in an empty repository that only borrows the objects. Hooks, configuration and attributes of the scanned repository are never seen, and the network is off |
| Cancelling | Interrupting the thread stops discovery, analysis and Git |
| Order of results | Sorted by risk, file and line, so it is always the same |
| Hidden values | `Candidate` is the only type with a raw value. Findings hold a mask and a keyed fingerprint |

### Gaps that affect this work

1. **Most languages are not scanned.** The default file types are java, py, js, ts, json, xml, yaml, yml, properties, env, config and txt. In a test, the same private key was found in a `.txt` file and skipped in `.pem`, `.go`, `.sh`, `.tf` and `.tsx`. A Go project would therefore pass with exit code 0 although nothing was examined. This must be solved before exit code 0 can mean anything.
2. **Findings do not name their rule.** Every rule has an identifier, but `Candidate`, `Exposure` and `Finding` drop it. SARIF, suppressions and severity overrides need it.
3. **An incomplete scan counts as completed.** A file that is unreadable or too large is listed as skipped, and the scan is still saved as `COMPLETED`.
4. **"No longer detected" does not check coverage.** `ScanComparator` compares findings only. A finding also disappears if its file became unreadable, too large or excluded. Developer Mode must not call that resolved.
5. **Fingerprints belong to one computer.** The key is in the data folder, so another developer or a CI server cannot recognise them. See decision 1.
6. **Linked worktrees are refused,** because `.git` is a file there. That is right for an investigation, but many developers commit from worktrees.
7. **Windows ignores case.** `leaklens.exe` cannot be placed beside `LEAKLENS.exe`, which has no console.
8. **Custom patterns are a risk.** Java's regular expressions can run almost forever on hostile text. The built-in patterns are written to avoid this, but patterns from a scanned repository cannot be trusted.

### Baseline

On Windows, the GitHub run of 2.1.1 passed 444 of 444 tests. On Linux, 436 passed, 4 were skipped, and 4 failed because they expect Windows fonts or paths: `ReportServiceTest.createsAPdfWithUnusualNamesAndManyPages`, `DataFolderTest.usesTheFolderThatWindowsReservesForAStoreApp`, `ForensicsViewTest.showsAllTextInTheSmallestWindow` and `MainViewTest.showsAllTitlesAndButtonsInFull`.

## 2. Proposed architecture

```mermaid
flowchart TD
    UI["controller<br/>JavaFX, with Developer Mode"] --> S["service"]
    CLI["cli<br/>commands and exit codes"] --> P["project<br/>one check of a project"]
    UI --> P
    CLI --> O["output<br/>text, JSON, SARIF"]
    P --> PC["project configuration<br/>.leaklens.yml, suppressions, baseline"]
    P --> S
    P --> G["git<br/>staged content"]
    S --> A["analysis, detection, scanner"]
    G --> A
    VS["VS Code extension"] -. "runs and reads JSON" .-> CLI
    CI["GitHub Actions"] -. "runs and uploads SARIF" .-> CLI
```

- **One Maven module stays.** The code is already separated. Splitting it would move about 200 files and change the installer scripts for little benefit. A new test fails if any package other than `controller` and the start classes uses JavaFX, or if `cli` uses the database.
- **`ProjectCheck`** is the shared core. It takes a folder and a source (all files or staged files), reads the configuration, scans, applies suppressions and the baseline, and returns a `CheckReport`. The command line, the JSON and SARIF writers and Developer Mode all use that report.
- **`FileSource`** is where content comes from: the folder, or the Git index. Everything after it is shared.
- **The command line does not open the scan history.** It uses a random key that exists only in memory. It therefore works on a CI server, beside the open desktop application, and leaves nothing behind.
- **Rules stay where they are.** Custom patterns become further `DetectionRule` objects. A severity override is applied after `RiskCalculator`, and the calculated score stays visible.

### Exit codes

| Code | Meaning |
|---|---|
| 0 | Every selected file was examined, and no active finding reaches the threshold |
| 1 | Every selected file was examined, and at least one does |
| 2 | Invalid arguments or configuration. Nothing was scanned |
| 3 | The scan could not run, for example because Git is missing |
| 4 | Incomplete or cancelled, **even if findings were reported** |

- A supported file that is unreadable or too large makes a scan incomplete. The message names the file and how to exclude it on purpose.
- Excluded folders, binary files, links and unsupported types do not. They are counted in every output format.
- If no file at all was examined, the output says so instead of "no findings". The exit code is 4, except for `--staged` with nothing relevant staged, which is normal and gives 0.
- The threshold is `--fail-on critical|high|medium|low|informational`, and `medium` by default.

### Staged content

Tested in a temporary repository: LEAKLENS copies the index into its own empty repository and runs `git diff-index --cached` there. This returned the staged content and not the working tree, recognised a rename and a deletion, and left every file in `.git` unchanged.

- Git names the index in `GIT_INDEX_FILE` while a hook runs. For `git commit -a` and `git commit <file>` it is a temporary file, so using `.git/index` would check the wrong content. It is only accepted if it is inside the Git folder.
- A finding is **new** if its value is not in the same file (or the file it was renamed from) in `HEAD`. During a merge, the other parents count too. Values are compared through fingerprints in memory.
- Conflicts and missing objects give exit code 4.
- Linked worktrees are supported here if both sides of the link agree.

### `.leaklens.yml`

```yaml
version: 1
exclude:
  files: ["docs/generated/*.json"]
  directories: ["third-party"]
scan:
  max-file-size-mb: 5
fail-on: medium
rules:
  - id: custom.acme-token
    description: Token of the Acme test service
    type: API_KEY
    pattern: "(?P<secret>acme_[a-z0-9]{32})"
severity:
  high-entropy: low
suppressions:
  - id: LL-3A9C21F04B7D
    reason: Example value from the public manual
    expires: 2027-06-30
baseline: .leaklens-baseline.json
```

- An unknown key, a duplicate key, a wrong type, an invalid date or a missing reason stops with exit code 2 and names the line. Nothing is ignored silently. The message never quotes the content of the file.
- An expired suppression stops working: the finding becomes active again and the output says why. An unused suppression is reported.
- **Safeguards that cannot be changed:** `.git` is never searched as project files, links are never followed, values are never shown, built-in rules cannot be switched off, limits have fixed maximums, and a pattern that excludes everything is refused. An override cannot hide a finding, only a suppression with a reason can.
- Every output shows how much the configuration excluded and suppressed, because a repository can bring a configuration of its own. `--no-config` ignores it.

## 3. Phases

Each phase ends with passing tests, updated documentation and a commit, and then waits for review.

| Phase | Result | Main proof |
|---|---|---|
| 2a. Foundation | Version `2.2.0-SNAPSHOT`, so development uses separate data. Rule identifiers and columns on findings, more file types, `ProjectCheck`, coverage | All existing tests, plus the package test |
| 2b. Command line | `scan`, `version`, `help`, text, JSON, SARIF, exit codes, Ctrl+C | A real process for every exit code. SARIF checked against the official schema |
| 3. Git | `--staged`, pre-commit script, instructions to install and remove it | Real commits in temporary repositories: partly staged, `-a`, rename, deletion, merge, worktree, hostile index |
| 4. Configuration | `.leaklens.yml`, `config validate`, suppressions, baseline | Every invalid case, expiry on the exact day, slow patterns |
| 5. Integrations | VS Code extension that runs the command line, GitHub Actions example, SARIF and CI guides | Extension tests with recorded output. Anything not tried for real is marked as such |
| 6. Desktop | Developer Mode screen | UI tests. The rest needs a Windows computer |
| 7. Reliability | Incremental scans, limits, duplicates, benchmarks | Large generated repositories. An incremental scan must equal a full one |
| 8 and 9. Security and tests | Part of every phase, with a final review | The secret canary test covers every new output, error and file |

The plan was to add database version 6 in phase 6. It turned out not to be needed, see the result of that phase.

Incremental results are never stored with a secret. A cached result is only used if the content, the rules, the configuration and the program version are all the same.

### Installing the command

`leaklens-cli.exe` is a second launcher with a console in the same installation. A small `leaklens.cmd` in a folder of its own gives the short name. For other systems and CI there is a `.zip` with the `.jar` files, which needs Java 21. The changes to the installer and the Store package can only be verified on Windows.

### Result of phase 2a

- Findings of a new scan name their rule, column and identifier. The end of a match is left out on purpose, because it would reveal the length of the credential.
- Selecting a file type was not enough: 19 of 41 usual ways to write a password in the new types were not understood at first. The parser now knows them, and only uses these patterns for the new types.
- Measured with eight public packages (Go, Rust, Ruby, Python and JavaScript): with the types of the desktop application, all 813 findings are the same as in 2.1.1. The longer list examines 12,182 files instead of 10,091 and reports 39 more findings, mostly keys and passwords in tests and documentation.
- `id_rsa`, `id_dsa`, `id_ecdsa` and `id_ed25519` were added to the list.
- `FileSource` is left for phase 3, when there is a second source.

### Result of phase 2b

- `scan`, `version` and `help` work with text, JSON and SARIF. The [guide](COMMAND_LINE.md) describes the options and exit codes.
- `--exclude` was added now instead of in phase 4, because it is the way to accept a file that is too large.
- The command line needs none of the libraries of the desktop application. The `.zip` contains only the `.jar` and two small start scripts.
- `leaklens-cli.exe` in the Windows installer was added in the last phase.
- Java ends with code 1 if it cannot start at all. The number cannot be changed, so the guide mentions it.

### Result of phase 3

- `scan --staged` and a hook file work with real commits: partly staged files, `-a`, selected files, renames, deletions, merges, linked worktrees and SHA-256 repositories.
- `FileSource` was not needed. `StagedCheck` shares the analysis and the scoring with a normal scan, and both return a `CheckReport`.
- A file that was renamed from an excluded folder or an unsupported type counts as new. Otherwise a credential could get into the project in two steps.
- Submodules are refused. Whether their Git folder really belongs to them is only written in the configuration of Git, which LEAKLENS does not trust.
- A `hooks` folder that is a link is now accepted, because LEAKLENS never uses it. Other links are still refused.
- Measured in Linux: 0.5 seconds for one staged file and 7 seconds for 12,000.

### Result of phase 4

- Everything in the example above works as described in the [guide](CONFIGURATION.md). `leaklens baseline` was added to create the baseline.
- RE2/J alone does not prevent a slow pattern. One search for each match can read the file to its end, so 16,000 characters needed 6 seconds and the time grew with the square of the length. Each rule therefore also has a time limit for each file.
- A custom rule could have hidden a built-in finding by matching the same text. It now only replaces one with the same value that is not more serious. Otherwise both are reported.
- An expired suppression is not covered by the baseline, and `leaklens baseline` does not accept it either.
- With `--staged`, the baseline is not used at all. Everything that is reported there is new.
- RE2/J names a third library, JSpecify, which only contains annotations. It is left out.

### Result of phase 5

- The [extension](../vscode/README.md) starts Java directly, without a command shell, and reads the JSON report. It has no libraries. TypeScript, the packaging tool and the test tool of VS Code are only used to build it.
- A project cannot choose the program that the extension starts. It is not active in a workspace that is not trusted.
- The Windows build starts a real VS Code with the extension and the packed command line.
- The [guide for builds](CONTINUOUS_INTEGRATION.md) lists what was tried and what was not. The upload to code scanning was not.

### Result of phase 6

- [Developer Mode](USER_GUIDE.md#use-developer-mode) shows new, existing, resolved and suppressed findings, the coverage and the exposure in the Git history.
- The database did not change. The baseline of the project already says which findings are old, and then the desktop application, the command line and a build always agree. A history can still be opened by 2.1.1.
- An old finding whose file is left out now is "not checked" and not "resolved". The command line made that mistake too, and says it correctly now.
- LEAKLENS prepares a suppression but does not write it to `.leaklens.yml`. It only writes the baseline, after a question.
- Opening a file in an editor was only tested up to the command that is started. The publisher tried it on Windows 11 before version 2.2.0.

### Result of phase 7

- Half of the time of a scan was one pattern that was tried at every character. It is now only tried in lines that can match. On 31,000 files of Python, Ruby, JavaScript and Go and on 1.2 million random texts, old and new code found exactly the same. Real projects need about half of the time, and an invented one with 50,000 files needs 4 to 8 seconds instead of 15.
- `--incremental` only remembers files in which nothing was found at all, as keyed hashes. Anything with a finding is searched again, so nothing about a credential is stored. The command line keeps this in the user's cache folder, and Developer Mode only in memory.
- One file of 5 MB with 180,000 passwords gave a report of 282 MB. There is now a limit, and a scan that reaches it is incomplete.
- The screen New Scan said "No potential credentials found" although files could not be read. That is corrected. The history does not store the reason why a file was skipped, so PDF reports now say that nothing was found "in the files that were scanned".
- Reports name the other places of the same credential.
- The time limit for a whole scan was left out. A build system has its own, and every single file is limited already.

### Result of phases 8 and 9

The review compared every point of the request with the code and the tests.

| Requirement | Result |
|---|---|
| Local, no uploads, no provider contacted | No code opens a network connection |
| No secrets saved or shown | `SecretCanaryTest` and a new test for every command look for credentials, their hashes and other forms |
| Protected correlation | HMAC with a random key. Files in a project never contain anything that comes from a credential |
| Nothing of a project is run | Files are only read. The only programs started are Git, an editor and what opens reports and folders |
| History is never rewritten, project files never changed | The only file that is written is the baseline, on request |
| Hostile projects | **Found and corrected:** the name of a file could contain a command that Azure DevOps or GitHub runs when it is in a log |
| Limits | Twelve hostile files of 5 MB needed at most 2.1 seconds each |
| Libraries | A build tool of the extension used a version of `minimatch` with a known weakness. It is replaced, and `npm audit` finds nothing. The Java libraries could not be compared with a list of weaknesses automatically |
| Its own repository | 31 findings. Each one was looked at: all are invented values or false alarms |

`leaklens-cli.exe` is in the installer and in the Store package. A Windows job builds both, installs them, uses the command with a repository and removes them.

## 4. What this will not do

- It will not rewrite history, change files, install hooks by itself, contact a provider or open a network connection.
- A pre-commit check can be skipped with `git commit --no-verify`. CI is the check that counts.
- A pull request can change `.leaklens.yml` too. The CI guide will explain how to require a review for that file.

## 5. Decisions

### 1. How a suppression or baseline entry recognises its finding

These files are committed, so everyone with the repository can read them.

| Option | Advantage | Disadvantage |
|---|---|---|
| **A. Place (recommended):** rule, file, variable name and position among equals | Contains nothing that comes from the secret. Works for everyone without setup | A different secret in the same place stays suppressed in a full scan |
| B. HMAC with a team key | Exact | Everyone and every CI server needs the key. Pull requests from forks do not get it |
| C. HMAC with a key in the repository | Exact, without setup | Anyone with the file can test guesses for a weak password, even after it was removed from the code |

With A, `--staged` limits the disadvantage: a changed value is noticed by comparing with `HEAD` in memory, and a baseline entry then no longer covers it. A suppression still does, until it expires.

### 2. Two new libraries

`CONTRIBUTING.md` asks for agreement first.

- **SnakeYAML Engine** reads YAML and does not create arbitrary Java objects. Java has no YAML support.
- **RE2/J** runs custom patterns in time proportional to the length of the text, so a hostile pattern cannot hang a scan. It does not support look-around, which is why the built-in patterns stay as they are.

A JSON schema validator is also added for tests only. JSON and SARIF are written without a library.

### 3. More file types by default

Proposed: `go`, `rb`, `php`, `cs`, `kt`, `kts`, `scala`, `groovy`, `gradle`, `swift`, `rs`, `c`, `h`, `cpp`, `hpp`, `jsx`, `tsx`, `mjs`, `cjs`, `vue`, `sh`, `bash`, `ps1`, `psm1`, `bat`, `cmd`, `tf`, `tfvars`, `toml`, `ini`, `cfg`, `conf`, `sql`, `md`, `html`, `pem`, `key`, and the names `Dockerfile`, `.npmrc`, `.netrc` and `.pypirc`.

This applies to the command line. The desktop application keeps the user's saved file types and offers the longer list, because a sudden change would make old and new scans hard to compare. More types can also mean more false alarms, so they are measured before the list is final.
