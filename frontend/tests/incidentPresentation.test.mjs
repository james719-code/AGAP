import assert from 'node:assert/strict';
import { readFile } from 'node:fs/promises';
import test from 'node:test';
import ts from 'typescript';

const source = await readFile(new URL('../src/lib/incidentPresentation.ts', import.meta.url), 'utf8');
const { outputText } = ts.transpileModule(source, {
  compilerOptions: { module: ts.ModuleKind.ESNext, target: ts.ScriptTarget.ES2023 },
});
const { incidentQueueRank, incidentStatusTone, incidentStatusLabel, isMissedCheckIn, notificationLabel, NEEDS_ASSIGNMENT_STATUSES } =
  await import(`data:text/javascript;base64,${Buffer.from(outputText).toString('base64')}`);

test('unassigned received incidents appear before in-progress, queued and closed records', () => {
  const statuses = ['RESOLVED', 'ON_SCENE', 'QUEUED', 'RECEIVED', 'FALSE_ALARM', 'ACKNOWLEDGED', 'EN_ROUTE'];
  assert.deepEqual([...statuses].sort((a, b) => incidentQueueRank(a) - incidentQueueRank(b)),
    ['RECEIVED', 'ACKNOWLEDGED', 'ON_SCENE', 'EN_ROUTE', 'QUEUED', 'RESOLVED', 'FALSE_ALARM']);
  assert.deepEqual([...NEEDS_ASSIGNMENT_STATUSES], ['RECEIVED', 'ACKNOWLEDGED']);
});

test('incident status tones distinguish awaiting response from progress and closure', () => {
  assert.equal(incidentStatusTone('RECEIVED'), 'tone-danger');
  assert.equal(incidentStatusTone('ON_SCENE'), 'tone-info');
  assert.equal(incidentStatusTone('QUEUED'), 'tone-warning');
  assert.equal(incidentStatusTone('RESOLVED'), 'tone-success');
  assert.equal(incidentStatusTone('CANCELLED'), '');
  assert.equal(incidentStatusTone('FALSE_ALARM'), '');
  assert.equal(incidentStatusLabel('EN_ROUTE'), 'En route');
});

test('an alert shows the text of the server, which names a type that an administrator added', () => {
  const named = 'New incident received. Reported type: Flood rescue (listed under Disaster).';
  assert.equal(notificationLabel({ type: 'NEW_INCIDENT', payload: named }), named);
  for (const payload of [undefined, null, '', ' ']) {
    assert.equal(notificationLabel({ type: 'NEW_INCIDENT', payload }), 'New distress incident received');
  }
  assert.equal(notificationLabel({ type: 'DISPATCH_ASSIGNED' }), 'A responder unit was dispatched');
  assert.equal(notificationLabel({ type: 'INCIDENT_TYPE_UPDATED' }), 'Incident type updated');
});

test('the status in an alert is readable, and the rest of the text stays as it is', () => {
  const label = (payload) => notificationLabel({ type: 'INCIDENT_STATUS_UPDATED', payload });
  assert.equal(label('Incident status changed to EN_ROUTE'), 'Incident status changed to en route');
  assert.equal(label('Incident status changed to FALSE_ALARM'), 'Incident status changed to false alarm');
  assert.equal(label('Unit R-12 was dispatched to incident #72 (MEDICAL)'), 'Unit R-12 was dispatched to incident #72 (MEDICAL)');
});

test('only the SOS of a missed check-in timer is labelled as one', () => {
  assert.equal(isMissedCheckIn({ description: 'Missed check-in. The person did not check in by 2026-12-27 21:30.' }), true);
  assert.equal(isMissedCheckIn({ description: 'They said they had a Missed check-in' }), false);
  assert.equal(isMissedCheckIn({ description: '' }), false);
  assert.equal(isMissedCheckIn({ description: null }), false);
  assert.equal(isMissedCheckIn({}), false);
});
