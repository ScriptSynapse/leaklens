# Privacy policy of LEAKLENS

Valid from version 2.1.1. Last changed on 31 December 2026.

LEAKLENS is a free Windows program that looks for credentials in folders you choose. It works on your computer only. **The publisher receives no data from it.**

## What LEAKLENS processes

| Data | When | Saved? |
|---|---|---|
| Contents of files in the folder you choose | During a scan or investigation | No |
| Old file versions in the Git history of that folder | During an investigation | No |
| Detected credentials | During a scan or investigation | No. Only a keyed fingerprint and a masked preview such as `ghp_••••••••` are saved |
| Paths of folders and files, branch and tag names, line numbers and commit identifiers | When something is found | Yes |
| Names and email addresses of commit authors, and commit times | When a commit is evidence for a finding | Yes. Commit messages are not |
| Your decisions, notes and settings | When you save them | Yes |

Names of files and branches are saved as they are. If such a name contains personal data or a credential, it is saved too.

## Where it is saved

Everything is saved on your computer, for your Windows account:

- Installed with the `.exe`: `%LOCALAPPDATA%\LEAKLENS`
- Installed from the Microsoft Store: in the private folder that Windows creates for the app
- The command line with `--incremental`: a file for each project in `%LOCALAPPDATA%\leaklens-cli`, with keyed hashes of files in which nothing was found. It contains no names and no findings
- A baseline: in the project, if you create one. It contains the places of findings, and nothing that comes from a credential
- Reports: where you save them. They contain names and addresses of commit authors only if you select that

The saved data is not encrypted. Anyone who can use your Windows account can read it.

## What leaves your computer

Nothing. LEAKLENS opens no network connections. It has no account, no advertising, no telemetry, no crash reports and no check for updates. It never contacts the service that a credential belongs to.

If you share a report or a copy of the database, you decide who receives it.

## Other software

- To read a Git history, LEAKLENS starts the Git program that you installed. It switches off Git's network access for this.
- Opening a report starts the program that you use for such files. **Open file** starts VS Code or Notepad.
- If you get LEAKLENS from the Microsoft Store, Microsoft processes data about the download and may show the publisher statistics or crash data that Windows collects. This is described in the [Microsoft Privacy Statement](https://privacy.microsoft.com/privacystatement). Downloads from GitHub are covered by the [GitHub Privacy Statement](https://docs.github.com/site-policy/privacy-policies/github-general-privacy-statement).

## Delete your data

- One scan: delete it on the **Scan History** screen. Investigations and cases cannot be deleted one by one. Backups still contain a deleted scan.
- Everything: close LEAKLENS and delete the folder that **Settings > Open folder** shows.
- Backups named `leaklens-backup-...` and folders named `set-aside-...` are in the same folder. Reports have to be deleted where you saved them.

**When you uninstall:** the `.exe` version leaves your history on the computer, so you can use it again. The Microsoft Store version is removed together with its history.

## Children

LEAKLENS is a tool for people who work with source code. It is not directed at children and does not knowingly process their data.

## Questions and changes

Ask questions as an [issue on GitHub](https://github.com/ScriptSynapse/leaklens/issues). Issues are public, so leave out personal data. Changes to this policy are visible in the [history of this file](https://github.com/ScriptSynapse/leaklens/commits/main/PRIVACY.md).
