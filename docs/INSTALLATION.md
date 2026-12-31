# Installation guide

LEAKLENS runs on 64-bit Windows 11. The installer includes everything it needs, so you do not have to install Java. Only the section LEAKLENS FORENSICS also needs [Git](https://git-scm.com/downloads), to read the history of a repository.

- [Install](#install)
- [Where things are](#where-things-are)
- [Update](#update)
- [Uninstall](#uninstall)
- [Build the installer yourself](#build-the-installer-yourself)

## Install

### From the Microsoft Store

Open [LEAKLENS in the Microsoft Store](https://apps.microsoft.com/detail/9NFW62029HNP) and select the button to install it. Microsoft has signed this edition, so Windows shows no warning, and the Store updates it. New versions can appear there later than on GitHub.

If you already used the installer's edition, the first start copies its history. Afterwards the two editions are independent, and Windows lists both.

**Uninstalling the Store edition also deletes its history.** Save the reports you want to keep first. **Settings > Open folder** shows where its history is, if you want to copy it.

The rest of this guide is about the installer from GitHub.

### With the installer

1. Download `LEAKLENS-2.2.0.exe` and `LEAKLENS-2.2.0.exe.sha256` from the [latest release](https://github.com/ScriptSynapse/leaklens/releases/latest). If you have the source code, you can also [build them yourself](#build-the-installer-yourself).
2. Check that the installer is unchanged. In the folder with the downloaded files, this command must show the same value as the `.sha256` file:

   ```powershell
   Get-FileHash .\LEAKLENS-2.2.0.exe -Algorithm SHA256
   ```

3. Open the installer. Windows may show **Windows protected your PC**, because the installer has no paid digital signature. If you built it yourself or its SHA-256 value matches, select **More info**, then **Run anyway**.
4. Read and accept the license, then select **Install**. You do not need administrator rights.
5. Open **LEAKLENS** from the desktop or the Start menu.

The first start creates an empty scan history. If you used version 1, LEAKLENS copies its history instead and leaves the original as it is.

## Where things are

| What | Where |
|---|---|
| Program | `%LOCALAPPDATA%\Programs\LEAKLENS` |
| Command line | `%LOCALAPPDATA%\Programs\LEAKLENS\cli` |
| Scan history, settings and key | `%LOCALAPPDATA%\LEAKLENS` |
| Shortcuts | Desktop, and the folder **LEAKLENS** in the Start menu |

Paste a path into the address bar of File Explorer to open it. LEAKLENS is installed only for your Windows account.

To back up your history, close LEAKLENS and copy the folder `%LOCALAPPDATA%\LEAKLENS`. Always keep the database and `fingerprint.key` together.

## Use the command line

From version 2.2.0, the installer also brings the [command line](COMMAND_LINE.md). It is not in `PATH` yet, because the installer does not change your settings:

1. Search for **environment variables** in the Start menu and open **Edit environment variables for your account**.
2. Select **Path**, then **Edit**, then **New**, and enter `%LOCALAPPDATA%\Programs\LEAKLENS\cli`.
3. Open a new terminal and run `leaklens version`.

After uninstalling, remove the entry again. The edition from the Microsoft Store needs none of this: Windows makes `leaklens` available itself.

## Update

Close LEAKLENS and run the newer installer. It replaces the program and keeps your history and settings.

Version 2.2.0 uses the history of 2.1.1 as it is. Coming from an older version, the first start upgrades your history. It saves a copy first, for example `leaklens-backup-v2.db` for the history of version 2.0.0. An older version cannot open an upgraded history. To go back, uninstall LEAKLENS, install the older version, and replace `leaklens.db` with the copy.

## Uninstall

1. Close LEAKLENS.
2. Open **Settings > Apps > Installed apps** in Windows.
3. Find **LEAKLENS**, open its menu and select **Uninstall**.

This removes the program and its shortcuts, but keeps your history, so it is there if you install LEAKLENS again. To delete your history too, delete the folder `%LOCALAPPDATA%\LEAKLENS`. This cannot be undone.

If you still have the folder `.leaklens` from version 1 in your user folder, LEAKLENS copies that history again the next time it starts without its own.

## Build the installer yourself

You need Windows and:

- [JDK 21](https://adoptium.net/temurin/releases/?version=21), with `JAVA_HOME` pointing to it
- [Maven 3.9 or later](https://maven.apache.org/download.cgi), with its `bin` folder on `PATH`
- [WiX 3.14](https://github.com/wixtoolset/wix3/releases), unpacked from `wix314-binaries.zip` into a folder of its own. Java 21 needs WiX 3, not a later version

Run this in the project folder, with your own WiX folder:

```powershell
powershell -ExecutionPolicy Bypass -File packaging\build-installer.ps1 -WixFolder C:\tools\wix314
```

The script runs all tests, then builds the installer and its SHA-256 file in `target\installer`. `-ExecutionPolicy Bypass` lets this one script run without changing your Windows settings.

| Option | Purpose |
|---|---|
| `-WixFolder` | The folder that contains `candle.exe` and `light.exe` |
| `-Maven` | The full path of `mvn.cmd`, if Maven is not on `PATH` |
| `-SkipTests` | Builds without running the tests |
| `-Development` | Also accepts a version that ends in `-SNAPSHOT`. Only for a test computer, because it replaces an installed release |

For a new version, change `<version>` in `pom.xml` first. It must be three numbers, such as `2.2.0`.

While `<version>` ends in `-SNAPSHOT`, LEAKLENS keeps its data in `%LOCALAPPDATA%\LEAKLENS-dev`. A version in development therefore never changes your real history.
