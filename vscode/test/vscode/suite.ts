import assert from 'node:assert/strict';
import { execFileSync } from 'node:child_process';
import * as fs from 'node:fs';
import * as path from 'node:path';
import * as vscode from 'vscode';

import type { ScanResult } from '../../src/extension';

/** VS Code calls this function. An error makes the run fail. */
export async function run(): Promise<void> {
    const project = vscode.workspace.workspaceFolders![0]!.uri.fsPath;
    const file = path.join(project, 'my docs', 'a b.yml');
    const uri = vscode.Uri.file(file);
    const scan = async (command = 'leaklens.scan') =>
        (await vscode.commands.executeCommand<ScanResult[]>(command))[0]!;
    const problems = () => vscode.languages.getDiagnostics(uri);

    let result = await scan();
    assert.equal(result.outcome, 'report', result.message);
    assert.equal(result.message, '1 potential credential found.');
    assert.equal(problems().length, 1);
    const problem = problems()[0]!;
    assert.deepEqual([problem.range.start.line, problem.range.start.character], [1, 10]);
    assert.equal(problem.source, 'LEAKLENS');
    assert.ok(!problem.message.includes('sunflower'));
    console.log('Problem shown: ' + problem.message);

    await vscode.window.showTextDocument(uri);
    const actions = await vscode.commands.executeCommand<vscode.CodeAction[]>(
        'vscode.executeCodeActionProvider', uri, problem.range);
    const copy = actions.find(item => item.command?.command === 'leaklens.copySuppression');
    assert.ok(copy?.command && actions.some(item => item.command?.command === 'leaklens.showAdvice'));
    await vscode.commands.executeCommand(copy.command.command, ...copy.command.arguments!);
    assert.match(await vscode.env.clipboard.readText(), /- id: LL-[0-9A-F]{12}\n {4}reason: ""/);

    // A scan that fails says nothing about old problems, so they stay.
    const config = path.join(project, '.leaklens.yml');
    fs.writeFileSync(config, 'version: 2\n');
    result = await scan();
    assert.equal(result.outcome, 'failed');
    assert.match(result.message, /\.leaklens\.yml, line 1/);
    assert.equal(problems().length, 1);
    fs.rmSync(config);

    execFileSync('git', ['add', '.'], { cwd: project });
    result = await scan('leaklens.scanStaged');
    assert.equal(result.message, '1 new potential credential found.');

    fs.writeFileSync(file, 'name: x\n');
    result = await scan();
    assert.equal(result.message, 'No potential credentials found.');
    assert.equal(problems().length, 0);

    fs.writeFileSync(path.join(project, 'large.yml'), 'x'.repeat(6_000_000));
    result = await scan();
    assert.match(result.message, /^The scan is incomplete/);
    console.log('All checks in VS Code passed.');
}
