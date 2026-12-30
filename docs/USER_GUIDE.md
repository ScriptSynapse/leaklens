# User guide

This guide shows how to find an exposed credential, fix it and check that it is gone. To install LEAKLENS, see the [installation guide](INSTALLATION.md).

- [Scan a project](#scan-a-project)
- [Understand a finding](#understand-a-finding)
- [Fix it](#fix-it)
- [Record your decision](#record-your-decision)
- [Check your fix](#check-your-fix)
- [Follow what is left](#follow-what-is-left)
- [Investigate the Git history](#investigate-the-git-history)
- [Close a case](#close-a-case)
- [Save a report](#save-a-report)
- [Use Developer Mode](#use-developer-mode)
- [Change the settings](#change-the-settings)
- [Keyboard shortcuts](#keyboard-shortcuts)

## Scan a project

1. Open **New Scan**.
2. Select **Browse...** and choose the project's folder.
3. Select **Start scan**.

![Result of a scan with the number of findings for each severity](screenshots/new-scan.png)

LEAKLENS only reads the files. It never changes, runs or uploads them. You can use other screens while it works, or select **Cancel scan**. A cancelled scan saves no findings.

The result also shows what was not scanned. Look at it before you decide that a project is clean.

To scan other file types, folders or sizes just once, select **Use different options for this scan**.

## Understand a finding

Select **View findings**, then a finding.

![Findings next to the details of the selected one](screenshots/findings.png)

| Part | Meaning |
|---|---|
| Score and severity | How urgent it is, from 0 to 100. The list of reasons explains the score |
| Confidence | How certain LEAKLENS is that this is a credential |
| Masked value | Only the public start of a known format, such as `ghp_`. LEAKLENS does not store the credential, so open the file to see it |
| ID | A short code that stays the same in every scan and report |
| Recommended steps | What to do about this type of credential |

A finding is a suspicion, not proof. LEAKLENS never tests whether a credential works.

Use the lists above the findings to show one scan, type, severity or status. **Clear filters** shows everything again.

## Fix it

Follow the recommended steps. For most credentials they come down to this:

1. **Replace** the credential where it was created, so the old value stops working.
2. **Move** the new value out of the code, for example into an environment variable.
3. **Check** whether someone has used the old one.

Deleting the line is not enough. The old value stays in the Git history, where others can still find it. You can [check the history](#investigate-the-git-history) with LEAKLENS.

## Record your decision

Set the status, add a note if you like, and select **Save**.

| Status | Use it when |
|---|---|
| Open | Nobody has looked at it yet |
| Under Review | You are working on it |
| Resolved | The credential was replaced and removed from the code |
| Accepted Risk | You know about it and have decided to keep it |
| False Positive | It is not a real credential |

Your decision also applies in later scans, as long as the same secret is in the same file. Do not paste credentials into notes. LEAKLENS refuses the ones it recognises, but it cannot recognise all of them.

## Check your fix

Scan the folder again, then select **Compare with previous**.

![Changes between two scans](screenshots/comparison.png)

| Change | Meaning |
|---|---|
| New | It was not in any earlier scan |
| Recurring | It had disappeared, and is back |
| Unchanged | It is still there |
| No longer detected | It is not in this scan. The old credential still has to be replaced |

**Scan History** lists earlier scans. You can open, compare, report or delete them there.

## Follow what is left

**Remediation** follows every exposure through all scans.

![Exposures with their status in all scans](screenshots/remediation.png)

Two numbers deserve attention:

- **Found after resolving:** you marked it as Resolved, but it is still in the code or came back.
- **Gone, but not closed:** it is no longer in the code, but its status is still open. Check that it was replaced, then mark it as Resolved.

**Activity** shows your earlier decisions.

## Investigate the Git history

A scan only looks at the current files. If your project uses Git, the section **LEAKLENS FORENSICS** in the sidebar also looks at every earlier version. This needs [Git](https://git-scm.com/downloads).

1. Open **Exposure Overview**.
2. Select **Browse...** and choose the top folder of the repository, which contains the folder `.git`.
3. Select **Investigate**.

![Credentials that were found in the files and history of a repository](screenshots/exposure-overview.png)

LEAKLENS only reads the repository. Most investigations take seconds, and a very long history can take a few minutes. Choose a credential here, and the other five screens show it too.

**Exposure Replay** goes through the commits that changed where the credential is. Use **Next** and **Previous**, or **Play**.

![One commit in the history of a credential](screenshots/exposure-replay.png)

**Secret Lineage** shows the commits, files, branches and other credentials that it is connected with. Select an element to see its evidence.

**Blast Radius** shows how far it spread inside the repository, from 0 to 100. Select a factor to see its evidence.

![Score for the spread of a credential, with its factors](screenshots/blast-radius.png)

Keep in mind what an investigation can show:

- It covers your copy of the repository, not the server, forks or the copies of other people.
- It shows where a credential was. It cannot show whether anyone outside saw or used it.
- If something could not be examined, the result says so. LEAKLENS then says "Not verified" and never "absent".
- Names, email addresses and dates come from the commits. Whoever creates a commit can choose them freely.

## Close a case

LEAKLENS opens a case for every credential that an investigation finds. **Remediation Closure** leads you through it.

![Steps to close the case of a credential](screenshots/remediation-closure.png)

1. Select **Start investigating**, and find out what the credential gives access to.
2. Replace it at the service it belongs to, then select **I have rotated it**. **Only you can know this**, because LEAKLENS never contacts the service.
3. Remove the old value from your files, and select **Investigate again**.
4. Decide about the Git history:
   - Clean it with a tool of your choice, then investigate again. This rewrites commits, so agree on it with everyone who uses the repository.
   - Or leave it, and give the reason. The case is then shown as "Closed, history remains".
5. Select **Close case**.

If it was never a real credential, select **Not a real credential** and give the reason. A closed case opens again by itself if a later investigation finds that the value came back.

**Exposure Casebook** keeps the evidence, your notes and everything that was done. You can save a case as a PDF or CSV report there. Your notes, and names and email addresses from commits, are only included if you choose that.

## Save a report

1. Open **Reports** and choose a scan.
2. Choose **PDF** to read or print it, or **CSV** to sort and filter it in Excel.
3. Select **Save report...**.

Reports never contain detected credentials. They do contain file names and the project's folder path, which can include your Windows user name. Your notes are only included if you select **Include my notes**.

## Use Developer Mode

**Developer Mode** is for a project that you are working on. It is in development and not part of a release yet. It checks the project exactly like the [command line](COMMAND_LINE.md), with its [.leaklens.yml](CONFIGURATION.md) and baseline. It examines more file types than **New Scan** and saves nothing in your scan history.

Choose the folder and select **Check**. After a change, select **Check again**.

| State | Meaning |
|---|---|
| New | Not in the baseline. Without a baseline, every finding is new |
| Existing | In the baseline, and still exposed |
| Resolved | In the baseline, but no longer in the examined files. Replace the credential anyway if you have not |
| Suppressed | Accepted in `.leaklens.yml` |
| Not checked | In the baseline, but its file or rule is left out now. It may still be there |

If the same credential is in other places, the details list them. Replace it in all of them.

The line below the numbers says what was examined. If it says **Incomplete**, credentials could be in the files that it names.

Select a finding to see the reason, the steps and these actions:

- **Open file** shows the line in Visual Studio Code if it is installed, and otherwise the file in Notepad. LEAKLENS never runs a file of the project.
- **Copy suppression** prepares an entry for a false alarm, with your reason and an optional last day. Paste it into `.leaklens.yml`. LEAKLENS does not change that file.
- **Replay history** opens the credential in LEAKLENS FORENSICS. It needs an investigation, which **Investigate Git history** starts. The investigation is saved, and uses the file types from your settings. A finding that it did not cover is shown as **Unknown**.

**Update baseline** writes all findings to the baseline of the project, after you confirm. It is the only file that LEAKLENS creates in a project.

## Change the settings

**Settings** lets you choose the theme, file types, skipped folders, largest file size and report folder. New values apply to new scans.

**Reset all settings** asks first and does not affect your scan history. The screen also shows where your data is and which version you have.

## Keyboard shortcuts

| Keys | Action |
|---|---|
| `Ctrl+1` to `Ctrl+9` | Open a screen, in the order of the sidebar |
| `Ctrl+Shift+1` to `Ctrl+Shift+6` | Open a screen of LEAKLENS FORENSICS |
| `Ctrl+N` | Open New Scan |
| `F5` | Load the open screen again |
| `Tab`, `Enter` and arrow keys | Move, select and choose |

If something does not work, see [troubleshooting](TROUBLESHOOTING.md).
