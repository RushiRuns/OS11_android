#!/usr/bin/env node
'use strict';
// A stand-in for the OS11 desktop's sync server, for developing and testing the phone before the real one exists
// (SYNC.md section 11). It speaks the protocol of SYNC.md sections 8 and 9 over wss with a self-signed certificate,
// shows a pairing QR code, and offers a few sample tasks to every paired phone. Development tooling only.
//
//   node src/server.js [--port 7411] [--host <ip in the QR>] [--name "Mock desktop"] [--outbox 3]
//                      [--state <folder>] [--fresh] [--json] [--advertise]
//                      [--forget-cursors] [--more-tasks 5] [--drop-after 3] [--duplicate] [--slow-acks 400]
//
// The last four make trouble on purpose, to see how the phone copes (SYNC.md section 11, fault injection):
//   --forget-cursors  the desktop forgets how far it applied each phone, so the phone sends its whole outbox again
//   --more-tasks K    adds K new sample tasks to what the desktop offers
//   --drop-after N    cuts the connection (no goodbye, the last acknowledgement is lost) once N batches from the phone
//                     have arrived; only the first time, so the next session can finish
//   --duplicate       sends every batch and every acknowledgement twice
//   --slow-acks MS    holds every acknowledgement back by MS milliseconds, so a long session lasts long enough to
//                     interrupt by hand (a sync of 4,000 changes otherwise ends in about three seconds)
//
// --advertise announces the server on the local network as `_os11-sync._tcp` with the TXT records `dev` (this desktop's
// device id) and `v` (the protocol version), as the real desktop's `bonjour-service` will (SYNC.md section 9). It needs
// the optional package: npm install --ignore-scripts bonjour-service@1.4.4
const https = require('node:https');
const os = require('node:os');
const path = require('node:path');
const { ensureCertificate } = require('./cert');
const P = require('./protocol');
const { Connection, PairingToken } = require('./session');
const { open } = require('./state');

function parseArgs(argv) {
  const options = { port: 7411, host: null, name: 'Mock desktop', outbox: 3, state: path.join(__dirname, '..', '.state'), fresh: false, json: false, advertise: false, forgetCursors: false, moreTasks: 0, dropAfter: 0, duplicate: false, slowAcks: 0 };
  for (let i = 0; i < argv.length; i += 1) {
    const flag = argv[i];
    const next = () => argv[++i];
    if (flag === '--port') options.port = Number(next());
    else if (flag === '--host') options.host = next();
    else if (flag === '--name') options.name = next();
    else if (flag === '--outbox') options.outbox = Number(next());
    else if (flag === '--state') options.state = path.resolve(next());
    else if (flag === '--fresh') options.fresh = true;
    else if (flag === '--json') options.json = true;
    else if (flag === '--advertise') options.advertise = true;
    else if (flag === '--forget-cursors') options.forgetCursors = true;
    else if (flag === '--more-tasks') options.moreTasks = Number(next());
    else if (flag === '--drop-after') options.dropAfter = Number(next());
    else if (flag === '--duplicate') options.duplicate = true;
    else if (flag === '--slow-acks') options.slowAcks = Number(next());
    else throw new Error(`Unknown option ${flag}`);
  }
  return options;
}

/** The address the phone should use: the first private IPv4 address of this computer. */
function lanAddress() {
  const all = Object.values(os.networkInterfaces()).flat().filter((a) => a && a.family === 'IPv4' && !a.internal);
  const isPrivate = (a) => /^(10\.|192\.168\.|172\.(1[6-9]|2\d|3[01])\.)/.test(a.address);
  return (all.find(isPrivate) || all[0] || { address: '127.0.0.1' }).address;
}

/** Announces the server on the network. Loaded only on request, so the mock runs without the package. */
function advertise(state, port, log) {
  let Bonjour;
  try {
    ({ Bonjour } = require('bonjour-service'));
  } catch {
    throw new Error('--advertise needs the bonjour-service package: npm install --ignore-scripts bonjour-service@1.4.4');
  }
  const bonjour = new Bonjour();
  const txt = { dev: state.data.deviceId, v: String(P.PROTOCOL_VERSION) };
  const service = bonjour.publish({ name: `OS11 ${state.data.name}`, type: 'os11-sync', protocol: 'tcp', port, txt });
  log({ event: 'advertising', type: '_os11-sync._tcp', name: service.name, port, txt });
  return { stop: (done) => bonjour.unpublishAll(() => { bonjour.destroy(); done(); }) };
}

