# Continuous integration

A build can run the [command line](COMMAND_LINE.md) and stop if it finds a credential. This finds a credential after it was pushed, so it is a second check. The [hook](COMMAND_LINE.md#check-every-commit) finds it before the commit.

## Any build system

The build needs Java 21 and the folder `leaklens-cli`. One command is enough:

```
leaklens scan . --format sarif --output leaklens.sarif
```

Let the exit code decide, and do not hide it with `|| true`:

| Code | What the build should do |
|---|---|
| 0 | Continue |
| 1 | Stop. There are findings |
| 2 | Stop. The command or the configuration is not valid |
| 3 | Stop. The scan failed |
| 4 | Stop. The scan is incomplete, so credentials could have been missed |

Codes 0, 1 and 4 come with a report, unless the scan was cancelled. A report never contains a credential, but it says where one is. Treat it as confidential if the project is.

Use a full scan in a build. `--incremental` only helps if a file from an earlier build is kept, and a pull request must not be able to change that file.

## GitHub Actions

Copy [github-actions.yml](examples/github-actions.yml) to `.github/workflows/leaklens.yml` in your repository. It scans every pull request and every push to `main`.

- The example builds version 2.2.0 of the command line from a fixed commit. This takes a few minutes.
- The findings are uploaded to GitHub code scanning. That is free for public repositories. A private one needs GitHub Code Security. Without it, remove the last step and the line `security-events: write`.
- Pull requests from forks are scanned, but GitHub does not let them upload.
- A pull request can change `.leaklens.yml` and the baseline, and the scan uses the changed files. Review those changes like code.

## SARIF

SARIF is a standard format for the results of such tools.

- Every finding has a rule, a place and advice. Critical and high findings are errors, medium ones are warnings, and others are notes.
- Every finding also contains its ID as `leaklensId/v1`.
- The upload step of GitHub adds a fingerprint of its own, a hash of the text that starts at the line of the finding. LEAKLENS never writes anything that comes from a credential, but this step does. It sends the hash to GitHub, which already has the file. Do not upload a report to a place that may not see the code.
- An incomplete scan has `executionSuccessful: false`. Code scanning could still close old findings that this scan did not reach, so look at the exit code as well.
- Suppressed findings and those in the baseline are only counted.

## What was tried

| Part | Tried |
|---|---|
| Command line in GitHub Actions on Windows | Yes, in every build of LEAKLENS |
| Commands of the example on Linux | Yes, by hand |
| The example as a whole in GitHub Actions | Yes, for a [pull request of LEAKLENS itself](https://github.com/ScriptSynapse/leaklens/actions/runs/52987520628) |
| Report against the official SARIF schema | Yes, in the tests |
| Upload to GitHub code scanning | Yes, with a report without findings. How findings look there was not tried |
| GitLab, Azure DevOps, Jenkins and others | No |
