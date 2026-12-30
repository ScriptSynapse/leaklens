/** Starts a real VS Code with the extension and a project with invented credentials. */

import { execFileSync } from 'node:child_process';
import * as fs from 'node:fs';
import * as os from 'node:os';
import * as path from 'node:path';

async function main(): Promise<void> {
    const cli = process.env.LEAKLENS_CLI;
    if (!cli) {
        throw new Error('Set LEAKLENS_CLI to the folder leaklens-cli.');
    }
    const { runTests } = await import('@vscode/test-electron');
    const root = fs.realpathSync.native(fs.mkdtempSync(path.join(os.tmpdir(), 'll-')));
    try {
        const project = path.join(root, 'my project');
        fs.mkdirSync(path.join(project, 'my docs'), { recursive: true });
        fs.mkdirSync(path.join(project, '.vscode'));
        // A project must not be able to choose the program.
        fs.writeFileSync(path.join(project, '.vscode', 'settings.json'),
            JSON.stringify({ 'leaklens.folder': project }));
        fs.writeFileSync(path.join(project, 'my docs', 'a b.yml'), 'name: x\npassword: sunflower\n');
        execFileSync('git', ['init', '-q'], { cwd: project });

        const user = path.join(root, 'user');
        fs.mkdirSync(path.join(user, 'User'), { recursive: true });
        fs.writeFileSync(path.join(user, 'User', 'settings.json'), JSON.stringify({
            'leaklens.folder': path.resolve(cli), 'telemetry.telemetryLevel': 'off', 'update.mode': 'none'
        }));
        await runTests({
            version: process.env.VSCODE_VERSION ?? 'stable',
            extensionDevelopmentPath: path.resolve(__dirname, '../../..'),
            extensionTestsPath: path.join(__dirname, 'suite.js'),
            launchArgs: [project, '--user-data-dir', user, '--disable-extensions', '--disable-workspace-trust']
        });
    } finally {
        fs.rmSync(root, { recursive: true, force: true, maxRetries: 10, retryDelay: 500 });
    }
}

main().catch(error => {
    console.error(error);
    process.exit(1);
});
