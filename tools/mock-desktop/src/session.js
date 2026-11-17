'use strict';
// One connection from a phone, as the desktop's side of SYNC.md sections 8 and 9: first pairing with a one-time token,
// or hello / challenge / auth / hello_ack, then batches and acknowledgements in both directions. It talks to the socket
// only through `send` and `close`, so tests can drive it without a network.
const crypto = require('node:crypto');
const P = require('./protocol');

const TOKEN_TTL_MS = 5 * 60 * 1000;
const MAX_LOGGED_TITLES = 10;

/** The one-time pairing token: single use, five minutes. A new one replaces it as soon as it is used or runs out. */
class PairingToken {
  constructor({ now = Date.now, ttlMs = TOKEN_TTL_MS, onRotate = () => {} } = {}) {
    this.now = now;
    this.ttlMs = ttlMs;
    this.onRotate = onRotate;
    this.rotate(false);
  }

  rotate(notify = true) {
    this.value = crypto.randomBytes(12).toString('base64url');
    this.expiresAt = this.now() + this.ttlMs;
    if (notify) this.onRotate(this);
  }

  /** @returns {'ok' | 'invalid' | 'expired'} */
  consume(candidate) {
    const given = Buffer.from(String(candidate), 'utf8');
    const current = Buffer.from(this.value, 'utf8');
    if (given.length !== current.length || !crypto.timingSafeEqual(given, current)) return 'invalid';
    const expired = this.now() > this.expiresAt;
    this.rotate();
    return expired ? 'expired' : 'ok';
  }
}

const isString = (v) => typeof v === 'string' && v.length > 0;

class Connection {
  constructor({ state, token, send, close, log = () => {} }) {
    this.state = state;
    this.token = token;
    this.sendFrame = send;
    this.closeSocket = close;
    this.log = log;
    this.stage = 'new'; // new, challenged, open, closed
    this.hello = null;
    this.nonce = null;
    this.inFlight = null;
    this.acked = 0;
    this.batches = 0;
  }

  get peer() {
    return this.hello ? this.state.data.peers[this.hello.deviceId] : null;
  }

  receive(frame) {
    if (this.stage === 'closed') return;
    if (!frame || typeof frame.t !== 'string') return this.fail('bad_frame', 'Not a protocol frame');
    switch (frame.t) {
      case 'ping': return this.sendFrame({ t: 'pong' });
      case 'pong': return undefined;
      case 'bye':
      case 'error': return this.end();
      case 'pair': return this.onPair(frame);
      case 'hello': return this.onHello(frame);
      case 'auth': return this.onAuth(frame);
      default:
        if (this.stage !== 'open') return this.fail('auth_required', 'Answer the challenge before sending anything else');
        return this.onOpen(frame);
    }
  }

  /** Called by a timer: an unacknowledged batch is sent again. */
  tick() {
    if (this.stage === 'open' && this.inFlight) this.sendFrame(this.inFlight);
  }

  protocolError() {
    this.fail('bad_frame', 'Frame not understood');
  }

  // --- first pairing ------------------------------------------------------------------------------------------

  onPair(frame) {
    if (this.stage !== 'new') return this.fail('auth_required', 'Pairing is the first thing a connection does');
    if (!isString(frame.otp) || !isString(frame.deviceId)) return this.fail('bad_frame', 'Pairing needs a token and a device id');
    const verdict = this.token.consume(frame.otp);
    if (verdict !== 'ok') {
      return this.fail(verdict === 'expired' ? 'otp_expired' : 'otp_invalid', 'Unknown, used or expired token');
    }
    const secret = P.randomHex(P.SECRET_BYTES);
    const previous = this.state.data.peers[frame.deviceId];
    this.state.data.peers[frame.deviceId] = {
      name: String(frame.deviceName || 'Phone'),
      secret,
      cursor: previous ? previous.cursor : 0,
      pairedAt: new Date().toISOString(),
    };
    this.state.save();
    this.log({ event: 'paired', deviceId: frame.deviceId, deviceName: frame.deviceName });
    return this.sendFrame({
      t: 'pair_ok',
      deviceId: this.state.data.deviceId,
      deviceName: this.state.data.name,
      deviceSecret: secret,
    });
  }

  // --- challenge and answer -----------------------------------------------------------------------------------

  onHello(frame) {
    if (this.stage === 'open') return this.sendHelloAck(false);
    if (this.stage === 'challenged') return this.sendFrame({ t: 'challenge', nonce: this.nonce });
    if (!isString(frame.deviceId) || !this.state.data.peers[frame.deviceId]) {
      return this.fail('unknown_peer', 'This device is not paired');
    }
    this.hello = frame;
    this.nonce = P.randomHex(P.NONCE_BYTES);
    this.stage = 'challenged';
    return this.sendFrame({ t: 'challenge', nonce: this.nonce });
  }

