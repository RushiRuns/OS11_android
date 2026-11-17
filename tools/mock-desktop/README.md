# OS11 mock desktop

A stand-in for the OS11 desktop's sync server, for developing and testing the phone before the real one exists
(SYNC.md section 11). **Development tooling only. It never ships in the app.**

It speaks the protocol of SYNC.md sections 8 and 9 over `wss://` with a self-signed certificate, shows a pairing QR code,
and offers a few sample tasks to every paired phone. It was written from SYNC.md, not from the Android code, so a
misreading that both sides share cannot hide: `app/.../MockDesktopIntegrationTest.kt` runs the phone's real pairing,
pinned-TLS transport and session code against it.

## Setup (once)

Needs Node 20+ and OpenSSL (it comes with Git for Windows). In this folder:

```
npm install --ignore-scripts
```

That installs two packages, pinned to exact versions in `package-lock.json`: `ws` 8.18.0 (the WebSocket server) and
`qrcode` 1.5.4 (the pairing code picture), plus the small helpers `qrcode` needs.

## Run it

```
npm start
```

It prints a QR code in the terminal and saves the same code as `pairing-qr.png` in this folder. Open the picture on the
computer's screen and scan it with OS11 on the phone: Settings, Sync (preview), Scan pairing code. The phone and the
computer must be on the same Wi-Fi. A code works once and for five minutes; a new one is shown after each use.

Options: `--port 7411`, `--host <ip>` (the address put in the code; default is this computer's first private IPv4
address), `--name "Mock desktop"`, `--outbox 3` (how many sample tasks), `--state <folder>`, `--fresh` (forget the
certificate, the identity and every paired phone), `--json` (one JSON event per line, no QR; the integration test uses
this), `--advertise` (announce the server on the network as `_os11-sync._tcp`, so the phone can find it without the
address in the code; needs one more package, see below).

Five more options make trouble on purpose, to see how the phone copes (SYNC.md section 11, fault injection):

| Option | What it does |
|---|---|
| `--forget-cursors` | forgets how far the desktop has applied each phone, so the phone sends its whole outbox again (thousands of changes on a used phone: a long session to cut) |
| `--more-tasks K` | adds `K` new sample tasks (`Mock task 4`, ...) to what the desktop offers, so the phone has something new to receive |
| `--drop-after N` | cuts the connection (no goodbye, the last acknowledgement is lost) once `N` batches from the phone have arrived; only the first time, so the next session can finish |
| `--duplicate` | sends every batch and every acknowledgement twice |
| `--slow-acks MS` | holds every acknowledgement back by `MS` milliseconds, so a long session lasts long enough to interrupt by hand (4,000 changes otherwise take about three seconds) |

They apply to the next start and are not remembered, except that the cursors and sample tasks they change are saved with the
rest of the state.

State lives in `.state/` (git-ignored): the certificate and key, this desktop's identity, the paired phones with their
secrets, and the sample tasks. Pairing again with a phone that is already known keeps how far the desktop has applied it.

## Letting the phone find it (`--advertise`)

The real desktop will announce itself with `bonjour-service`, so the mock does the same, with the same package. It is
loaded only when you pass `--advertise`:

```
npm install --ignore-scripts bonjour-service@1.4.4
node src/server.js --host <ip> --advertise
```

The announcement is the service `_os11-sync._tcp` on the server's port, with two TXT records: `dev` (the desktop's device
id, a hint for the phone to tell desktops apart) and `v` (the protocol version). Windows may ask to let Node use the
network the first time. Discovery only supplies an address: the phone still checks the pinned certificate when it connects.

## What it does and does not do

Does: first pairing with a one-time token; challenge-response with the shared device secret; `hello_ack` with the
cursor; batches of at most 200 items and 256 KB, one in flight, resent every 5 s until acknowledged; applying and
acknowledging the phone's batches (the same batch twice is acknowledged and applied once); refusing with the codes of
SYNC.md (`otp_invalid`, `otp_expired`, `unknown_peer`, `auth_required`, `auth_failed`, `version_mismatch`).

Does not: merge anything. It logs what it receives (`applied` events with the task titles) and keeps only a cursor per
phone. The sample tasks are placeholders with every synced task field, in the shape the phone writes, so the phone's
apply code gets realistic input; they are not a database. No full resync, no blobs (S3). It advertises on the network only with
`--advertise`.

## Tests

```
npm test
```

23 tests with Node's built-in runner (no packages needed): the shared auth vectors
(`domain/src/test/resources/vectors/sync/auth_vectors.json`, the same file the Android tests read), and the session
state machine from pairing through batching, duplicates, lost frames and every refusal.
