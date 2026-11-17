'use strict';
const test = require('node:test');
const assert = require('node:assert/strict');
const P = require('../src/protocol');
const { Connection, PairingToken, TOKEN_TTL_MS } = require('../src/session');

const SECRET = P.randomHex(32);

function outboxOf(count) {
  return Array.from({ length: count }, (_, i) =>
    P.taskUpsert({ seq: i + 1, title: `Mock task ${i + 1}`, wallMs: 1760086800000 + i, device8: '9f3c21ab' }),
  );
}

/** A desktop with one paired phone ("phone-1") and an outbox, plus a way to open connections to it. */
function desk({ outbox = outboxOf(3), peers } = {}) {
  const clock = { t: 1760086800000 };
  const state = {
    saves: 0,
    save() { this.saves += 1; },
    data: {
      deviceId: 'desk-1',
      name: 'Desk',
      peers: peers || { 'phone-1': { name: 'Pixel', secret: SECRET, cursor: 0 } },
      outbox,
    },
  };
  const token = new PairingToken({ now: () => clock.t });
  const events = [];
  const open = () => {
    const sent = [];
    const probe = { closed: 0 };
    const connection = new Connection({
      state, token, log: (e) => events.push(e),
      send: (f) => sent.push(JSON.parse(JSON.stringify(f))),
      close: () => { probe.closed += 1; },
    });
    return { connection, sent, probe, last: () => sent[sent.length - 1] };
  };
  return { clock, state, token, events, open };
}

/** Walks a connection through hello and a correct answer; returns the frames the desk sent along the way. */
function authenticate(c, { cursor = 0, secret = SECRET, deviceId = 'phone-1', version = 1 } = {}) {
  c.connection.receive({ t: 'hello', deviceId, protocolVersion: version, syncSchemaVersion: 1, cursor });
  const challenge = c.sent.find((f) => f.t === 'challenge');
  assert.ok(challenge, 'a challenge was sent');
  c.connection.receive({ t: 'auth', mac: P.mac(secret, challenge.nonce, deviceId) });
  return challenge;
}

test('pairing with the right token hands out a secret and saves the phone', () => {
  const d = desk({ peers: {} });
  const c = d.open();
  const first = d.token.value;
  c.connection.receive({ t: 'pair', otp: first, deviceId: 'phone-1', deviceName: 'Pixel' });

  const ok = c.last();
  assert.equal(ok.t, 'pair_ok');
  assert.equal(ok.deviceId, 'desk-1');
  assert.match(ok.deviceSecret, /^[0-9a-f]{64}$/);
  assert.equal(d.state.data.peers['phone-1'].secret, ok.deviceSecret);
  assert.ok(d.state.saves > 0);
  assert.notEqual(d.token.value, first, 'a used token is replaced');
});

test('a token works once', () => {
  const d = desk({ peers: {} });
  const used = d.token.value;
  d.open().connection.receive({ t: 'pair', otp: used, deviceId: 'phone-1', deviceName: 'Pixel' });

  const again = d.open();
  again.connection.receive({ t: 'pair', otp: used, deviceId: 'phone-2', deviceName: 'Other' });
  assert.equal(again.last().code, 'otp_invalid');
  assert.equal(again.probe.closed, 1);
  assert.equal(d.state.data.peers['phone-2'], undefined);
});

test('a token expires after five minutes', () => {
  const d = desk({ peers: {} });
  const c = d.open();
  d.clock.t += TOKEN_TTL_MS + 1;
  c.connection.receive({ t: 'pair', otp: d.token.value, deviceId: 'phone-1', deviceName: 'Pixel' });
  assert.equal(c.last().code, 'otp_expired');
  assert.deepEqual(d.state.data.peers, {});
});

test('the challenge-response opens the session and the first batch follows hello_ack', () => {
  const d = desk();
  const c = d.open();
  authenticate(c);

  assert.deepEqual(c.sent.map((f) => f.t), ['challenge', 'hello_ack', 'changes']);
  const ack = c.sent[1];
  assert.deepEqual(
    [ack.deviceId, ack.protocolVersion, ack.syncSchemaVersion, ack.cursor],
    ['desk-1', 1, 1, 0],
  );
  const batch = c.sent[2];
  assert.deepEqual(batch.items.map((i) => i.seq), [1, 2, 3]);
  assert.equal([batch.fromSeq, batch.toSeq].join('-'), '1-3');
});

test('the phone cursor in hello decides where the batches start', () => {
  const d = desk();
  const c = d.open();
  authenticate(c, { cursor: 2 });
  assert.deepEqual(c.last().items.map((i) => i.seq), [3]);
});

