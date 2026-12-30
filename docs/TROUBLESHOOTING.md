# Troubleshooting

## Installing

| Problem | What to do |
|---|---|
| "Windows protected your PC" | The installer has no paid digital signature. Check its SHA-256 value as described in the [installation guide](INSTALLATION.md#install), then select **More info** and **Run anyway** |
| Your company blocks the installer | Ask your IT department. Do not try to work around their rules |
| Files are in use | Close LEAKLENS, then try again |

## Starting

| Problem | What to do |
|---|---|
| LEAKLENS is already open | Only one copy can run at a time. Opening it again shows the window that is already there |
| The database cannot be opened | Close other programs that use `leaklens.db`, such as an SQLite viewer, then select **Try again** |
| The scan history is damaged or empty | If you have a backup, close LEAKLENS and put `leaklens.db` and `fingerprint.key` back together. Otherwise select **Start a new history...** The old files are kept in a folder whose name starts with `set-aside` |
| The database was made by a newer version | Install the newer version again |
| The key is missing, damaged or does not belong to the history | Restore `fingerprint.key` from a backup. Without the original key, LEAKLENS cannot recognise earlier findings, and would report them as gone. You can also select **Start a new history...** |

## Scanning

| Problem | What to do |
|---|---|
| A credential was not found | See what was not scanned in the result of the scan. The file type, folder or size may be excluded in **Settings**. LEAKLENS also has [known limits](../README.md#limits) |
| A harmless value was reported | Set its status to **False Positive**. This also applies in later scans |
| A file was skipped as unreadable | Close the program that uses it, or check that you may open it, then scan again |
| A scan takes very long | Cancel it. Choose a smaller folder, or add large folders to **Folders to skip** |
| Many findings are suddenly "No longer detected" | Check whether that scan covered fewer files, for example because of different options |

## Investigating the Git history

| Problem | What to do |
|---|---|
| Git was not found | Install [Git](https://git-scm.com/downloads), then start LEAKLENS again. Scans work without it |
| "This folder has no Git history" | Choose the top folder of the repository, which contains the folder `.git` |
| The history is stored elsewhere, or borrowed from another folder | LEAKLENS does not read outside the chosen folder. Choose the main folder of the repository, or make a full clone |
| The Git folder contains links | Links are not followed. Make a full clone and choose that |
| The history is damaged or incomplete | Run `git fsck` in the repository to find the problem, or use a fresh clone |
| The result says "Not verified" | Something could not be examined. The overview lists the reasons, such as a clone without the full history. `git fetch --unshallow` downloads the rest |
| More changes, folders, branches or credentials than LEAKLENS can examine | These limits protect your computer from repositories that are made to overload it. If you trust the repository, exclude folders or file types in **Settings**, or use a clone with fewer branches |
| A credential is missing | A value that always had a harmless name stays unknown. See the [limits](../README.md#limits) |
| A closed case is open again | The value came back into the files or the history. The case shows where |

## Reports

| Problem | What to do |
|---|---|
| The report was not saved | It may be open in another program. Close it there, or save under another name |
| Windows cannot open the report | Install a program for PDF or CSV files, or open the folder and choose a program yourself |

## Working on the source code

| Problem | What to do |
|---|---|
| `mvn` is not recognised | Add Maven's `bin` folder to `PATH`, then open a new terminal |
| "LEAKLENS is built with Java 21" | Set `JAVA_HOME` to the JDK 21 folder, then open a new terminal |
| "Unsupported JavaFX configuration" | This warning can appear in VS Code and during tests. It is harmless |
| "WiX was not found" | Unpack WiX 3.14 and pass its folder with `-WixFolder` |
| "Windows needs a version such as 2.0.0" | Installers cannot have a version that ends in `-SNAPSHOT`. Change `<version>` in `pom.xml` |

## Something unexpected went wrong

LEAKLENS shows a message with a **Details** button. The details name the kind of error and the place in the code. They contain no text from your files, so you can copy them into a [bug report](https://github.com/ScriptSynapse/leaklens/issues).
