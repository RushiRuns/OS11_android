'use strict';
const test = require('node:test');
const assert = require('node:assert/strict');
const P = require('../src/protocol');
const { applyTestOptions } = require('../src/state');

function data() {
  return {
    device8: '9f3c21ab',
    peers: { 'phone-1': { cursor: 4145 }, 'phone-2': { cursor: 12 } },
    outbox: [1, 2, 3].map((seq) => P.taskUpsert({ seq, title: `Mock task ${seq}`, wallMs: 1760086800000, device8: '9f3c21ab' })),
  };
}

test('nothing changes unless a test condition is asked for', () => {
  const d = data();
  applyTestOptions(d);
  assert.deepEqual(Object.values(d.peers).map((p) => p.cursor), [4145, 12]);
  assert.equal(d.outbox.length, 3);
});

test('forgetting the cursors makes every phone send everything again', () => {
  const d = data();
  applyTestOptions(d, { forgetCursors: true });
  assert.deepEqual(Object.values(d.peers).map((p) => p.cursor), [0, 0]);
  assert.equal(d.outbox.length, 3, 'what the desktop offers is not touched');
});

test('more tasks continue the numbering and have their own ids', () => {
  const d = data();
  applyTestOptions(d, { moreTasks: 2 });
  assert.deepEqual(d.outbox.map((e) => e.seq), [1, 2, 3, 4, 5]);
  assert.equal(d.outbox[3].change.fields.title.value, 'Mock task 4');
  assert.equal(new Set(d.outbox.map((e) => e.change.entityId)).size, 5);
});