  onAuth(frame) {
    const peer = this.peer;
    if (!peer || this.stage === 'new') return this.fail('auth_required', 'No challenge was sent');
    if (!P.verifyMac(peer.secret, this.nonce, this.hello.deviceId, frame.mac)) {
      return this.fail('auth_failed', 'Wrong answer');
    }
    const first = this.stage !== 'open';
    this.stage = 'open';
    if (this.hello.protocolVersion !== P.PROTOCOL_VERSION || this.hello.syncSchemaVersion !== P.SYNC_SCHEMA_VERSION) {
      return this.fail('version_mismatch', 'Update OS11 on both devices');
    }
    if (first) this.log({ event: 'authenticated', deviceId: this.hello.deviceId });
    return this.sendHelloAck(first);
  }

  sendHelloAck(first) {
    // A repeated hello or auth (the answer was lost) is answered again without moving the send position backwards.
    if (first) this.acked = Number(this.hello.cursor) || 0;
    this.sendFrame({
      t: 'hello_ack',
      deviceId: this.state.data.deviceId,
      protocolVersion: P.PROTOCOL_VERSION,
      syncSchemaVersion: P.SYNC_SCHEMA_VERSION,
      cursor: this.peer.cursor,
    });
    if (this.inFlight) this.sendFrame(this.inFlight);
    else this.nextBatch();
  }

  // --- changes in both directions -----------------------------------------------------------------------------

  onOpen(frame) {
    switch (frame.t) {
      case 'changes': return this.onChanges(frame);
      case 'ack': return this.onAck(frame);
      case 'resync_request': return this.sendFrame({ t: 'error', code: 'resync_unsupported', message: 'Full resync is not built yet' });
      default: return undefined;
    }
  }

  onChanges(batch) {
    if (!Array.isArray(batch.items) || !isString(batch.batchId)) return this.fail('bad_frame', 'A batch needs an id and items');
    const peer = this.peer;
    const fresh = batch.items.filter((item) => item.seq > peer.cursor).sort((a, b) => a.seq - b.seq);
    if (fresh.length > 0) {
      const titles = fresh.map((item) => item.change?.fields?.title?.value).filter((t) => t !== undefined && t !== null);
      peer.cursor = Math.max(peer.cursor, Number(batch.toSeq) || 0, fresh[fresh.length - 1].seq);
      this.state.save();
      // A real session sends thousands of changes; the log shows how many and the first few titles, not all of them.
      this.log({
        event: 'applied',
        deviceId: this.hello.deviceId,
        count: fresh.length,
        titles: titles.slice(0, MAX_LOGGED_TITLES),
        cursor: peer.cursor,
      });
    }
    // An old or repeated batch is acknowledged again and applied never.
    this.sendFrame({ t: 'ack', batchId: batch.batchId, upToSeq: batch.toSeq });
  }

  onAck(ack) {
    if (!this.inFlight || this.inFlight.batchId !== ack.batchId) return;
    this.acked = Math.max(this.acked, this.inFlight.toSeq);
    this.inFlight = null;
    this.nextBatch();
  }

  nextBatch() {
    if (this.inFlight) return;
    const items = [];
    let bytes = 0;
    for (const entry of this.state.data.outbox) {
      if (entry.seq <= this.acked) continue;
      const size = Buffer.byteLength(JSON.stringify(entry), 'utf8');
      if (items.length >= P.MAX_BATCH_ITEMS || (items.length > 0 && bytes + size > P.MAX_BATCH_BYTES)) break;
      items.push(entry);
      bytes += size;
    }
    if (items.length === 0) return;
    const fromSeq = items[0].seq;
    const toSeq = items[items.length - 1].seq;
    this.batches += 1;
    this.inFlight = { t: 'changes', batchId: `m-${fromSeq}-${toSeq}-${this.batches}`, fromSeq, toSeq, items };
    this.sendFrame(this.inFlight);
    this.log({ event: 'sent', count: items.length, fromSeq, toSeq });
  }

  // --- ending -------------------------------------------------------------------------------------------------

  fail(code, message) {
    if (this.stage !== 'closed') this.sendFrame({ t: 'error', code, message });
    this.log({ event: 'refused', code });
    this.end();
  }

  end() {
    if (this.stage === 'closed') return;
    this.stage = 'closed';
    this.closeSocket();
  }

  /** The socket went away. */
  closed() {
    if (this.stage !== 'closed') this.log({ event: 'session_end' });
    this.stage = 'closed';
  }
}

module.exports = { Connection, PairingToken, TOKEN_TTL_MS };
