# LEAKLENS for VS Code

Shows exposed credentials in the Problems panel. The extension only starts the [LEAKLENS command line](https://github.com/ScriptSynapse/leaklens/blob/main/docs/COMMAND_LINE.md) and shows its report. It has no detection of its own and sends nothing over the network.

It is in development and not in the Marketplace.

## Set up

1. Install Java 21 and the LEAKLENS command line.
2. Install the extension: **Extensions**, menu **...**, **Install from VSIX**.
3. Put the folder `leaklens-cli` into `PATH`, or choose it in the setting `leaklens.folder`. A project cannot change that setting.

## Use

Open the Command Palette and choose one of these:

- **LEAKLENS: Scan Workspace**
- **LEAKLENS: Scan Staged Changes**

For a problem, **Quick Fix** offers two actions. One shows what to do. The other copies a suppression for `.leaklens.yml`, which needs a reason from you. Neither of them changes a file.

## Good to know

- A scan reads saved files. Save your changes first. It does not start by itself.
- If a scan is incomplete, the message says so. **Show Details** lists the files that were not examined.
- If a scan fails or is cancelled, the earlier problems stay.
- A file whose own name contains a credential is only listed under **Show Details**.
- The extension does not work in a workspace that you do not trust, because a project can bring its own configuration.
- With Remote or WSL, the command line has to be installed on that computer.

## Build

This needs Node.js 22 or later. Run these commands in the folder `vscode`:

```
npm ci --ignore-scripts
npm test
npm run package
```

`npm run test:vscode` downloads VS Code and tries the extension in it. Set `LEAKLENS_CLI` to the folder `leaklens-cli` first.
