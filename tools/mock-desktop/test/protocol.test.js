'use strict';
const test = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const P = require('../src/protocol');

// The same file the Android domain tests read: both implementations must give these exact answers.
const vectorsFile = path.join(__dirname, '..', '..', '..', 'domain', 'src', 'test', 'resources', 'vectors', 'sync', 'auth_vectors.json');
const vectors = JSON.parse(fs.readFileSync(vectorsFile, 'utf8'));

test('the shared auth vectors give the same answers here as on the phone', () => {
  assert.ok(vectors.cases.length >= 5);
  for (const v of vectors.cases) {
    assert.equal(P.mac(v.secretHex, v.nonceHex, v.deviceId), v.macHex, v.id);
    assert.ok(P.verifyMac(v.secretHex, v.nonceHex, v.deviceId, v.macHex), v.id);
    assert.ok(P.verifyMac(v.secretHex, v.nonceHex, v.deviceId, v.macHex.toUpperCase()), `${v.id} upper case`);
  }
});

test('a wrong secret, nonce, device id or malformed answer does not verify', () => {
  const secret = P.randomHex(32);
  const nonce = P.randomHex(32);
  const good = P.mac(secret, nonce, 'phone');
  assert.ok(P.verifyMac(secret, nonce, 'phone', good));
  assert.ok(!P.verifyMac(P.randomHex(32), nonce, 'phone', good));
  assert.ok(!P.verifyMac(secret, P.randomHex(32), 'phone', good));
  assert.ok(!P.verifyMac(secret, nonce, 'phone2', good));
  assert.ok(!P.verifyMac(secret, nonce, 'phone', 'zz'));
  assert.ok(!P.verifyMac(secret, 'not hex', 'phone', good));
  assert.ok(!P.verifyMac(secret, nonce, 'phone', ''));
  assert.ok(!P.verifyMac(secret, nonce, 'phone', undefined));
});

test('clock stamps have the documented shape and sort in time order', () => {
  const a = P.hlc(1760086800000, 3, '9f3c21ab');
  assert.equal(a, '1760086800000-0003-9f3c21ab');
  assert.match(P.hlc(5, 255, 'aaaaaaaa'), /^\d{13}-[0-9a-f]{4}-[0-9a-f]{8}$/);
  assert.ok(P.hlc(1760086800000, 1, 'aaaaaaaa') < P.hlc(1760086800001, 0, 'aaaaaaaa'));
});

test('a sample task carries every synced task field, all with the same stamp', () => {
  const { seq, change } = P.taskUpsert({ seq: 2, title: 'Mock task 2', wallMs: 1760086800000, device8: '9f3c21ab' });
  assert.equal(seq, 2);
  assert.equal(change.operation, 'upsert');
  assert.equal(change.entity, 'tasks');
  assert.deepEqual(Object.keys(change.fields), P.TASK_FIELDS);
  assert.equal(change.fields.title.value, 'Mock task 2');
  assert.equal(change.fields.workspace_id.value, 'ws_default');
  assert.equal(new Set(Object.values(change.fields).map((f) => f.hlc)).size, 1);
});
