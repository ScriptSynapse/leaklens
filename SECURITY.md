# Security policy

## Supported versions

Only the newest [release](https://github.com/ScriptSynapse/leaklens/releases) receives corrections.

## Report a vulnerability

Please do not describe a vulnerability in a public issue.

Open the [Security page](https://github.com/ScriptSynapse/leaklens/security) of this repository and select **Report a vulnerability**. Only the maintainer can read the report. If that button is missing, open an issue that says only that you would like to report a vulnerability, without any details.

Useful information is:

- The version, which is shown at the bottom of the sidebar
- What you did, what happened, and what you expected
- A small invented project that shows the problem

**Never send real credentials**, a real `leaklens.db` or a `fingerprint.key`.

This is a free project by one person, so there is no guaranteed response time and no reward.

## What counts

Examples of vulnerabilities:

- A detected value in the database, a report, a message, the console or a file that LEAKLENS leaves behind
- A scanned project or repository that starts a program, leaves the chosen folder, or makes the computer unusable
- A network connection opened by LEAKLENS
- A credential that is still in the examined files or history, but is recorded as absent

Not vulnerabilities, but welcome as normal issues:

- A credential that was not detected, or a false alarm
- Access by someone who already controls your Windows account. That person can read your projects directly

The [technical documentation](docs/TECHNICAL_DOCUMENTATION.md#11-security) explains the security design.
