# OS11 Android - Sync Design

> Sync is built into the data layer from day one. The transport is added later.
> No cloud. No accounts. Nothing that costs money to run.
> This file defines the contract both the Android app and the desktop app must implement.
> Where this contract differs from the desktop ARCHITECTURE.md Phase 2 section, the differences are listed in "Desktop-Side Changes Required" at the bottom. They need a desktop ADR before either side ships sync.

---

## 1. Goals and Non-Goals

**Goals**
- Phone and desktop converge to the same data after any sequence of offline edits.
- Works with no internet. Works on the same Wi-Fi. Free.
- Every device is fully usable offline, forever. Sync is an add-on, not a dependency.
- Re-delivering, reordering, or duplicating messages never corrupts anything.

**Non-goals (v1)**
- Real-time collaborative text editing (no CRDT text merge).
- Syncing over the internet or through any relay we operate.
- Multi-user permissions (Phase 2 collaboration reuses this layer later).
- Live syncing of a running Pomodoro timer.

---

## 2. How It Works in One Page

```
Every local write (TrackedWriter, one DB transaction):
  data row  +  sync_field_clock (HLC per changed field/group)  +  sync_queue row
  (deletes: tombstone instead of field clocks)

SyncEngine (when a transport is connected):
  1. handshake and auth
  2. send outbox rows for that peer, starting at its cursor
  3. receive the peer's rows
  4. ApplyRemoteWriter merges each incoming field by HLC (per-field last write wins)
  5. ack, advance cursors, re-queue applied changes for other peers

Merge is idempotent and order-independent, so retries and duplicates are harmless.
```

---

## 3. Components

| Component | Layer | Job |
|---|---|---|
| `Hlc`, `HlcClock` | `:domain/logic/sync` | Hybrid logical clock value and generator |
| `MergeGroups` | `:domain/logic/sync` | Which fields merge together |
| `Merge` | `:domain/logic/sync` | Pure function: local clocks + incoming change -> decision |
| `ChangeSet`, `FieldWrite` | `:domain/model` | Wire-neutral change representation |
| `TrackedWriter` | `data/sync` | The only local writer of synced tables |
| `ApplyRemoteWriter` | `data/sync` | The only remote writer of synced tables |
| `OutboxStore` | `data/sync` | Reads and acks `sync_queue` |
| `SyncEngine` | `service/sync` | Orchestrates a sync session over a transport |
| `SyncTransport` | interface in `service/sync` | Sends and receives frames. Knows nothing about data |
| `LanWebSocketTransport` | `data/sync` | Real transport (OkHttp WebSocket + TLS pinning) |
| `FakeTransport` | test source set | In-memory pair of connected transports |
| `PairingService` | `service/sync` | QR payload, pairing, secrets |
| `DiscoveryService` | `platform/` | NsdManager browse for the desktop service |

### Interfaces (contract, not full code)

```kotlin
// :domain
@JvmInline value class Hlc(val raw: String) : Comparable<Hlc> {
    override fun compareTo(other: Hlc) = raw.compareTo(other.raw)   // lexicographic == chronological
}

interface HlcClock {
    fun tick(): Hlc                     // local event
    fun receive(remote: Hlc): Hlc       // fold in a remote value
}

data class FieldWrite(val value: JsonElement, val hlc: Hlc)      // JsonNull = column set to NULL

data class Change(
    val id: String,                     // idempotency key
    val operation: Operation,           // UPSERT or DELETE
    val entity: String,                 // table name
    val entityId: String,               // row id or composite key
    val fields: Map<String, FieldWrite>,// empty for DELETE
    val deleteHlc: Hlc?,                // set for DELETE
)

// :app
interface SyncTransport {
    val state: StateFlow<TransportState>
    suspend fun connect(peer: PairedPeer)
    suspend fun send(frame: SyncFrame)
    val incoming: Flow<SyncFrame>
    suspend fun close()
}
```

The engine depends on `SyncTransport` only. Everything in section 6 onward about WebSockets lives inside `LanWebSocketTransport`.

---

## 4. Hybrid Logical Clock

A device's wall clock can be wrong. An HLC keeps ordering sane while staying close to real time.

**Format (string-comparable):** `<wallMs 13 digits zero-padded>-<counter 4 hex>-<device 8 hex>`

Example: `1760086800000-0003-9f3c21ab`

`device` is the first 8 hex characters of `local_identity.id` without dashes. (Until 2026-11-17 the Android clock was made with the placeholder id `"local-device"`, so the changes it stamped before the fix carry the device part `localdev`. A receiver accepts exactly that value for them; the phone now binds its clock to its real id and refuses to stamp before it knows it.) Plain string comparison gives chronological order, with the device suffix as the last tiebreaker.

**Local event:**
```
now = clock.wallMs
if now > last.wall:  wall = now;        counter = 0
else:                wall = last.wall;  counter = last.counter + 1
```

**Receiving a remote HLC:**
```
wall = max(last.wall, remote.wall, now)
counter =
  if wall == last.wall && wall == remote.wall: max(last.counter, remote.counter) + 1
  elif wall == last.wall:                      last.counter + 1
  elif wall == remote.wall:                    remote.counter + 1
  else:                                        0
```

