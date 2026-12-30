import assert from 'node:assert/strict';
import * as fs from 'node:fs';
import * as os from 'node:os';
import * as path from 'node:path';
import { after, test } from 'node:test';

import { findProgram, run } from '../../src/program';
import { toOutcome } from '../../src/report';

const root = fs.mkdtempSync(path.join(os.tmpdir(), 'leaklens test '));
after(() => fs.rmSync(root, { recursive: true, force: true }));
const javaName = process.platform === 'win32' ? 'java.exe' : 'java';

function write(...parts: string[]): string {
    const file = path.join(root, ...parts);
    fs.mkdirSync(path.dirname(file), { recursive: true });
    fs.writeFileSync(file, '');
    return file;
}

const cli = path.dirname(path.dirname(write('cli', 'lib', 'leaklens-1.jar')));
const java = write('java', 'bin', javaName);
const project = path.join(root, 'project');
write('project', 'lib', 'leaklens-1.jar');
write('project', javaName);

test('finds the command line and Java', () => {
    const expected = {
        file: java, folder: cli, args: ['-XX:+SuppressFatalErrorMessage', '-cp',
            path.join(cli, 'lib', '*'), 'com.leaklens.cli.LeakLensCli']
    };
    assert.deepEqual(findProgram(cli, { JAVA_HOME: path.join(root, 'java') }, [project]), expected);
    assert.deepEqual(findProgram('', { Path: [cli, path.dirname(java)].join(path.delimiter) }, [project]),
        expected);
    assert.throws(() => findProgram('', { PATH: '' }, []), /was not found/);
    assert.throws(() => findProgram(cli, { PATH: '' }, []), /Java was not found/);
});

test('finds the installed program, which needs no Java', () => {
    const file = write('installed', 'leaklens-cli.exe');
    const folder = path.dirname(file);
    fs.mkdirSync(path.join(folder, 'cli'));
    const expected = { file, args: [], folder };
    assert.deepEqual(findProgram(folder, { PATH: '' }, [project]), expected);
    assert.deepEqual(findProgram('', { PATH: path.join(folder, 'cli') }, [project]), expected);
    assert.throws(() => findProgram('', { PATH: path.join(folder, 'cli') }, [folder]), /was not found/);
});

test('never starts anything from the project', () => {
    const home = { JAVA_HOME: path.join(root, 'java') };
    assert.throws(() => findProgram(project, home, [project]), /inside the project/);
    assert.throws(() => findProgram('project', home, [project]), /full path/);
    assert.throws(() => findProgram('', { ...home, PATH: ['.', '', project].join(path.delimiter) }, [project]),
        /was not found/);
    assert.throws(() => findProgram(cli, { PATH: project }, [project]), /Java was not found/);
    assert.throws(() => findProgram(cli, { JAVA_HOME: 'java' }, [project]), /Java was not found/);
});

const real = process.env.LEAKLENS_CLI;

test('runs the real command line', { skip: !real && 'LEAKLENS_CLI is not set' }, async () => {
    const program = findProgram(real!, process.env, []);
    // These characters would have a meaning in a command shell.
    const folder = path.join(root, 'a & b %PATH% ^ (c)');
    fs.mkdirSync(folder);
    fs.writeFileSync(path.join(folder, 'a.yml'), 'password: sunflower');
    const result = await run(program, ['scan', folder, '--format', 'json'], new AbortController().signal);
    const outcome = toOutcome(result.code, result.output, result.errors);
    assert.ok(outcome.kind === 'report' && outcome.report.findings.length === 1, result.errors);

    const abort = new AbortController();
    const running = run(program, ['scan', folder, '--format', 'json'], abort.signal);
    abort.abort();
    const stopped = await running;
    assert.equal(toOutcome(stopped.code, stopped.output, stopped.errors).kind, 'cancelled');
});