test('an acknowledged batch is not sent again and nothing more is sent when the outbox is empty', () => {
  const d = desk();
  const c = d.open();
  authenticate(c);
  const batch = c.last();
  const before = c.sent.length;

  c.connection.receive({ t: 'ack', batchId: batch.batchId, upToSeq: batch.toSeq });
  assert.equal(c.sent.length, before);
  c.connection.tick();
  assert.equal(c.sent.length, before, 'nothing in flight, so nothing to resend');
});

test('an unacknowledged batch is sent again on the timer, and an ack for another batch changes nothing', () => {
  const d = desk();
  const c = d.open();
  authenticate(c);
  const batch = c.last();

  c.connection.receive({ t: 'ack', batchId: 'some-old-batch', upToSeq: 99 });
  c.connection.tick();
  assert.deepEqual(c.last(), batch);
});

/** Small entries, so that only the item limit can end a batch. */
function tinyOutbox(count) {
  return Array.from({ length: count }, (_, i) => ({
    seq: i + 1,
    change: { id: `c${i + 1}`, operation: 'delete', entity: 'tasks', entityId: `t${i + 1}`, deleteHlc: '1760086800000-0001-aaaaaaaa' },
  }));
}

test('a long outbox goes in batches of at most 200 items, one in flight at a time', () => {
  const d = desk({ outbox: tinyOutbox(450) });
  const c = d.open();
  authenticate(c);

  const first = c.last();
  assert.equal(first.items.length, 200);
  c.connection.receive({ t: 'ack', batchId: first.batchId, upToSeq: first.toSeq });
  const second = c.last();
  assert.deepEqual([second.items[0].seq, second.items.length], [201, 200]);
  c.connection.receive({ t: 'ack', batchId: second.batchId, upToSeq: second.toSeq });
  const third = c.last();
  assert.deepEqual([third.items[0].seq, third.items.length], [401, 50]);
  assert.equal(c.sent.filter((f) => f.t === 'changes').length, 3);
});

test('a batch also ends at 256 KB, and no item is lost or repeated across batches', () => {
  const d = desk({ outbox: outboxOf(300) }); // sample tasks are about 2 KB each
  const c = d.open();
  authenticate(c);

  const seen = [];
  for (let guard = 0; guard < 20; guard += 1) {
    const batch = c.last();
    if (batch.t !== 'changes' || seen.includes(batch.items[0].seq)) break;
    assert.ok(Buffer.byteLength(JSON.stringify(batch.items)) <= P.MAX_BATCH_BYTES, 'under 256 KB');
    assert.ok(batch.items.length < 200, 'the byte limit ended it before the item limit');
    seen.push(...batch.items.map((i) => i.seq));
    c.connection.receive({ t: 'ack', batchId: batch.batchId, upToSeq: batch.toSeq });
  }
  assert.deepEqual(seen, Array.from({ length: 300 }, (_, i) => i + 1));
});

test("the phone's changes are applied once, acknowledged, and remembered", () => {
  const d = desk({ outbox: [] });
  const c = d.open();
  authenticate(c);
  const items = [1, 2].map((seq) => ({
    seq,
    change: { id: `c${seq}`, operation: 'upsert', entity: 'tasks', entityId: `t${seq}`, fields: { title: { value: `From phone ${seq}`, hlc: '1760086800000-0001-aaaaaaaa' } } },
  }));
  const batch = { t: 'changes', batchId: 'b-1', fromSeq: 1, toSeq: 2, items };

  c.connection.receive(batch);
  assert.deepEqual(c.last(), { t: 'ack', batchId: 'b-1', upToSeq: 2 });
  assert.equal(d.state.data.peers['phone-1'].cursor, 2);
  const applied = d.events.filter((e) => e.event === 'applied');
  assert.equal(applied.length, 1);
  assert.deepEqual(applied[0].titles, ['From phone 1', 'From phone 2']);

  c.connection.receive(batch); // delivered twice
  assert.deepEqual(c.last(), { t: 'ack', batchId: 'b-1', upToSeq: 2 });
  assert.equal(d.events.filter((e) => e.event === 'applied').length, 1, 'a repeated batch is acknowledged, never applied');
});

test('a big batch is logged with its count and only the first few titles', () => {
  const d = desk({ outbox: [] });
  const c = d.open();
  authenticate(c);
  const items = Array.from({ length: 25 }, (_, i) => ({
    seq: i + 1,
    change: { id: `c${i}`, operation: 'upsert', entity: 'tasks', entityId: `t${i}`, fields: { title: { value: `Task ${i + 1}`, hlc: '1760086800000-0001-aaaaaaaa' } } },
  }));

  c.connection.receive({ t: 'changes', batchId: 'big', fromSeq: 1, toSeq: 25, items });

  const applied = d.events.find((e) => e.event === 'applied');
  assert.equal(applied.count, 25);
  assert.deepEqual(applied.titles, Array.from({ length: 10 }, (_, i) => `Task ${i + 1}`));
  assert.equal(d.state.data.peers['phone-1'].cursor, 25, 'all 25 were applied, only the log is short');
});