**Persistence:** the latest HLC lives in a one-row table `sync_local_state`. It is updated inside the same transaction as every write that ticks it, so a crash can never reuse a value.

**Clock-skew guard:** if an incoming HLC has `wall > now + 24h`, the whole batch is **quarantined, not applied**, and the user sees "The other device's clock looks wrong." One badly set clock must not be able to win every future conflict. Quarantined batches are retried after the user fixes the clock or taps Apply Anyway.

**Seed HLC:** rows created by first-launch seeding (default workspace, default area, default settings) use the constant `0000000000000-0000-00000000`. Any real edit on either device beats it, so identical seeds never conflict.

---

## 5. Change Capture

### Merge groups

Per-field last-write-wins breaks when fields depend on each other. If the phone moves a task to Someday (`bucket`, clearing `due_date`) while the desktop sets a due date (clearing `bucket`), field-by-field merging could keep both and violate the rule that they are mutually exclusive.

So some fields merge **as a group**. When any field in a group is written, the payload carries **every field in the group** with the **same HLC**. The group with the highest HLC wins whole.

| Entity | Group | Fields |
|---|---|---|
| tasks | `when` | `bucket`, `due_date`, `due_time`, `all_day`, `recurrence_rule`, `recurrence_basis` |
| tasks | `waiting` | `waiting_on`, `waiting_since`, `follow_up_date` |
| tasks | `completion` | `is_completed`, `completed_at` |
| tasks | `trash` | `is_trashed`, `trashed_at` |
| tasks | `placement` | `area_id`, `project_id`, `section_id`, `parent_task_id` |
| tasks | `myday` | `my_day_date`, `scheduled_start_min`, `scheduled_duration_min` |
| projects | `status` | `status`, `due_date` |
| goals | (none) | Goals are device-local in v1.1 (ADR-A15, ADR-A17); no merge groups |

Every other synced field is its own one-field group. `sort_order`, `title`, `notes`, `priority`, `is_starred`, `reviewed_at`, `estimated_minutes` and the rest are plain independent fields.

`MergeGroups` in `:domain` is the single source of truth and is covered by shared test vectors. The desktop must use the identical table.

After a merge, a `normalize` step re-checks invariants (bucket and due date exclusive, scheduled pair both-or-neither, placement consistency). If a violation somehow remains, the repair is deterministic and logged.

### TrackedWriter

All local writes to synced tables go through it. Inside one Room transaction:

1. Read current row (if update).
2. Compute changed fields. Expand to full groups.
3. `hlc = clock.tick()` once for the write. Stamp every field and group in the write with it.
4. Write the data row.
5. Upsert `sync_field_clock` rows.
6. Append one `sync_queue` row (`upsert`, payload = `{ field: { value, hlc } }`).
7. Update `sync_local_state.last_hlc`.

If nothing changed, nothing is written and nothing is queued.

Fields that are `local` or `derived` (see SCHEMA.md) are written in the same transaction but get no clock and never appear in a payload.

### Deletes

- **Trash** (`is_trashed`): an ordinary `trash` group write. Syncs like any edit. Restore is another write.
- **Permanent delete** (empty trash, 30-day purge, removing a tag or link): a **tombstone** in `sync_tombstone` with the delete HLC, plus a `sync_queue` row (`delete`), plus the physical row delete. All one transaction.
- **Cascades:** if deleting a row removes children through `ON DELETE CASCADE`, the repository enumerates the children and writes their tombstones in the same transaction. A cascade without tombstones is a bug (architecture test checks the repository delete paths).

**Resurrection rule:** an incoming upsert for an entity with a local tombstone is applied only if **its field HLCs beat the tombstone HLC**. Otherwise it is ignored. A newer edit after a delete on another device deliberately brings the row back.

> **Decided 2026-11-12 (ADR-A18; the owner approved "keep the data"; the desktop still needs its own ADR).** Found by the
> two-device simulator (`ConvergenceTest`). The resurrection rule above cannot converge when a delete is a *physical* delete. Example: both devices
> hold task T with a title and notes. Device B deletes T. Before it hears of that, device A edits the title. A keeps the
> whole row (its edit is newer than the delete, so the delete is ignored). B, on receiving the edit, can only rebuild a row
> from the one field the edit carried: the notes are gone on B and kept on A, and they never reconcile. About one random
> sequence in six diverges this way.
>
> The fix is that **a deleted row keeps its field values and clocks next to the tombstone** until the tombstone is purged
> (retention below). Then every piece of a row is a register that only moves forward (each merge group by its clock, the
> tombstone as the newest delete clock), so merging is commutative, associative and idempotent, and the row *shows* when it
> has no tombstone or some group is newer than the tombstone. `RemoteApply` and `RowState.isVisible` in `:domain` implement
> exactly this and the simulator converges on 3,000 random sequences. What it costs on Android: a permanent delete keeps
> the row's data (in `sync_tombstone`, as a snapshot, or by hiding the row) for 90 days instead of dropping it at once;
> cascades keep each child the same way. The desktop must do the same (item 16 in section 12). Where the Android app keeps
> that data (a `snapshot` column on `sync_tombstone`) is a database change that is not built yet; see ADR-A18.

