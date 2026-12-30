import * as vscode from 'vscode';

import { findProgram, run } from './program';
import { clean, Finding, idIn, pathParts, problemText, Report, summary, suppressionFor, toOutcome } from './report';

const SOURCE = 'LEAKLENS';
const RULES = vscode.Uri.parse('https://github.com/ScriptSynapse/leaklens/blob/main/docs/COMMAND_LINE.md');

/** What a command returns, for tests. */
export interface ScanResult {
    readonly folder: string;
    readonly outcome: 'report' | 'cancelled' | 'failed';
    readonly message: string;
}

export function activate(context: vscode.ExtensionContext): void {
    const scanner = new Scanner();
    context.subscriptions.push(scanner,
        vscode.commands.registerCommand('leaklens.scan', () => scanner.scan(false)),
        vscode.commands.registerCommand('leaklens.scanStaged', () => scanner.scan(true)),
        vscode.commands.registerCommand('leaklens.showAdvice', (id: string) => scanner.showAdvice(id)),
        vscode.commands.registerCommand('leaklens.copySuppression', copySuppression),
        vscode.languages.registerCodeActionsProvider({ scheme: 'file' }, new Actions(),
            { providedCodeActionKinds: [vscode.CodeActionKind.QuickFix] }));
}

class Scanner implements vscode.Disposable {

    private readonly problems = vscode.languages.createDiagnosticCollection('leaklens');
    private readonly log = vscode.window.createOutputChannel(SOURCE);
    /** What the last scan of each folder found. */
    private readonly found = new Map<string, readonly Finding[]>();
    private busy = false;

    async scan(staged: boolean): Promise<ScanResult[]> {
        const folders = (vscode.workspace.workspaceFolders ?? [])
            .filter(folder => folder.uri.scheme === 'file');
        if (folders.length === 0) {
            void vscode.window.showWarningMessage('LEAKLENS: Open a folder first.');
            return [];
        }
        if (this.busy) {
            void vscode.window.showInformationMessage('LEAKLENS: A scan is still running.');
            return [];
        }
        this.busy = true;
        try {
            return await vscode.window.withProgress({
                location: vscode.ProgressLocation.Notification,
                title: staged ? 'LEAKLENS is scanning staged changes' : 'LEAKLENS is scanning',
                cancellable: true
            }, async (_progress, token) => {
                const abort = new AbortController();
                const listener = token.onCancellationRequested(() => abort.abort());
                try {
                    const results: ScanResult[] = [];
                    for (const folder of folders) {
                        results.push(await this.scanFolder(folder, staged, folders, abort.signal));
                    }
                    return results;
                } finally {
                    listener.dispose();
                }
            });
        } finally {
            this.busy = false;
        }
    }

    private async scanFolder(folder: vscode.WorkspaceFolder, staged: boolean,
        all: readonly vscode.WorkspaceFolder[], signal: AbortSignal): Promise<ScanResult> {
        const name = folder.uri.fsPath;
        try {
            const setting = vscode.workspace.getConfiguration('leaklens').get<string>('folder', '').trim();
            const program = findProgram(setting, process.env, all.map(item => item.uri.fsPath));
            const args = ['scan', name, '--format', 'json', ...(staged ? ['--staged'] : [])];
            const result = await run(program, args, signal);
            const outcome = toOutcome(result.code, result.output, result.errors);
            if (outcome.kind === 'report') {
                return this.show(folder, outcome.report, staged);
            }
            // Earlier problems stay, because this scan does not show that they are gone.
            if (outcome.kind === 'cancelled') {
                return { folder: name, outcome: 'cancelled', message: 'The scan was cancelled.' };
            }
            return this.fail(name, outcome.message);
        } catch (error) {
            return this.fail(name, error instanceof Error ? error.message : 'The scan failed.');
        }
    }

    private fail(folder: string, message: string): ScanResult {
        this.log.appendLine(`${clean(folder)}\n${message}\n`);
        void vscode.window.showErrorMessage(`LEAKLENS: ${message}`);
        return { folder, outcome: 'failed', message };
    }

