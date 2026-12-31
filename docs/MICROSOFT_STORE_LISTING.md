# Microsoft Store listing

Text and images for Partner Center. The parts about Developer Mode and the command line are for version 2.2.0 and later.

| Field | Value |
|---|---|
| Store page | https://apps.microsoft.com/detail/9NFW62029HNP |
| Name | LEAKLENS |
| Category | Developer tools |
| Price | Free, without purchases in the app and without advertising |
| Publisher | Paulson Fernandes |
| Privacy policy | `https://github.com/ScriptSynapse/leaklens/blob/main/PRIVACY.md` |
| Support | `https://github.com/ScriptSynapse/leaklens/issues` |
| Website | `https://github.com/ScriptSynapse/leaklens` |
| Copyright | Copyright (c) 2026 Paulson Alex Fernandes |

## Short description

> A free, local-first desktop application for detecting exposed credentials and investigating secret exposure across Git history.

## Description

Policy 10.2.4 requires the note about Git at the beginning.

> Investigating Git history requires Git for Windows, which is not included. Everything else works without it.
>
> LEAKLENS finds passwords, API keys, tokens and other credentials that were left in source code. It explains why each one was reported, helps you decide what to fix first, and follows it until it is dealt with.
>
> SCAN YOUR PROJECTS
> Choose a folder and see possible credentials with their file, line, confidence and risk score. Each score lists its reasons. Compare scans to see what is new and what is no longer detected.
>
> INVESTIGATE GIT HISTORY
> Deleting a password from a file does not delete it from Git. LEAKLENS shows which commits added, moved or removed a credential, which branches and tags lead to it, and which files share it.
>
> FOLLOW UP
> Every credential in a history gets a case. What you state, such as "I have rotated it", and what LEAKLENS verified in your files are always kept apart. If something could not be examined, LEAKLENS says so.
>
> PRIVATE BY DESIGN
> Everything happens on your computer. LEAKLENS opens no network connections, needs no account and collects no telemetry. Detected values are never saved, only a keyed fingerprint and a masked preview.
>
> WHILE YOU DEVELOP
> Developer Mode shows which credentials are new in a project and which ones you already know. The included command line, leaklens, checks a folder or the next Git commit from a terminal.
>
> SHARE SAFELY
> Save PDF and CSV reports that never contain detected values.
>
> GOOD TO KNOW
> No scanner finds every credential, and some findings are false alarms. LEAKLENS does not test whether a credential works, does not revoke it, and cannot tell whether somebody has used it. A risk score is a help for setting priorities, and no proof of an attack.
>
> Uninstalling the Microsoft Store version also deletes its scan history. Save the reports you want to keep first.

## Features

- Scans local source code for passwords, API keys, tokens and private keys
- Explains every risk score
- Investigates Git history, including deleted files, branches and tags
- Replays when a credential appeared, moved and disappeared
- Shows how far a credential spread in a repository
- Keeps your statements and verified results apart
- Developer Mode for new, existing and resolved findings of a project
- Command line with a check before each Git commit
- PDF and CSV reports without detected values
- Works offline, without an account

## Search terms

At most seven, without prices and names of other products (policy 10.1.3):

1. secret scanner
2. credential scanner
3. source code security
4. git history
5. api key detection
6. password leak
7. developer security

## Images

| Image | Requirement | State |
|---|---|---|
| Screenshots | PNG, at least 1366 × 768 | Ready: six files in [`store`](store), 1830 × 1170 |
| Icon for the listing | PNG, 300 × 300 | Ready: [`icon-300.png`](store/icon-300.png) |
| Icons in the package | 44, 50 and 150 pixels | Created by `build-msix.ps1` |
| Hero image, trailer | Optional | None |

Suggested captions:

| File | Caption |
|---|---|
| `1-dashboard.png` | See at a glance what needs attention |
| `2-findings.png` | Every finding with its score, confidence and location |
| `3-overview.png` | What is still in your files, and what is only in the history |
| `4-replay.png` | Follow a credential from commit to commit |
| `5-radius.png` | How far a credential spread inside the repository |
| `6-closure.png` | What you state and what was verified stay apart |

They show an invented project. Create them again if the program looks different. They are from 2.1.1, so the sidebar does not show **Developer Mode** yet.

## Age rating

Partner Center asks questions and calculates the rating. True answers for LEAKLENS: it is a utility and not a game, and it has no violence, sexual content, gambling, purchases, communication between users, shared location or unrestricted internet access.

The result for version 2.1.1 is 3+.

## Properties

| Question | Answer |
|---|---|
| Accesses personal information | Yes. It reads names and email addresses of commit authors, and keeps them on the computer |
| Data in automatic backups to OneDrive | **No.** The history and its key must not leave the computer |
| Alternate drives, accessibility guidelines | No, because this was not tested |
| Generative AI, purchases, recording of clips | No |

## Notes for certification

> The package has a second program, leaklens-cli.exe. It is the command line, which starts with "leaklens" in a terminal, for example "leaklens version". LEAKLENS needs no account. To test it, open New Scan, choose any folder with source code and start the scan. Exposure Overview needs Git for Windows and a folder that contains a Git repository. runFullTrust is required because LEAKLENS is a Java desktop program that reads folders chosen by the user and starts the installed Git. It needs no administrator rights and opens no network connections.