**Tombstone retention:** 90 days **and** acknowledged by every trusted peer. A peer unseen for more than 90 days must do a full resync (section 8) on return, because it may still hold rows whose tombstones are gone.

---

## 6. Merge

`Merge` is a pure function in `:domain`.

```
for each field group G in the incoming change:
    local = clock row for (entity, id, G)       // may be absent
    if local is absent:                  apply
    elif incoming.hlc > local.hlc:       apply   (log a conflict if concurrent, see below)
    else:                                keep local (log a conflict if concurrent)

DELETE (ADR-A18):
    tombstone = max(tombstone, deleteHlc)      // never drops the row's data
    the row SHOWS if it has no tombstone or some group clock is newer than the tombstone
```

Properties the tests assert:
- **Idempotent:** applying the same change twice equals applying it once.
- **Commutative:** applying A then B equals B then A.
- **Convergent:** any two devices that have seen the same set of changes hold identical data (`ConvergenceTest`, 3,000
  random sequences with creates, edits and permanent deletes, plus the shared vectors in `vectors/sync/`).

### Conflict log

A conflict is recorded when **both sides changed the same group since the last successful sync with that peer** and the values differ. The losing value goes into `sync_conflict_log`. The task detail sheet shows "Changed on another device" with the losing value and a Restore action. Restore is an ordinary new write.

**Known limitation:** `title` and `notes` are single-value last-write-wins. If both devices edit the same note offline, one version loses whole. The conflict log keeps the loser so nothing is silently destroyed. No attempt is made to merge text.

---

## 7. Special Cases

### Natural-key collisions (tags)

`tags.name` is UNIQUE. Two devices that each create the tag "work" offline create two rows with different IDs.

When applying a remote tag upsert whose `name` already exists locally under a different ID:
1. The **lower ID** (string comparison) is the winner.
2. All `task_tags` rows pointing at the loser are repointed to the winner (tracked writes, so they sync).
3. The loser tag gets a tombstone.
4. Both devices apply the same rule independently and land on the same winner.

### Missing parent

A change can arrive before its parent (a task for a project that has not arrived yet). Such changes go into `sync_pending` and are retried whenever any change for the awaited entity is applied. Entries older than 14 days are dropped and logged.

### Subtask cycles

Two devices can each nest a task under the other. After applying a `placement` change, the cycle check runs. If it finds a cycle, the task whose placement has the highest HLC in the cycle is put back at the top level (its `parent_task_id` is cleared), on whichever device finds the cycle, so both land on the same result, and the event goes to the conflict log. (A device has no history to go back to "the previous parent": the older placements are not kept.) A dependency cycle removes the link with the highest `present` clock.

### Ordering collisions

Two devices inserting between the same neighbors can produce equal `sort_order`. Display order is `(sort_order, id)`, so every device orders identically with no write needed. A rebalance (when the gap between neighbors is too small) is a normal tracked service operation.

### Recurring tasks

If both devices complete a recurring task before syncing, both would create the next occurrence. The next occurrence's ID is `uuidv5(OS11_NAMESPACE, "occurrence:" + sourceTaskId + ":" + occurrenceDate)`. Both devices generate the **same ID**, so the two creates merge into one row.

**Which date `occurrenceDate` is.** Both apps must compute it the same way, or the IDs differ and the task appears twice. It is the new occurrence's `due_date`, worked out on calendar dates (`YYYY-MM-DD`) only, never on instants or UTC dates:

- `fixed`: the first date of the rule after the completed task's `due_date`. A repeating task can have no `due_date` (a repeat saved with no date and no time is the rule alone): it counts from the local calendar date of the completion, whichever its basis.
- `after_completion`: the first date of the rule after the **local calendar date of the completion**, on the completing device: its own time zone, with the day changing at midnight. The `day_starts_at` setting does not apply here, so that the result never depends on whether a setting has synced.

Example: a daily `after_completion` task completed at 02:00 on 25 November in India (24 November in UTC) is next due on 26 November.

### Repeating tasks with a time

A task is a repeating task with a time when it has `recurrence_rule`, `due_date` and `due_time`, and `all_day = 0`. No other field or table is involved, so nothing new syncs. `due_time` is a wall-clock time, `HH:mm` or `HH:mm:ss`; both apps read both. A repeat set with a time on a task with no date gets the first day that fits: today if the time is still ahead, otherwise tomorrow, moved on to one of the rule's weekdays if it names some (`firstRepeatDay` on the computer, `RepeatTime.firstDay` on the phone), and the task leaves its bucket.

- While the task is open and the device's local date and time are before `due_date` + `due_time`, it and its subtasks are left out of the working lists (My Day, Inbox, areas, projects, tags and the like). Planned, search and calendar views still show it.
- On its due date it is in My Day even when "Show tasks due today in My Day" is off.
- When the moment arrives, **each device raises its own notification**. No `reminders` row is written, so the two devices cannot create duplicates.
- Completing it creates the next occurrence as above, with the same `due_time` and `all_day`.