test('the cursor the desk reports in hello_ack is how far it applied the phone', () => {
  const d = desk({ outbox: [], peers: { 'phone-1': { name: 'Pixel', secret: SECRET, cursor: 7 } } });
  const c = d.open();
  authenticate(c);
  assert.equal(c.sent.find((f) => f.t === 'hello_ack').cursor, 7);
});

test('a wrong answer is refused, the connection is closed and nothing more is accepted', () => {
  const d = desk();
  const c = d.open();
  authenticate(c, { secret: P.randomHex(32) });

  assert.equal(c.last().t, 'error');
  assert.equal(c.last().code, 'auth_failed');
  assert.equal(c.probe.closed, 1);
  const count = c.sent.length;
  c.connection.receive({ t: 'changes', batchId: 'x', fromSeq: 1, toSeq: 1, items: [] });
  assert.equal(c.sent.length, count);
  assert.equal(d.events.filter((e) => e.event === 'applied').length, 0);
});

test('an unpaired phone is refused at hello, before any challenge', () => {
  const d = desk();
  const c = d.open();
  c.connection.receive({ t: 'hello', deviceId: 'stranger', protocolVersion: 1, syncSchemaVersion: 1, cursor: 0 });
  assert.deepEqual(c.sent.map((f) => f.code), ['unknown_peer']);
});

test('nothing but hello reaches the session before the answer', () => {
  const d = desk();
  const c = d.open();
  c.connection.receive({ t: 'changes', batchId: 'x', fromSeq: 1, toSeq: 1, items: [] });
  assert.equal(c.last().code, 'auth_required');

  const early = d.open();
  early.connection.receive({ t: 'auth', mac: 'aa' });
  assert.equal(early.last().code, 'auth_required');
});

test('a lost challenge is answered with the same nonce; a repeated auth gets hello_ack and the batch again', () => {
  const d = desk();
  const c = d.open();
  c.connection.receive({ t: 'hello', deviceId: 'phone-1', protocolVersion: 1, syncSchemaVersion: 1, cursor: 0 });
  c.connection.receive({ t: 'hello', deviceId: 'phone-1', protocolVersion: 1, syncSchemaVersion: 1, cursor: 0 });
  const challenges = c.sent.filter((f) => f.t === 'challenge');
  assert.equal(challenges.length, 2);
  assert.equal(challenges[0].nonce, challenges[1].nonce);

  const auth = { t: 'auth', mac: P.mac(SECRET, challenges[0].nonce, 'phone-1') };
  c.connection.receive(auth);
  c.connection.receive(auth); // the hello_ack was lost, the phone answers again
  assert.deepEqual(c.sent.slice(-4).map((f) => f.t), ['hello_ack', 'changes', 'hello_ack', 'changes']);
  assert.equal(c.sent.filter((f) => f.t === 'changes').at(-1).batchId, c.sent.filter((f) => f.t === 'changes')[0].batchId);
});

test('an old answer does not open a new connection', () => {
  const d = desk();
  const old = d.open();
  authenticate(old);
  const oldAnswer = { t: 'auth', mac: P.mac(SECRET, old.sent[0].nonce, 'phone-1') };

  const fresh = d.open();
  fresh.connection.receive({ t: 'hello', deviceId: 'phone-1', protocolVersion: 1, syncSchemaVersion: 1, cursor: 0 });
  fresh.connection.receive(oldAnswer);
  assert.equal(fresh.last().code, 'auth_failed');
});

test('a different protocol version is refused after the answer, with the update message', () => {
  const d = desk();
  const c = d.open();
  authenticate(c, { version: 2 });
  assert.equal(c.last().code, 'version_mismatch');
  assert.match(c.last().message, /Update OS11/);
  assert.equal(c.probe.closed, 1);
});

test('ping is answered, bye closes, and a frame without a type is a protocol error', () => {
  const d = desk();
  const c = d.open();
  c.connection.receive({ t: 'ping' });
  assert.deepEqual(c.last(), { t: 'pong' });
  c.connection.receive({ t: 'bye' });
  assert.equal(c.probe.closed, 1);

  const bad = d.open();
  bad.connection.receive({ nope: true });
  assert.equal(bad.last().code, 'bad_frame');
});
