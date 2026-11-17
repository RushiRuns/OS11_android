'use strict';
// What the mock desktop remembers between runs: its identity, the paired phones (with their secrets and how far it has
// applied each phone's outbox), and the small outbox of sample tasks it offers to every phone.
const crypto = require('node:crypto');
const fs = require('node:fs');
const path = require('node:path');
const { taskUpsert } = require('./protocol');

/**
 * Test conditions for the phone, applied to what was loaded (both are off by default):
 * `forgetCursors` sets how far the desktop has applied every phone back to 0, so the phone sends its whole outbox again;
 * `moreTasks` appends that many new sample tasks, so the desktop has something new to send.
 */
function applyTestOptions(data, { forgetCursors = false, moreTasks = 0 } = {}) {
  if (forgetCursors) for (const peer of Object.values(data.peers)) peer.cursor = 0;
  let seq = data.outbox.reduce((max, entry) => Math.max(max, entry.seq), 0);
  const wallMs = Date.now();
  for (let i = 0; i < moreTasks; i += 1) {
    seq += 1;
    data.outbox.push(taskUpsert({ seq, title: `Mock task ${seq}`, wallMs: wallMs + i, device8: data.device8 }));
  }
}

function open(stateDir, { fresh = false, outboxSize = 3, name = 'Mock desktop', forgetCursors = false, moreTasks = 0 } = {}) {
  fs.mkdirSync(stateDir, { recursive: true });
  const file = path.join(stateDir, 'state.json');
  if (fresh) for (const f of ['state.json', 'key.pem', 'cert.pem']) fs.rmSync(path.join(stateDir, f), { force: true });
  let data = fs.existsSync(file) ? JSON.parse(fs.readFileSync(file, 'utf8')) : null;
  if (!data) {
    const deviceId = crypto.randomUUID();
    const device8 = crypto.createHash('sha256').update(deviceId).digest('hex').slice(0, 8);
    const wallMs = Date.now();
    data = {
      deviceId,
      device8,
      name,
      peers: {},
      outbox: Array.from({ length: outboxSize }, (_, i) =>
        taskUpsert({ seq: i + 1, title: `Mock task ${i + 1}`, wallMs: wallMs + i, device8 }),
      ),
    };
  }
  data.name = name;
  applyTestOptions(data, { forgetCursors, moreTasks });
  const save = () => fs.writeFileSync(file, JSON.stringify(data, null, 2));
  save();
  return { data, save };
}

module.exports = { open, applyTestOptions };