"Show tasks due today in My Day" is a per-device setting and does not sync.

### Device ID placeholder

Rows written with `created_by_device = 'local'`, `author_device_id = 'local'`, or `reactor_device_id = 'local'` are rewritten to the real `local_identity.id` before the first send.

### Settings

Only the allowlist in SCHEMA.md syncs. Each syncs as a `settings` entity keyed by `key`.

### Reminders

The reminder definition (`task_id`, `remind_at`) syncs. Fired and snoozed state does not. Each device fires its own alert. A reminder created on the desktop will notify on the phone too. That is intended.

### Attachment blobs

Metadata rows sync like anything else. File bytes move separately, over the same connection, after the changes of both
sides have been exchanged (**as built 2026-11-18, both sides; the frame fields below were not in the first version of this
document and are defined here**):

- **Which rows.** An `attachments` row with `is_link = 0` whose file is not on this device. The receiver sets
  `blob_state = 'pending'` and asks for it. Links have no file.
- **Where the file goes.** `<attachments folder>/<task id>/<attachment id><extension>`. The `filename` and `original_name` the
  peer sent are never used as a path: only the extension is taken from `filename` (`[A-Za-z0-9]{1,10}` after the last
  dot, else none). A task id or attachment id that is not `[A-Za-z0-9_-]{1,64}` is refused (nothing is written).
- **Size limit.** A file over `sync_attachment_max_mb` (default 25 MB, the constant on the desktop) is not asked for and,
  if asked for, not sent (`blob_offer` with `status: "too_large"`). The row shows "Too large to sync."
- **One at a time.** A device has at most one download in flight per connection and answers one request at a time; both
  directions can run at once (a phone downloads while it serves).
- **Frames** (JSON text unless said):
  - `blob_request` `{ attachmentId, offset }`, receiver to sender: send this file from byte `offset`. The first request has
    `offset` 0, or the length of the partial file left by an interrupted transfer (resume by offset).
  - `blob_offer` `{ attachmentId, status, sizeBytes, sha256, offset, length }`, sender to receiver, the answer to a request.
    `status` is `ok`, `missing` (this device has no file for that row) or `too_large`. With `ok`: `sizeBytes` and `sha256`
    (lowercase hex SHA-256 of the **whole** file) describe the file, and `length` bytes follow in chunks starting at
    `offset`, where `length = min(1 MiB, sizeBytes - offset)`. With any other status no bytes follow and the other fields
    are 0 or empty.
  - **Chunk (binary frame):** byte 0 is `0x01`; byte 1 is `n`, the length of the attachment id in UTF-8 bytes (1 to 255);
    then the `n` id bytes; then 8 bytes, the offset of the first data byte, big-endian; then 1 to 65,536 bytes of data. A
    binary frame that does not start with `0x01` is ignored; one that is cut short or names an offset the receiver did not
    ask for is ignored too (the retry timer asks again).
  - `blob_done` `{ attachmentId, sizeBytes, sha256 }`, sender to receiver, after the last chunk of the file.
  - The sender sends one window (`length` bytes, at most 1 MiB) per request and then waits. When the receiver has received
    the window and the file is not complete it sends the next `blob_request` with the new offset. That is the flow control: a
    slow peer is never sent more than 1 MiB at a time (OkHttp closes a connection whose send queue passes 16 MiB).
- **Checking.** On `blob_done` the receiver hashes the whole partial file; if the size and SHA-256 are the ones announced it
  moves the file into place and sets `blob_state = 'present'`. Otherwise it deletes the partial file, sets
  `blob_state = 'missing'` and asks again in the next session. A file that changed on the sender while it was being sent
  fails this check, so it is never kept half old and half new.
- **Resume and loss.** A request or window that gets no answer is sent again by the same retry timer as batches (5 s).
  A dropped connection leaves the partial file (`<id><extension>.part`); the next session continues at its length.
- **Delete.** When an attachment row is deleted (by either device) its file is deleted on the device that applies it.
- **When.** After the changes of both sides are exchanged and the session has nothing else to send; the session does not
  end (no `bye`) while a transfer is in progress. Sync runs on Wi-Fi only (section 10), so a transfer never uses mobile data.
- **State on the phone** (`blob_state`, local): `present`; `pending` (wanted, not here yet); `missing` (the other device said
  it has no file, or the check failed). The strip shows "Not downloaded yet", "Not available on the other device" and
  "Too large to sync (limit 25 MB)".

---

## 8. Sessions, First Pairing, Resync

### Normal session

```
client                                   server (desktop)
  | -- hello (ids, versions, cursor) --->  |
  | <-- challenge (nonce) ----------------- |
  | -- auth (HMAC) ----------------------> |
  | <-- hello_ack (versions, cursor) ----- |
  | <==== changes / ack in both directions ====> |
  | <-- ping / pong every 20 s ----------> |
  | -- bye -------------------------------> |
```

The version check compares `protocol_version` and `sync_schema_version`. `sync_schema_version` is a separate integer from the Room version: it bumps only when synced fields, entities, or merge groups change. A mismatch refuses the session with "Update OS11 on both devices", and neither side writes anything.

### First pairing and resync

