'use strict';
// The OS11 sync protocol as the desktop side needs it (SYNC.md sections 8 and 9), written from the document and not
// from the Android code, so that a misreading shared by both sides cannot hide.
const crypto = require('node:crypto');

const PROTOCOL_VERSION = 1;
const SYNC_SCHEMA_VERSION = 1;
const MAX_BATCH_ITEMS = 200;
const MAX_BATCH_BYTES = 256 * 1024;
const SECRET_BYTES = 32;
const NONCE_BYTES = 32;

const isHex = (s) => typeof s === 'string' && s.length > 0 && s.length % 2 === 0 && /^[0-9a-fA-F]+$/.test(s);
const randomHex = (bytes) => crypto.randomBytes(bytes).toString('hex');

/** HMAC-SHA256(secret bytes, nonce bytes || UTF-8 bytes of the phone's device id), lowercase hex. */
function mac(secretHex, nonceHex, clientDeviceId) {
  return crypto
    .createHmac('sha256', Buffer.from(secretHex, 'hex'))
    .update(Buffer.concat([Buffer.from(nonceHex, 'hex'), Buffer.from(clientDeviceId, 'utf8')]))
    .digest('hex');
}

/** Constant-time check; a malformed nonce or answer is simply wrong. */
function verifyMac(secretHex, nonceHex, clientDeviceId, answerHex) {
  if (!isHex(nonceHex) || !isHex(answerHex) || !isHex(secretHex)) return false;
  const expected = Buffer.from(mac(secretHex, nonceHex, clientDeviceId), 'utf8');
  const given = Buffer.from(answerHex.toLowerCase(), 'utf8');
  return expected.length === given.length && crypto.timingSafeEqual(expected, given);
}

/** `<13-digit wall ms>-<4 hex counter>-<8 hex device>`, as in the HLC documentation. */
function hlc(wallMs, counter, device8) {
  return `${String(wallMs).padStart(13, '0')}-${counter.toString(16).padStart(4, '0')}-${device8}`;
}

const TASK_FIELDS = [
  'title', 'notes', 'workspace_id', 'area_id', 'project_id', 'section_id', 'parent_task_id',
  'due_date', 'due_time', 'all_day', 'recurrence_rule', 'recurrence_basis', 'priority',
  'is_starred', 'is_completed', 'completed_at', 'estimated_minutes', 'sort_order', 'my_day_date',
  'scheduled_start_min', 'scheduled_duration_min', 'bucket', 'waiting_on', 'waiting_since',
  'follow_up_date', 'reviewed_at', 'is_trashed', 'trashed_at',
];

/** One outbox entry creating a task: every synced task field, all stamped with one clock reading. */
function taskUpsert({ seq, title, wallMs, device8 }) {
  const stamp = hlc(wallMs, seq, device8);
  const values = {
    title,
    workspace_id: 'ws_default',
    area_id: 'area_default',
    all_day: false,
    priority: 0,
    is_starred: false,
    is_completed: false,
    sort_order: seq * 1024,
    is_trashed: false,
  };
  const fields = {};
  for (const name of TASK_FIELDS) fields[name] = { value: name in values ? values[name] : null, hlc: stamp };
  const id = crypto.randomUUID();
  return {
    seq,
    change: { id: `mock-${seq}-${id.slice(0, 8)}`, operation: 'upsert', entity: 'tasks', entityId: id, fields },
  };
}

module.exports = {
  PROTOCOL_VERSION,
  SYNC_SCHEMA_VERSION,
  MAX_BATCH_ITEMS,
  MAX_BATCH_BYTES,
  SECRET_BYTES,
  NONCE_BYTES,
  isHex,
  randomHex,
  mac,
  verifyMac,
  hlc,
  taskUpsert,
  TASK_FIELDS,
};
