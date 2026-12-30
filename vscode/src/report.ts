/** Reads the JSON report of the command line. It has no access to VS Code, so it is easy to test. */

export interface Finding {
    readonly id: string;
    readonly ruleId: string;
    readonly ruleDescription: string;
    readonly type: string;
    readonly severity: string;
    readonly score: number;
    readonly path: string;
    readonly line: number;
    readonly column: number;
    readonly reason: string;
    readonly advice: readonly string[];
}

export interface Report {
    readonly complete: boolean;
    readonly filesExamined: number;
    readonly notExamined: readonly { path: string; reason: string }[];
    readonly suppressed: number;
    readonly inBaseline: number;
    readonly notices: readonly string[];
    readonly findings: readonly Finding[];
}

/** How a run of the command line ended. */
export type Outcome =
    | { readonly kind: 'report'; readonly report: Report }
    | { readonly kind: 'cancelled' }
    | { readonly kind: 'failed'; readonly message: string };

const SEVERITIES = ['critical', 'high', 'medium', 'low', 'informational'];
const FINDING_ID = /^LL-[0-9A-F]{12}$/;
/** Replaces a credential in the name of a file, so that the path does not lead to the file. */
const HIDDEN = '\u2022'.repeat(8);

/** Decides what happened from the exit code and the output. Only a report can say "no findings". */
export function toOutcome(code: number | null, output: string, errors: string): Outcome {
    if ((code === 0 || code === 1 || code === 4) && output.trimStart().startsWith('{')) {
        try {
            const report = parseReport(output);
            if (code !== 4 && !report.complete) {
                return { kind: 'failed', message: 'The report contradicts the exit code.' };
            }
            return { kind: 'report', report };
        } catch {
            // The error could quote the report.
            return {
                kind: 'failed',
                message: 'The report could not be read. LEAKLENS and this extension may not fit together.'
            };
        }
    }
    if (code === 4) {
        return { kind: 'cancelled' };
    }
    const details = clean(errors).trim();
    return code === 2 || code === 3
        ? { kind: 'failed', message: details || 'The scan failed.' }
        : { kind: 'failed', message: 'LEAKLENS could not start. It needs Java 21. ' + details };
}

export function parseReport(text: string): Report {
    const root = object(JSON.parse(text));
    if (root.schemaVersion !== 1) {
        throw new Error('Unknown version');
    }
    const coverage = object(root.coverage);
    const config = root.configuration === undefined ? undefined : object(root.configuration);
    return {
        complete: boolean(root.complete),
        filesExamined: number(coverage.filesExamined),
        notExamined: list(coverage.notExamined).map(object).map(item => ({
            path: string(item.path), reason: string(item.reason)
        })),
        suppressed: config ? list(config.suppressed).length : 0,
        inBaseline: config ? number(config.inBaseline) : 0,
        notices: config ? list(config.notices).map(string) : [],
        findings: list(root.findings).map(object).map(toFinding)
    };
}

function toFinding(item: Record<string, unknown>): Finding {
    const id = string(item.id);
    const severity = string(item.severity);
    if (!FINDING_ID.test(id) || !SEVERITIES.includes(severity)) {
        throw new Error('Unexpected value');
    }
    const confidence = list(item.risk).map(object)
        .find(factor => factor.name === 'Detection confidence');
    return {
        id, severity,
        ruleId: string(item.ruleId),
        ruleDescription: string(item.ruleDescription),
        type: string(item.type),
        score: number(item.score),
        path: string(item.path),
        line: Math.max(1, number(item.line)),
        column: Math.max(1, number(item.column)),
        reason: confidence ? string(confidence.explanation) : '',
        advice: list(item.advice).map(string)
    };
}

/** Returns the names of the folders and the file, or nothing if the path cannot be opened. */
export function pathParts(path: string): string[] | undefined {
    const parts = path.split('/');
    const usable = parts.every(part => part !== '' && part !== '.' && part !== '..'
        && !part.includes('\0') && !part.includes('\\'));
    return usable && !path.includes(HIDDEN) && !/^[A-Za-z]:/.test(path) ? parts : undefined;
}

/** The text in the Problems panel. The identifier at its end is used to find the finding again. */
export function problemText(finding: Finding): string {
    return clean(`Potential credential: ${finding.type.replaceAll('-', ' ')}, ${finding.severity} `
        + `(${finding.score}/100). ${finding.reason}. ${finding.advice[0] ?? ''} [${finding.id}]`);
}

export function idIn(problem: string): string | undefined {
    return /\[(LL-[0-9A-F]{12})\]$/.exec(problem)?.[1];
}

/** One sentence about the whole scan. It never sounds clean if something was not examined. */
export function summary(report: Report, staged: boolean): string {
    const count = report.findings.length;
    const kind = staged ? 'new potential credential' : 'potential credential';
    const accepted = report.suppressed + report.inBaseline;
    let text = count === 0
        ? accepted > 0 ? 'Nothing else was found.' : `No ${kind}s found.`
        : `${count} ${kind}${count === 1 ? '' : 's'} found.`;
    if (accepted > 0) {
        text += ` Not counted: ${report.suppressed} suppressed, ${report.inBaseline} in the baseline.`;
    }
    if (!report.complete) {
        text = `The scan is incomplete, so this result does not cover everything. ${text}`;
    }
    return text;
}

/** An entry for .leaklens.yml. The empty reason is not valid, so somebody has to write one. */
export function suppressionFor(id: string): string {
    return `  - id: ${id}\n    reason: "" # Say why this is not a problem\n`;
}

/** Removes characters that are invisible or change the direction of the text. */
export function clean(text: string): string {
    return text.replace(/[^\P{C}\n]/gu, '\ufffd');
}

function object(value: unknown): Record<string, unknown> {
    if (typeof value !== 'object' || value === null || Array.isArray(value)) {
        throw new Error('Expected an object');
    }
    return value as Record<string, unknown>;
}

function list(value: unknown): unknown[] {
    if (!Array.isArray(value)) {
        throw new Error('Expected a list');
    }
    return value;
}

function string(value: unknown): string {
    if (typeof value !== 'string') {
        throw new Error('Expected text');
    }
    return value;
}

function number(value: unknown): number {
    if (typeof value !== 'number' || !Number.isSafeInteger(value) || value < 0) {
        throw new Error('Expected a number');
    }
    return value;
}

function boolean(value: unknown): boolean {
    if (typeof value !== 'boolean') {
        throw new Error('Expected true or false');
    }
    return value;
}