Both devices already hold data. The exchange is a **full snapshot**: every synced row as an upsert with its stored field clocks, plus all tombstones. Because the merge is per-field and idempotent, two non-empty databases simply combine. Seed rows have the seed HLC and deterministic IDs, so they collapse into one.

**On the phone** the first-pairing snapshot is the "Send everything" button on the Sync screen: it queues every synced row (with the clocks it already has) and every tombstone as ordinary `changes`, so a computer that never saw them receives them. It is a button and not automatic because it sends whatever is on the phone, test data included. Sending twice changes nothing.

#### Snapshot, `resync_request` and the cursor check (as built 2026-11-18, both sides)

- **Snapshot.** Every synced row as an `upsert` with its stored field clocks, plus every tombstone as a `delete`, appended to
  the sender's outbox as ordinary changes (so batching, acks and cursors work unchanged). Applying one twice changes nothing.
  It goes to every peer that reads the outbox; with one phone and one desktop that is nobody else. A snapshot is not queued
  again for a peer while an earlier one has not been fully acknowledged by it (the marker is `snapshot_through:<peer id>`: the
  highest outbox number when it was queued).
- **`resync_request`** `{ reason }` (`reason` is free text for logs, e.g. `user_asked`; a receiver must accept a frame
  without it), either direction, sent once right after the handshake by the side that wants the other side's whole data.
  The receiver queues a snapshot (with the rule above) and sends from the requester's cursor as usual. There is no answer
  frame. `resync_unsupported` remains the answer of a build that does not know the request.
- **Cursor check.** After the handshake each side compares the peer's cursor `c` (the `cursor` of its `hello` or `hello_ack`:
  the highest number of *this side's* outbox that the peer says it has applied) with its own outbox:
  - `c` below the pruned-through number (see "Outbox retention"): the changes the peer needs are gone, so a snapshot is queued;
  - `c` above this side's highest outbox number: the peer is ahead of this side's numbering, which means this side's database
    was restored from an older copy. New rows would get numbers the peer already counts as applied and be ignored, so the
    outbox numbers are reserved up to `c` first, then a snapshot is queued;
  - otherwise nothing.
  This is also what brings a peer that was away for more than 90 days, or a newly paired device after the outbox was
  pruned, up to date.
- **When the user asks.** The Sync screen of the phone has "Get everything from the computer": the next session sends a
  `resync_request` right after the handshake. The desktop answers it by queueing its snapshot.

#### Outbox retention (as built 2026-11-18, both sides)

`sync_queue` was never emptied. A row is deleted when **every paired peer has confirmed it** (its `seq` is at or below the
lowest `last_sent_seq`) **and it is older than 14 days**. A peer that has not synced for more than 90 days does not hold the
outbox back (it must be resynced when it returns, see the cursor check). With no paired peer nothing is deleted, because
the outbox is what a first pairing sends. The newest row is never deleted, so the highest number never goes backwards.
The *pruned-through* number is the lowest number left in the outbox minus one (0 for an empty outbox). Pruning runs when
the app starts and at the start of every session, in one transaction. Tombstones follow section 5 (90 days and confirmed).

**Reinstalling the Android app** creates a new `local_identity.id`, so the desktop sees a new device. The old entry is removed by the user in Settings. The data comes back through a full resync.

### Batching

Changes go in batches of up to 200 items or 256 KB. Each batch is acked. The sender advances `sync_peer_state.last_sent_seq` only after the ack. A dropped connection resumes from the last acked seq.

### Relay

Changes applied from peer A are re-queued for every other trusted peer, with their original HLCs untouched. With one desktop and one phone nothing is re-queued. This is what lets a desktop hub carry changes between two phones later.

---

## 9. Transport (LAN WebSocket)

Everything in this section lives inside `LanWebSocketTransport`, `DiscoveryService`, and `PairingService`.

### Discovery

Android `NsdManager` browses for `_os11-sync._tcp.`. This matches the desktop's `bonjour-service` advertisement. If discovery fails, the app falls back to the last known host and port, then to manual host entry.

What the desktop advertises (built on the phone in S2d; the desktop side is a small addition to desktop change 4, see section 12):

- service type `os11-sync`, protocol `tcp` (on the wire `_os11-sync._tcp.local`), on the port of the `wss://` server;
- TXT record `dev`: the desktop's device id (the same value as `dev` in the pairing QR code);
- TXT record `v`: the protocol version as text (`1`).

Rules the phone follows, which the desktop can rely on:

- **Discovery only supplies an address.** It is never trusted. Anyone on the Wi-Fi can advertise any name; what proves it is the
  desktop is the pinned certificate fingerprint from the QR code, checked when the connection is made, and then the
  challenge-response. A wrong desktop is refused at the TLS handshake before anything is sent.
- `dev` is a hint that ranks, not an identity: an advertisement naming this desktop comes first, an advertisement with no `dev`
  (an older or simpler desktop) next, and one naming a different desktop is ignored. The address saved at pairing is always the
  last resort, then manual entry.
- A computer with several network adapters advertises several addresses. The phone tries the ones on its own subnet first,
  then other private ranges, so a virtual adapter's address does not cost a long timeout. IPv4 only for now.