async function main() {
  const options = parseArgs(process.argv.slice(2));
  const state = open(options.state, {
    fresh: options.fresh,
    outboxSize: options.outbox,
    name: options.name,
    forgetCursors: options.forgetCursors,
    moreTasks: options.moreTasks,
  });
  const { key, cert, fingerprint } = ensureCertificate(options.state);
  const log = (event) => {
    if (options.json) console.log(JSON.stringify(event));
    else if (event.event !== 'pairing') console.log(`[mock-desktop] ${JSON.stringify(event)}`);
  };

  const token = new PairingToken({ onRotate: () => showPairing().catch(() => {}) });
  let host = options.host;
  let port = options.port;

  async function showPairing() {
    const payload = { v: 1, host, port, fp: fingerprint, otp: token.value, dev: state.data.deviceId, name: state.data.name };
    log({ event: 'pairing', payload });
    if (options.json) return;
    const QRCode = require('qrcode');
    const text = JSON.stringify(payload);
    const png = path.join(__dirname, '..', 'pairing-qr.png');
    await QRCode.toFile(png, text, { width: 520, margin: 4 });
    console.log(await QRCode.toString(text, { type: 'terminal', small: true }));
    console.log(`Pairing code for ${host}:${port}, valid for 5 minutes, works once.`);
    console.log(`The same code as a picture: ${png}`);
  }

  const server = https.createServer({ key, cert, minVersion: 'TLSv1.2' });
  // The WebSocket library is loaded here and not at the top so that the tests of the protocol need no packages.
  const { WebSocketServer } = require('ws');
  const wss = new WebSocketServer({ server, maxPayload: 2 * 1024 * 1024 });

  let dropped = false;
  wss.on('connection', (ws) => {
    let batchesFromPhone = 0;
    const connection = new Connection({
      state,
      token,
      log,
      send: (frame) => {
        const text = JSON.stringify(frame);
        const deliver = () => {
          if (ws.readyState !== ws.OPEN) return;
          ws.send(text);
          if (options.duplicate && (frame.t === 'changes' || frame.t === 'ack')) ws.send(text);
        };
        if (options.slowAcks > 0 && frame.t === 'ack') setTimeout(deliver, options.slowAcks);
        else deliver();
      },
      close: () => ws.close(1000, 'done'),
    });
    const timer = setInterval(() => connection.tick(), 5000);
    ws.on('message', (data, isBinary) => {
      if (isBinary) return;
      let frame;
      try {
        frame = JSON.parse(data.toString('utf8'));
      } catch {
        connection.protocolError();
        return;
      }
      connection.receive(frame);
      if (frame.t === 'changes') batchesFromPhone += 1;
      if (options.dropAfter > 0 && !dropped && batchesFromPhone >= options.dropAfter) {
        dropped = true;
        log({ event: 'dropped', afterBatches: batchesFromPhone });
        ws.terminate();
      }
    });
    ws.on('close', () => {
      clearInterval(timer);
      connection.closed();
    });
    ws.on('error', () => {});
  });

  await new Promise((resolve) => server.listen(options.port, '0.0.0.0', resolve));
  port = server.address().port;
  host = host || lanAddress();
  log({ event: 'listening', host, port, fingerprint, deviceId: state.data.deviceId, name: state.data.name });
  if (!options.json) console.log(`Mock desktop "${state.data.name}" listening on wss://${host}:${port}`);
  await showPairing();

  // A token that nobody used is replaced when its five minutes are up.
  setInterval(() => {
    if (Date.now() > token.expiresAt) token.rotate();
  }, 10_000).unref();

  const advertiser = options.advertise ? advertise(state, port, log) : null;

  const stop = () => {
    const done = () => server.close(() => process.exit(0));
    if (advertiser) advertiser.stop(done);
    else done();
  };
  process.on('SIGINT', stop);
  process.on('SIGTERM', stop);
}

main().catch((error) => {
  console.error(`mock-desktop: ${error.message}`);
  process.exit(1);
});
