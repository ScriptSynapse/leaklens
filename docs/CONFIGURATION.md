# Project configuration

The file `.leaklens.yml` in the scanned folder says how `leaklens scan` treats your project. Commit it, so that everyone and every build gets the same result. It is optional, and the desktop application only uses it in [Developer Mode](USER_GUIDE.md#use-developer-mode).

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
    type: api-key
    pattern: "(?P<secret>acme_[a-z0-9]{32})"
severity:
  high-entropy: low
suppressions:
  - id: LL-3A9C21F04B7D
    reason: Example value from the public manual
    expires: 2027-06-30
baseline: .leaklens-baseline.json
```

Check it with `leaklens config validate`. A mistake stops every scan with exit code 2 and names the line. Nothing is ignored silently, and the message never quotes the file.

| Key | Meaning |
|---|---|
| `version` | Always 1. The only key that is required |
| `exclude` | [Patterns](COMMAND_LINE.md#patterns) for files and for folders |
| `scan` | `max-file-size-mb`, from 1 to 20. Larger files make a scan incomplete |
| `fail-on` | Least severe finding that gives exit code 1 |
| `rules` | Your own credential formats |
| `severity` | A severity for all findings of a rule. The score stays visible |
| `suppressions` | Findings that you accept |
| `baseline` | File with the findings that existed before |

`--fail-on` and `--max-file-size` replace the values in the file, and `--exclude` adds to them. `--no-config` ignores the file. With `--staged`, the file is read from the folder too, and not from the staged changes.

## Suppressions

Every finding shows its ID. A suppression needs that ID and a reason, and can have a last day. After that day (UTC), the finding counts again and the output says why.

An ID stands for a **place**: the rule, the file, the name of the value and its position among equal ones. It contains nothing that comes from the credential, so it is safe to commit. The disadvantage is that a different credential in the same place is suppressed as well. So use `expires`, and do not suppress real credentials.

Do not write a credential into the reason.

## Baseline

If a project already has many findings, a baseline lets you start with the new ones:

1. Run `leaklens baseline`. It scans the project and writes `.leaklens-baseline.json`.
2. Add `baseline: .leaklens-baseline.json` to `.leaklens.yml`.
3. Commit both files.

A baseline does not make the old credentials safe. Replace them, then run `leaklens baseline` again. It says how many findings were added and removed, so check that before you commit.

- A baseline is only written after a complete scan, and never replaces a file that is not a baseline.
- Findings whose suppression has expired are left out.
- In a full scan, a changed credential in an old place is not noticed, for the same reason as above. `leaklens scan --staged` does notice it, because it compares the values and does not use the baseline.

## Your own rules

- The identifier starts with `custom.` and uses small letters, digits and hyphens.
- `type` is one of `private-key`, `cloud-access-key`, `database-password`, `jwt-signing-secret`, `api-key`, `password`, `authentication-token`, `jwt` and `high-entropy-string`. It decides a part of the score.
- `pattern` is an [RE2 expression](https://github.com/google/re2/wiki/Syntax) with a group `(?P<secret>...)` around the credential. Look-around and references to groups are not supported.
- Obvious placeholders are not reported, as with built-in rules.
- If a built-in rule finds the same value and is not more serious, only your rule is shown. In every other case, both are.
- A rule that needs more than 20 seconds for one file, or matches more than 10,000 times in it, stops the scan with exit code 2.

## What it cannot do

Anyone who can change your project can change this file. So it cannot switch off a rule, show a value, follow links or remove a limit, and a pattern that excludes everything is refused. A changed severity never removes a finding from the report, but it can change the exit code.

It can still exclude and suppress a lot. Every report shows how many files were excluded and how many findings were suppressed or in the baseline. Review changes to `.leaklens.yml` and the baseline like changes to code. For a project that you do not trust, use `--no-config`.