- The search stops as soon as an advertisement naming this desktop arrives, and otherwise after 4 seconds; discovery that cannot
  run is not an error, the saved address is simply used. No permission is needed beyond the network ones already declared.

### Security

The desktop ARCHITECTURE.md describes `ws://`. This design requires **`wss://` with a pinned self-signed certificate**, because task data would otherwise cross the Wi-Fi in plain text, and Android blocks cleartext by default.

- Desktop generates a self-signed certificate on first run of the sync server and keeps it.
- The pairing QR carries the certificate's SHA-256 fingerprint.
- The Android transport uses a custom trust check that accepts exactly that fingerprint and nothing else. It does not use the system trust store for this connection and does not disable verification globally.
- No cleartext exception is added to the network security config.

### Pairing (QR)

QR payload:
```json
{ "v": 1, "host": "192.168.1.20", "port": 7411, "fp": "<sha256 hex>", "otp": "<one-time token>", "dev": "<desktop device id>", "name": "Krishna's PC" }
```
1. Android scans the QR (camera permission requested only now).
2. Connects to `wss://host:port`, verifying the certificate against `fp`.
3. Sends `pair` with `otp` and its own device info. The OTP is single-use and expires in 5 minutes.
4. Desktop replies with a long-lived `device_secret` (32 random bytes).
5. Both store the secret in `SecretStore` (Android: Keystore-wrapped). The secret never appears in the database or logs.
6. Later sessions authenticate by challenge-response: the server sends a nonce, the client answers `HMAC-SHA256(device_secret, nonce || device_id)`. The secret itself is never sent again.

Unpairing deletes the secret and the `devices` row on the device that initiated it, and the other side on its next connection attempt.

Desktop ARCHITECTURE.md says auth is "device UUID token only". This replaces a bearer token with challenge-response. See the desktop-side list.

### Frames

All text frames are JSON with a `t` field. Blob chunks are binary frames.

| `t` | Direction | Purpose |
|---|---|---|
| `pair` / `pair_ok` | client / server | First pairing |
| `hello` / `hello_ack` | both | Versions, device info, cursor |
| `challenge` / `auth` | server / client | Challenge-response |
| `changes` | both | A batch of `Change` items |
| `ack` | both | Acknowledge a batch by id |
| `resync_request` | either | Ask for a full snapshot |
| `blob_offer` / `blob_request` / `blob_chunk` / `blob_done` | both | Attachment bytes |
| `ping` / `pong` | both | Liveness |
| `error` | both | `{ code, message }` |
| `bye` | both | Clean close |

Field names (camelCase JSON keys; hex is lowercase):