    private show(folder: vscode.WorkspaceFolder, report: Report, staged: boolean): ScanResult {
        const byFile = new Map<string, { uri: vscode.Uri; problems: vscode.Diagnostic[] }>();
        const hidden: Finding[] = [];
        for (const finding of report.findings) {
            const parts = pathParts(finding.path);
            if (!parts) {
                hidden.push(finding);
                continue;
            }
            const uri = vscode.Uri.joinPath(folder.uri, ...parts);
            const file = byFile.get(uri.toString()) ?? { uri, problems: [] };
            file.problems.push(toProblem(finding));
            byFile.set(uri.toString(), file);
        }
        const old: vscode.Uri[] = [];
        this.problems.forEach(uri => {
            if (vscode.workspace.getWorkspaceFolder(uri)?.uri.toString() === folder.uri.toString()) {
                old.push(uri);
            }
        });
        old.forEach(uri => this.problems.delete(uri));
        byFile.forEach(file => this.problems.set(file.uri, file.problems));
        this.found.set(folder.uri.toString(), report.findings);

        const message = summary(report, staged);
        this.log.appendLine(`${clean(folder.uri.fsPath)}\n${message}`);
        report.notExamined.forEach(item =>
            this.log.appendLine(`Not fully examined: ${clean(item.path)} (${item.reason})`));
        hidden.forEach(finding => this.log.appendLine(
            `Not in the Problems panel, because the name of the file contains a credential: `
            + `${clean(finding.path)}, line ${finding.line}. ${problemText(finding)}`));
        report.notices.forEach(notice => this.log.appendLine(clean(notice)));
        this.log.appendLine('');
        this.announce(message, !report.complete || report.findings.length > 0,
            !report.complete || hidden.length > 0 || report.notices.length > 0);
        return { folder: folder.uri.fsPath, outcome: 'report', message };
    }

    /** Not awaited, because it would wait until the user closes the message. */
    private announce(message: string, warning: boolean, details: boolean): void {
        const buttons = [...(warning ? ['Show Problems'] : []), ...(details ? ['Show Details'] : [])];
        const shown = warning
            ? vscode.window.showWarningMessage(`LEAKLENS: ${message}`, ...buttons)
            : vscode.window.showInformationMessage(`LEAKLENS: ${message}`, ...buttons);
        void shown.then(button => {
            if (button === 'Show Problems') {
                void vscode.commands.executeCommand('workbench.actions.view.problems');
            } else if (button === 'Show Details') {
                this.log.show();
            }
        });
    }

    showAdvice(id: string): void {
        const finding = [...this.found.values()].flat().find(item => item.id === id);
        if (finding) {
            void vscode.window.showInformationMessage(clean(`${finding.ruleDescription} (${finding.ruleId})`), {
                modal: true,
                detail: clean(finding.advice.map((step, index) => `${index + 1}. ${step}`).join('\n'))
            });
        }
    }

    dispose(): void {
        this.problems.dispose();
        this.log.dispose();
    }
}

function toProblem(finding: Finding): vscode.Diagnostic {
    // Only the start is known, because the end would show the length of the credential.
    const start = new vscode.Position(finding.line - 1, finding.column - 1);
    const problem = new vscode.Diagnostic(new vscode.Range(start, start), problemText(finding),
        toSeverity(finding.severity));
    problem.source = SOURCE;
    problem.code = { value: clean(finding.ruleId), target: RULES };
    return problem;
}

function toSeverity(severity: string): vscode.DiagnosticSeverity {
    switch (severity) {
        case 'critical':
        case 'high':
            return vscode.DiagnosticSeverity.Error;
        case 'medium':
            return vscode.DiagnosticSeverity.Warning;
        default:
            // The Problems panel does not list hints.
            return vscode.DiagnosticSeverity.Information;
    }
}

async function copySuppression(id: string): Promise<void> {
    await vscode.env.clipboard.writeText(suppressionFor(id));
    void vscode.window.showInformationMessage(
        'LEAKLENS: Copied. Paste it below "suppressions:" in .leaklens.yml and add a reason.');
}

/** Offers help for a problem. None of the actions changes a file. */
class Actions implements vscode.CodeActionProvider {

    provideCodeActions(_document: vscode.TextDocument, _range: vscode.Range,
        context: vscode.CodeActionContext): vscode.CodeAction[] {
        return context.diagnostics.filter(problem => problem.source === SOURCE).flatMap(problem => {
            const id = idIn(problem.message);
            return id === undefined ? [] : [
                action('LEAKLENS: Show what to do', 'leaklens.showAdvice', id, problem),
                action('LEAKLENS: Copy a suppression for .leaklens.yml', 'leaklens.copySuppression', id, problem)
            ];
        });
    }
}

function action(title: string, command: string, id: string, problem: vscode.Diagnostic): vscode.CodeAction {
    const result = new vscode.CodeAction(title, vscode.CodeActionKind.QuickFix);
    result.command = { command, title, arguments: [id] };
    result.diagnostics = [problem];
    return result;
}
