/** Finds and starts the command line. Nothing here depends on VS Code. */

import { spawn } from 'node:child_process';
import * as fs from 'node:fs';
import * as path from 'node:path';

export interface Program {
    readonly java: string;
    readonly folder: string;
}

export interface Result {
    readonly code: number | null;
    readonly output: string;
    readonly errors: string;
}

const MAXIMUM_OUTPUT = 100 * 1024 * 1024;
const MAXIMUM_ERRORS = 64 * 1024;
const JAR = /^leaklens-.*\.jar$/;

/**
 * Looks for the command line and for Java. A project must not be able to supply either of them,
 * so relative folders and everything inside the workspace are refused.
 *
 * @param setting   the folder "leaklens-cli", or empty to look for it in PATH
 * @param workspace folders that are open
 * @throws Error with a message for the user
 */
export function findProgram(setting: string, environment: NodeJS.ProcessEnv,
    workspace: readonly string[]): Program {
    // Windows writes the name as "Path".
    const name = Object.keys(environment).find(key => key.toUpperCase() === 'PATH');
    const folders = ((name && environment[name]) || '').split(path.delimiter)
        .map(folder => folder.replaceAll('"', '').trim())
        .filter(folder => path.isAbsolute(folder));
    const trusted = (file: string) => !workspace.some(folder => isInside(file, folder));

    if (setting && !path.isAbsolute(setting)) {
        throw new Error('The setting "leaklens.folder" has to be a full path.');
    }
    const folder = (setting ? [setting] : folders).find(item => hasJar(item) && trusted(item));
    if (!folder) {
        throw new Error(setting
            ? 'The setting "leaklens.folder" is not the folder of the LEAKLENS command line, or it is inside the project.'
            : 'The LEAKLENS command line was not found. Choose its folder in the setting "leaklens.folder".');
    }
    const file = process.platform === 'win32' ? 'java.exe' : 'java';
    const home = environment.JAVA_HOME;
    const java = (home && path.isAbsolute(home) ? [path.join(home, 'bin')] : folders)
        .map(item => path.join(item, file)).find(item => isFile(item) && trusted(item));
    if (!java) {
        throw new Error('Java was not found. Install Java 21, or set JAVA_HOME to its folder.');
    }
    return { java, folder };
}

/**
 * Starts Java directly. The script leaklens.cmd would need a command shell, which gives some
 * characters in the name of a folder a meaning.
 */
export function run(program: Program, args: readonly string[], signal: AbortSignal): Promise<Result> {
    return new Promise((resolve, reject) => {
        const child = spawn(program.java, ['-XX:+SuppressFatalErrorMessage',
            '-cp', path.join(program.folder, 'lib', '*'), 'com.leaklens.cli.LeakLensCli', ...args],
            { cwd: program.folder, shell: false, windowsHide: true, stdio: ['ignore', 'pipe', 'pipe'] });
        const output: Buffer[] = [];
        const errors: Buffer[] = [];
        let size = 0;
        let errorSize = 0;
        const stop = () => child.kill();
        signal.addEventListener('abort', stop, { once: true });
        if (signal.aborted) {
            stop();
        }
        child.stdout.on('data', (part: Buffer) => {
            size += part.length;
            if (size > MAXIMUM_OUTPUT) {
                stop();
            } else {
                output.push(part);
            }
        });
        child.stderr.on('data', (part: Buffer) => {
            if (errorSize < MAXIMUM_ERRORS) {
                errors.push(part);
                errorSize += part.length;
            }
        });
        child.on('error', () => {
            signal.removeEventListener('abort', stop);
            reject(new Error('Java could not be started.'));
        });
        child.on('close', code => {
            signal.removeEventListener('abort', stop);
            if (size > MAXIMUM_OUTPUT) {
                reject(new Error('The report is too large.'));
            } else {
                resolve({
                    // Windows ends a program with a number of its own.
                    code: signal.aborted ? 4 : code,
                    output: signal.aborted ? '' : Buffer.concat(output).toString('utf8'),
                    errors: Buffer.concat(errors).toString('utf8')
                });
            }
        });
    });
}

function hasJar(folder: string): boolean {
    try {
        return fs.readdirSync(path.join(folder, 'lib')).some(name => JAR.test(name));
    } catch {
        return false;
    }
}

function isFile(file: string): boolean {
    try {
        return fs.statSync(file).isFile();
    } catch {
        return false;
    }
}

function isInside(file: string, folder: string): boolean {
    try {
        const relative = path.relative(fs.realpathSync.native(folder), fs.realpathSync.native(file));
        return relative === '' || !relative.startsWith('..' + path.sep) && relative !== '..'
            && !path.isAbsolute(relative);
    } catch {
        return true; // Without an answer, it is not trusted.
    }
}
