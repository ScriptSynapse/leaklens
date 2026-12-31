# Microsoft Store packaging

How the MSIX package is built, what was checked, and what is still open.

**Status:** version 2.1.1 is [in the Microsoft Store](https://apps.microsoft.com/detail/9NFW62029HNP). It was installed from there and started on the publisher's computer. Updating through the Store and uninstalling are still open.

## Why MSIX

| Option | Assessment |
|---|---|
| **jpackage and `makeappx`** | Chosen. The same program folder that the installer uses is packed, with one readable manifest. Works from a script |
| MSIX Packaging Tool | Records what an installer does on a clean computer. Useful without access to the source, but harder to repeat |
| Windows Application Packaging Project | Needs Visual Studio, and adds nothing for a Java program |
| Submitting the `.exe` | Possible, but policy 10.2.9 then needs a paid certificate for it and every program file in it |

Microsoft signs MSIX packages after certification, and delivers updates.

## Structure

```mermaid
flowchart LR
    A["build-installer.ps1"] --> B["Program folder<br/>LEAKLENS.exe, app, bin, runtime"]
    B --> C["build-msix.ps1"]
    D["AppxManifest.xml"] --> C
    E["IconMaker"] --> C
    C --> F["LEAKLENS-version.msix"]
```

| Property | Value |
|---|---|
| Version | `<version>` from `pom.xml` and `.0`. The Store reserves the fourth number |
| Architecture | x64 |
| Windows | 11 or later (10.0.22000) |
| Java | Included, only the needed parts |
| Command line | From version 2.2.0: `leaklens-cli.exe`, which Windows starts with `leaklens` |
| JavaFX and SQLite | Included. Their libraries are in `bin`, so nothing is unpacked elsewhere |
| Git | **Not included.** LEAKLENS uses the installed Git. Without it, everything except investigations works |
| Capabilities | Only `runFullTrust` |
| Services, startup tasks, network access | None |

`runFullTrust` is needed by every classic desktop program. Partner Center asks for the reason. A true answer is: *"LEAKLENS is a Java desktop program. It reads source code folders that the user selects and starts the Git program that the user has installed. It needs no administrator rights and opens no network connections."*

## User data

| | `.exe` | Microsoft Store |
|---|---|---|
| Folder | `%LOCALAPPDATA%\LEAKLENS` | `%LOCALAPPDATA%\Packages\<package>\LocalState` |
| Update | Data is kept | Data is kept |
| Uninstall | Data is kept | **Windows deletes the data** |

The Store edition does not use the folder of the `.exe`. There, Windows would store new files of the package somewhere else but change existing files in place, which could separate a database from its journal. `DataFolder.ofStore` recognises the edition by the name of its program folder. The first start copies the history of the `.exe` edition, if there is one. Afterwards the two are independent.

## Build

You need everything from the [installation guide](INSTALLATION.md#build-the-installer-yourself), and `makeappx.exe` from the Windows SDK. The SDK does not have to be installed: the package [Microsoft.Windows.SDK.BuildTools](https://www.nuget.org/packages/Microsoft.Windows.SDK.BuildTools) is a `.zip` file that contains it. The version in `pom.xml` must not end in `-SNAPSHOT`.

```powershell
powershell -ExecutionPolicy Bypass -File packaging\build-installer.ps1 -WixFolder C:\tools\wix314
```

```powershell
powershell -ExecutionPolicy Bypass -File packaging\build-msix.ps1 -Name "<Name>" -Publisher "<Publisher>" -PublisherDisplayName "<Display name>" -MakeAppx "C:\tools\sdk\makeappx.exe"
```

The three identity values are in Partner Center under **Product management > Product identity**. Copy them exactly. The result is `target\msix\LEAKLENS-<version>.msix`.

## What was checked

On 30 December 2026. The first checks used the invented identity `CN=Test`:

| Check | Result |
|---|---|
| `makeappx pack` (10.0.28000), including its check of the manifest | Passed. 52.3 MB |
| Unpacking again and comparing all 230 files | Identical |
| Program started from a folder named like an installed package | Used `LocalState` and copied the three earlier scans |
| **Package with the real identity:** its 226 program files compared with the released 2.1.1 | Identical |
| **Package with the real identity:** program started from a folder named as Windows will name it | Used `LocalState` and copied the history of the `.exe` edition |
| Installed from the Store on 31 December 2026 | Signed by the Store, version 2.1.1.0. It started, used `LocalState` and copied the 3 scans and 2 cases of the `.exe` edition |
| Updating through the Store, uninstalling | **Not done** |
| Windows App Certification Kit | **Not done** on this computer. Microsoft certified the package |

From version 2.2.0, every change is also tried on GitHub with Windows Server and the identity `CN=Test`: the package is packed, its folder is registered as in option 2 below, `leaklens` is used with a repository, and the package is removed. The window of the program is not opened there.

## Test the package before submitting

Choose one way. Both are for the publisher to do, because the second changes a security setting of Windows.

1. **Package flight (recommended).** LEAKLENS is public, so a [private audience](https://learn.microsoft.com/en-us/windows/apps/publish/publish-your-app/msix/visibility-options) can no longer be chosen. A [package flight](https://learn.microsoft.com/en-us/windows/apps/publish/package-flights) gives an update to a group of testers first. Microsoft signs it, so it is installed exactly as for the public.
2. **Developer Mode.** Turn it on in the Windows settings, then register the folder `target\msix\package` with `Add-AppxPackage -Register AppxManifest.xml`. Turn it off afterwards. In this case the folder has another name, so LEAKLENS uses the usual data folder and not `LocalState`.

Then go through the [installation tests](WINDOWS_INSTALLATION_TESTS.md).

## Known limits

- Only x64. Windows on ARM can probably run it with emulation, which was not tested.
- If Git was installed only for one user and is not on `PATH`, it is not found.
- Text in the Store edition is only in English.

## Sources

- [How packaged desktop apps run on Windows](https://learn.microsoft.com/en-us/windows/msix/desktop/desktop-to-uwp-behind-the-scenes)
- [App package requirements](https://learn.microsoft.com/en-us/windows/apps/publish/publish-your-app/msix/app-package-requirements)
- [App capability declarations](https://learn.microsoft.com/en-us/windows/apps/package-and-deploy/app-capability-declarations)
- [Microsoft Store Policies](https://learn.microsoft.com/en-us/windows/apps/publish/store-policies)
