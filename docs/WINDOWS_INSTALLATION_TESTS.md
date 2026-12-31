# Windows installation tests

What was tested for version 2.1.1 on 30 December 2026, and what still needs a person.

**There was no clean Windows 11.** The computer has Windows 11 Home, build 26320, a preview version, with JDK 21, Git and LEAKLENS 2.1.0 installed. Windows Sandbox is not part of the Home edition. Most checks therefore used the program from the installer in its folder, with invented user folders.

Afterwards the publisher installed 2.1.1 on this computer and reported that everything works. Single steps were not recorded. What Windows showed afterwards was checked separately, and is marked **Installed** below.

On 31 December 2026, LEAKLENS was installed from the [Microsoft Store](https://apps.microsoft.com/detail/9NFW62029HNP) on the same computer, and the `.exe` edition was uninstalled.

| Result | Meaning |
|---|---|
| Checked | Done with the packaged program from a 2.1.1 build |
| Automated test | Done by a test, but not with the packaged program |
| Installed | Confirmed on the computer after the publisher installed 2.1.1 |
| 2.1.0 only | The publisher installed 2.1.0 by hand and reported no problems. Single steps were not recorded |
| Open | Not done |

| # | Test | Result |
|---|---|---|
| 1 | Installation | Installed. Listed once as 2.1.1, with both shortcuts. The program is identical to the tested build |
| 2 | First launch | Checked. The window opened after 4 to 16 seconds on a busy computer |
| 3 | Java runtime included | Checked. The program loaded its own Java, and 50 libraries from its folder `bin`. Java was not removed from the computer, so a clean computer is still needed as proof |
| 4 | Startup | Checked |
| 5 | Database is created | Checked for the Store layout. Otherwise automated test |
| 6 | Fingerprint key is created | Automated test, including its permissions |
| 7 | Scan of a local project | Automated test |
| 8, 9 | Git repository and history | Checked. 9 commits and 2 credentials, as expected |
| 10 | Forensic screens | Checked for overview, closure and saved cases. The others with 2.1.0 |
| 11, 12 | CSV and PDF | Installed. The publisher saved one scan in both formats. The files and the entries in the history were checked |
| 13 | Restart | Checked. Scans and cases were still there |
| 14 | Existing data is kept | Checked with data of 2.1.0. Three scans and two cases stayed, and a backup was made |
| 15 | Update of an installed version | Installed. 2.1.0 is no longer listed, and the first start upgraded the real history and saved a backup |
| 16 | Uninstall | Installed. The `.exe` edition is gone with its shortcuts, and its 3 scans and 2 cases are still there. Installing it again afterwards, and uninstalling the Store edition, were not tried |
| – | Microsoft Store | Installed. Signed by the Store. It started and copied the 3 scans and 2 cases of the `.exe` edition |
| – | Lost key | Checked. LEAKLENS explained it, created no other key, and worked again once the key was back |
| – | Network | Checked. 61 samples while the program ran, without any TCP or UDP connection of LEAKLENS or Git |
| – | Files outside its folders | Checked. Nothing stayed in the user folder. In the temporary folder, only the usual empty folder of Java |
| – | Administrator rights, services | Checked in the build settings. It is installed for one user, without services |

## To do by hand

Best on a second computer or a virtual machine without Java and Git. First for the `.exe`, then for the Store package.

- [ ] It installs without administrator rights
- [ ] LEAKLENS opens from the Start menu, with the right icon
- [ ] A scan of a folder shows findings
- [ ] Without Git, **Exposure Overview** explains that Git is missing. After installing Git, it works
- [ ] A PDF and a CSV report can be saved and opened
- [ ] After closing and opening, the scan is still there
- [ ] Settings are kept
- [ ] The new version installs over 2.1.0, is listed once, and shows the earlier scans
- [ ] **Settings > Open folder** opens the data folder
- [ ] After uninstalling, the program and its shortcuts are gone
- [ ] `.exe`: the history is still there after installing again
- [ ] Store: the history of the `.exe` edition was copied at the first start
- [ ] Store: the history is gone after uninstalling, as the privacy policy says
