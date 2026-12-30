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
| The database is damaged | LEAKLENS leaves the file as it is. Close LEAKLENS and rename `leaklens.db` in `%LOCALAPPDATA%\LEAKLENS`. The next start creates an empty history. If you have a backup, copy it there instead |
| The database was made by a newer version | Install the newer version again |
| The fingerprint key is damaged | Restore `fingerprint.key` from a backup. Without the original key, new scans cannot be matched with old findings |

## Scanning

| Problem | What to do |
|---|---|
| A credential was not found | See what was not scanned in the result of the scan. The file type, folder or size may be excluded in **Settings**. LEAKLENS also has [known limits](../README.md#limits) |
| A harmless value was reported | Set its status to **False Positive**. This also applies in later scans |
| A file was skipped as unreadable | Close the program that uses it, or check that you may open it, then scan again |
| A scan takes very long | Cancel it. Choose a smaller folder, or add large folders to **Folders to skip** |
| Many findings are suddenly "No longer detected" | Check whether that scan covered fewer files, for example because of different options |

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