| Frame | Fields |
|---|---|
| `pair` | `otp`, `deviceId` (the phone's), `deviceName` |
| `pair_ok` | `deviceId` (the desktop's, must equal `dev` in the QR), `deviceName`, `deviceSecret` (32 bytes as 64 hex chars) |
| `hello` / `hello_ack` | `deviceId`, `protocolVersion`, `syncSchemaVersion`, `cursor` |
| `challenge` | `nonce` (32 random bytes as 64 hex chars, fresh per connection) |
| `auth` | `mac` = hex of `HMAC-SHA256(deviceSecret bytes, nonce bytes || UTF-8 bytes of the phone's deviceId)` |
| `changes` | `batchId` (`<sender device id>-<first seq>-<last seq>`), `fromSeq`, `toSeq`, `items`: a list of `{ seq, change }`, where `change` is `{ id, operation, entity, entityId, fields, deleteHlc }` (`fields` is `{ <field>: { value, hlc } }` for an upsert; `deleteHlc` only for a delete). At most 200 items or 256 KB per batch, one in flight |
| `ack` | `batchId`, `upToSeq` (the highest `seq` of the batch, applied or already applied) |
| `resync_request` | `reason` (free text; may be missing), see section 8 |
| `blob_request` | `attachmentId`, `offset` |
| `blob_offer` | `attachmentId`, `status` (`ok`, `missing`, `too_large`), `sizeBytes`, `sha256`, `offset`, `length` |
| `blob_done` | `attachmentId`, `sizeBytes`, `sha256` |
| chunk (binary) | `0x01`, id length (1 byte), id (UTF-8), offset (8 bytes, big-endian), data (1 to 65,536 bytes) |
| `error` | `code`, `message`. Codes: `otp_invalid`, `otp_expired`, `unknown_peer`, `auth_required`, `auth_failed`, `version_mismatch`, `bad_frame` (a frame that is not part of the protocol or a batch that cannot be read), `clock_skew` (a change is more than 24 hours ahead of the receiver's clock; nothing of the batch was applied), `resync_unsupported` (the answer to a `resync_request` from a side that cannot send a snapshot) |

Rules the desktop follows, which the Android reference (`ServerAuthGate`) and `vectors/sync/auth_vectors.json` pin down:
the server sends `challenge` after the first `hello` and processes nothing but `hello`, `auth`, `ping`, `bye` and `error`
until a correct `auth`; a repeated `hello` before that gets the same `challenge` again; a correct `auth` is accepted again
if it repeats (the `hello_ack` was lost) and answered again; a wrong `auth` gets `auth_failed` and the connection is
closed; a `pair` token works once and expires after 5 minutes; the secret is compared in constant time. The server is
authenticated by the pinned certificate, not by the HMAC.

Liveness and timeouts as built: OkHttp sends WebSocket ping frames every 20 s and fails the socket when no pong comes back
(the JSON `ping` / `pong` frames are still answered but not needed for this); connecting, the TLS handshake and the upgrade
share a 15 s limit, after which the attempt is reported as a timeout; the limit does not apply once the socket is open.
A text frame over 1 MB or one that does not parse closes the connection with a protocol error.

Reconnect uses exponential backoff from 2 s to 5 min, reset on success. Failures never show an error dialog. The sync status line shows the last successful time.

---

## 10. When Sync Runs (battery and Android limits)

Android will not let an app hold a socket open in the background. The design does not try.

- **App in foreground and a peer is reachable:** session stays open, changes flow both ways.
- **After a local write:** a debounced (about 2 s) push attempt if a session exists or a peer was seen recently.
- **App in background:** a WorkManager periodic job (minimum interval 15 minutes) with an unmetered-network constraint opens a short session, syncs, closes.
- **Network becomes available:** a `ConnectivityManager` callback schedules an expedited short session.
- **Manual:** "Sync now" in Settings and pull-to-refresh on Browse.
- **Never:** no foreground service for sync, no wake locks, no sync on metered networks unless the user turns it on.
- **App lock on:** sync still runs (data is not displayed), but nothing is shown on the lock screen.

The sync status shows one line in Settings and a small indicator in the Browse header: "Synced just now", "Synced 2 h ago", "Not paired", "Desktop not found". No blocking UI, ever.

**As built (S2f, Phase 5).** Everything here runs only while at least one desktop is paired, and stops when the last one is unpaired.

- **Periodic job:** WorkManager, every 15 minutes (`SyncTriggerPolicy.PERIODIC_MINUTES`), constraint `NetworkType.UNMETERED`, unique name `os11_sync_periodic`. It runs `BackgroundSync`: one short session with each paired desktop, one after another, through the same `SyncNow` as the button. No foreground service, no wake lock, no battery constraint. The worker always reports success to WorkManager; a failure is recorded (below) and the next trigger is the retry.
- **Network available:** `ConnectivityNetworkEvents` registers a `NetworkCallback` for "not metered" (no internet required, so a home router alone counts; a phone hotspot does not). It fires once for a network already there when the app starts. A network is given 3 s to settle before a session is asked for. The callback lives with the app's process; when the process is gone the periodic job is what runs.
- **After a local write:** `RoomOutboxWatch` watches `MAX(seq)` of `sync_queue` (the write path itself is untouched). A rise, then 2 s of quiet, asks for a session only if a session with the desktop ended well within the last 30 minutes and the latest attempt did not fail in the last 5 minutes (`SyncTriggerPolicy.shouldPushAfterWrite`). Changes applied from the desktop never touch the outbox, so they cannot trigger a push.
- **One request at a time:** the network and write triggers merge into one stream; after a request the next waits at least 15 s, and triggers that arrive meanwhile become one request after the gap. A request is a one-time WorkManager job `os11_sync_soon`, `UNMETERED`, expedited on Android 12 and later (older phones would need a foreground service for that, so there it runs as a normal job), appended after any request still pending so a running session is never cut off.
- **Failures are kept:** every attempt, by hand or in the background, ends in `SyncAttempt(time, result)` in `SyncStatusStore` (`SharedPreferences`, one line per desktop, no schema change). The Sync screen reads it, so "Desktop not found. Last synced 2 h ago." is still there when the screen opens. A finished session older than a minute shows as "Synced 2 min ago" instead of "just now". `NotPaired` and `AlreadyRunning` are not attempts and are not recorded. The screen also shows "Syncing..." while a background session runs (`SyncActivity`).
- **Edge cases (S2g):** the TCP connect to a desktop is given 4 s (connect, TLS handshake and upgrade together still 15 s), so a computer that is asleep or whose firewall drops the packets costs a failed attempt about 8 s (a 4 s search and a 4 s connect). A background session that was cut off *after* the computer was reached is retried by WorkManager (30 s, doubling, at most 3 times) and resumes from the cursors; a computer that cannot be found, a refusal and an unexpected failure are not retried soon. Sync now runs in an app scope and is not cut off by leaving the screen. The session resumes exactly where it stopped after a cut, Wi-Fi loss or restart of the desktop, and a repeated batch is acknowledged and never applied twice (shared with the session tests; seen on a phone with the mock desktop's fault options).
- **Seen on a phone (2026-11-17):** WorkManager's `UNMETERED` constraint also needs a network with internet that the system has validated, so on a Wi-Fi without internet the periodic job and the one-time requests wait; the phone's own network trigger still fires, and Sync now still works. A failed attempt (the computer is on but not listening) takes about 19 s: a 4 s search plus the 15 s connect timeout.
- **Connected while on screen** (`LiveSync`, 2026-12-20): while the app is on screen, a computer is paired and the network is not metered, one session stays open (`stopWhenIdle = false`), so changes move both ways within seconds. It is opened as soon as the app is: the saved address first, without waiting for a search, then the search. A local write goes out after 0.5 s of quiet. While the computer is not there it is tried again every 3 s (after 20 tries every 15 s); a connection that drops is made again after 2 s; a refusal, a clock mismatch or a failure waits 60 s. The connection is closed 10 s after the app leaves the screen. Sync now, Send everything and Get everything close it, run their own session and it is opened again; background jobs that come up meanwhile find a session running and do nothing. Changes that arrive reschedule reminders and refresh the widgets. The Sync screen says "Connected". The desktop needs no change.
- **Not built yet:** the Browse header indicator and pull-to-refresh (they change an approved screen); a setting to allow metered networks; waking the app when the process is dead on a network change (a `PendingIntent` callback), which only the periodic job covers for now.

---

## 11. Testing Sync

- **Domain vectors** (shared with desktop): HLC tick/receive, merge decisions per group, tombstone vs upsert, resurrection, tag collision, deterministic IDs. JSON in `domain/src/test/resources/vectors/sync/`.
- **Convergence test:** two in-memory devices, one `FakeTransport`. Generate random sequences of: create, edit, move, reorder, nest, complete (including recurring), trash, restore, permanent delete, tag create. Interleave offline periods and syncs. Assert both databases end identical, every time, across thousands of seeds.
- **Fault injection:** drop, duplicate, delay, reorder frames; kill the connection mid-batch; replay old batches.
- **Migration test with sync data:** field clocks and tombstones survive every migration.
- **Mock desktop server:** `tools/mock-desktop/` is a small Node script using the `ws` package that speaks this protocol (including the pinned certificate and QR payload). It lets the Android transport, pairing, and discovery be built and tested before the real desktop server exists. It is dev tooling only and never ships in the app. Built (S2c-3): see `tools/mock-desktop/README.md`; it is a second implementation written from this document, and an Android integration test runs the phone's real code against it.
- **Real device test** before go-live: phone and desktop on the same Wi-Fi, airplane-mode edits on both, reconnect, verify.

---

## 12. Desktop-Side Changes Required

None of these exist in the desktop docs I was given. Each needs a desktop ADR. Sync cannot go live until they are done.

1. **Reshape `sync_queue`:** `seq`, `id` (idempotency), `upsert`/`delete`, per-field `{value, hlc}` payload.
2. **Add tables:** `sync_field_clock`, `sync_tombstone`, `sync_peer_state`, `sync_pending`, `sync_conflict_log`, `sync_local_state`.
3. **HLC and merge groups** implemented identically (same format, same group table). Use the shared vector files as the conformance test.
4. **TLS:** `wss://` with a self-signed certificate and fingerprint in the QR, instead of `ws://`.
    (The mDNS advertisement carries the TXT records `dev` and `v`, see section 9, Discovery. Without them the phone still finds
    the desktop, it just cannot tell two OS11 desktops on one Wi-Fi apart before connecting.)
5. **Auth:** one-time pairing token, long-lived device secret, challenge-response. Not a bearer UUID.
6. **Exclude per-device columns from sync:** `reminders.is_triggered`, `reminders.snoozed_until`, `tasks.pomodoro_count`, `tasks.follow_up_notified_on`, `tasks.key_result_id`, `projects.key_result_id` (goals are device-local, so a synced task must not carry a key-result id the other device does not have), `sections.is_collapsed`, `attachments.local_path`, `devices.pairing_token`.
7. **Fixed IDs** for the default workspace and area (`ws_default`, `area_default`, ADR-A15) and **deterministic IDs** for recurring occurrences (UUID v5, shared namespace constant).
8. **Tag-name collision merge** (lower ID wins, repoint, tombstone).
9. **Tombstones and cascade tombstones** on every permanent delete.
10. **`'local'` placeholder rewrite** to the real device ID before first send.
11. **Settings sync allowlist** (7 keys in SCHEMA.md).
12. **`collaboration_members.resource_type`** values updated for the new hierarchy.
13. **Attachment blob transfer** (frames in section 9) and id-derived file paths.
14. **Recurring completion** uses the deterministic occurrence ID.
15. **React Native plan removed.** The desktop phases doc Phase 20 plans a React Native Android app sharing TypeScript types. This design replaces that with native Kotlin. Types and the NLP/recurrence/scheduling logic are shared by **test vectors**, not by code.
16. **Deleted rows keep their field values and clocks next to the tombstone** until it is purged, so that a newer edit
    after a delete brings the whole row back on every device (see section 5, ADR-A18). Decided on the Android side 2026-11-12.

---

## 13. Open Questions

These are real unknowns. Defaults are in place so work is not blocked.

| Question | Default |
|---|---|
| Does the desktop sync server run only while the app is open, or also from the tray? | Assumed tray (it stays alive on close per desktop Phase 4) |
| Should metered networks ever sync? | No. Setting to allow it later |
| Should notes use a text-merge (CRDT) later? | Not in v1. Conflict log is the safety net |
| Collaboration (multiple users) | Out of scope. This layer is built so it can reuse it |
