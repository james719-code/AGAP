import assert from 'node:assert/strict';
import { readFile } from 'node:fs/promises';
import test from 'node:test';
import ts from 'typescript';
import { dispatchTransitions, transitions } from '../../functions/shared/incidents.mjs';

const source = await readFile(new URL('../src/lib/closingQuestion.ts', import.meta.url), 'utf8');
const { outputText } = ts.transpileModule(source, {
  compilerOptions: { module: ts.ModuleKind.ESNext, target: ts.ScriptTarget.ES2023 },
});
const { TASK_STEP_LABELS, incidentClosingQuestion, taskClosingQuestion } =
  await import(`data:text/javascript;base64,${Buffer.from(outputText).toString('base64')}`);

test('exactly the statuses that nothing can follow ask before they are set', () => {
  for (const [status, next] of Object.entries(transitions)) {
    assert.equal(incidentClosingQuestion(status, 'Fire #7') !== null, next.length === 0, status);
  }
  for (const [status, next] of Object.entries(dispatchTransitions)) {
    assert.equal(taskClosingQuestion(status, 'RESCUE 1', 7) !== null, next.length === 0, status);
  }
});

test('every step of a task has a label', () => {
  for (const step of Object.values(dispatchTransitions).flat()) assert.ok(TASK_STEP_LABELS[step], step);
});

test('the question names what will be closed', () => {
  assert.match(incidentClosingQuestion('CANCELLED', 'Fire #7').message, /^Fire #7 will be closed for everyone/);
  assert.match(taskClosingQuestion('COMPLETED', 'RESCUE 1', 7).message, /^Incident #7 will be closed/);
  assert.match(taskClosingQuestion('CANCELLED', 'RESCUE 1', 7).message, /^RESCUE 1 will no longer go to incident #7/);
});
