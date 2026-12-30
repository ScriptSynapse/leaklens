import assert from 'node:assert/strict';
import * as fs from 'node:fs';
import * as path from 'node:path';
import { test } from 'node:test';

import { clean, idIn, parseReport, pathParts, problemText, summary, suppressionFor, toOutcome } from '../../src/report';

// The files were written by the real command line.
const recorded = (name: string) => fs.readFileSync(
    path.join(__dirname, '../../../test/recorded', name + '.json'), 'utf8');

test('reads a report with findings', () => {
    const outcome = toOutcome(1, recorded('findings'), '');
    assert.equal(outcome.kind, 'report');
    const report = parseReport(recorded('findings'));
    assert.equal(report.findings.length, 3);
    const finding = report.findings.find(item => item.path === 'my docs/b c.yml');
    assert.ok(finding);
    assert.deepEqual([finding.line, finding.column, finding.ruleId], [2, 8, 'github-token']);
    assert.ok(finding.reason && finding.advice.length > 0);
    assert.equal(idIn(problemText(finding)), finding.id);
    assert.equal(summary(report, false), '3 potential credentials found.');
});

test('never sounds clean after an incomplete scan', () => {
    const outcome = toOutcome(4, recorded('incomplete'), '');
    assert.ok(outcome.kind === 'report' && !outcome.report.complete);
    assert.equal(outcome.report.notExamined[0]?.path, 'large.yml');
    const nothing = summary({ ...outcome.report, findings: [] }, false);
    assert.match(nothing, /^The scan is incomplete/);
    // A program that contradicts itself is not believed.
    assert.equal(toOutcome(0, recorded('incomplete'), '').kind, 'failed');
});

test('only a report can say that nothing was found', () => {
    const clear = toOutcome(0, recorded('clean'), '');
    assert.ok(clear.kind === 'report');
    assert.equal(summary(clear.report, true), 'No new potential credentials found.');
    assert.match(summary({ ...clear.report, inBaseline: 2 }, false), /^Nothing else was found\. .*2 in the baseline/);
    for (const [code, output] of [[0, ''], [0, 'text'], [0, '{'], [0, '{}'], [1, '[]'], [null, ''],
        [2, recorded('clean')], [3, recorded('clean')], [99, recorded('clean')],
        [0, recorded('clean').replace('"schemaVersion": 1', '"schemaVersion": 2')]] as const) {
        assert.equal(toOutcome(code, output, 'x').kind, 'failed', `${code} ${output.slice(0, 20)}`);
    }
    assert.equal(toOutcome(4, '', '').kind, 'cancelled');
});

test('an error never quotes the report', () => {
    const outcome = toOutcome(1, '{"CANARY": ', '');
    assert.ok(outcome.kind === 'failed' && !outcome.message.includes('CANARY'));
});

test('refuses paths that lead out of the project', () => {
    assert.deepEqual(pathParts('my docs/b c.yml'), ['my docs', 'b c.yml']);
    for (const item of ['', '/etc/passwd', '../a', 'a/../b', './a', 'a//b', 'C:/a', 'a\\..\\b', 'a\0b',
        '\u2022'.repeat(8) + '.yml']) {
        assert.equal(pathParts(item), undefined, item);
    }
});

test('a suppression needs a reason from a person', () => {
    assert.match(suppressionFor('LL-3A9C21F04B7D'), /- id: LL-3A9C21F04B7D\n {4}reason: "" #/);
});

test('shows invisible characters', () => {
    assert.equal(clean('a\u202eb\u0007\n\u{E0041}'), 'a\ufffdb\ufffd\n\ufffd');
});
