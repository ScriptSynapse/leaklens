# User guide

This guide shows how to find an exposed credential, fix it and check that it is gone. To install LEAKLENS, see the [installation guide](INSTALLATION.md).

- [Scan a project](#scan-a-project)
- [Understand a finding](#understand-a-finding)
- [Fix it](#fix-it)
- [Record your decision](#record-your-decision)
- [Check your fix](#check-your-fix)
- [Follow what is left](#follow-what-is-left)
- [Save a report](#save-a-report)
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

Deleting the line is not enough. The old value stays in the Git history, where others can still find it.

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

## Save a report

1. Open **Reports** and choose a scan.
2. Choose **PDF** to read or print it, or **CSV** to sort and filter it in Excel.
3. Select **Save report...**.

Reports never contain detected credentials. They do contain file names and the project's folder path, which can include your Windows user name. Your notes are only included if you select **Include my notes**.

## Change the settings

**Settings** lets you choose the theme, file types, skipped folders, largest file size and report folder. New values apply to new scans.

**Reset all settings** asks first and does not affect your scan history. The screen also shows where your data is and which version you have.

## Keyboard shortcuts

| Keys | Action |
|---|---|
| `Ctrl+1` to `Ctrl+8` | Open a screen, in the order of the sidebar |
| `Ctrl+N` | Open New Scan |
| `F5` | Load the open screen again |
| `Tab`, `Enter` and arrow keys | Move, select and choose |

If something does not work, see [troubleshooting](TROUBLESHOOTING.md).
