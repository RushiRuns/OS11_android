package com.os11.app.data.sync

import android.content.Context
import android.content.SharedPreferences
import com.os11.app.data.sync.lan.TransportException
import com.os11.domain.time.Clock
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject
import javax.inject.Singleton

/** How one sync attempt with one computer ended, and when. Kept so a background failure can be shown later. */
data class SyncAttempt(val atMs: Long, val result: SyncResult) {
    /** True when the attempt did not end in a finished session. */
    val failed: Boolean get() = result !is SyncResult.Synced
}

/** The latest attempt per paired computer, in a store that survives the app being closed. */
interface SyncStatusStore {
    /** The latest attempt per computer (by device id). Computers never tried are absent. */
    fun observe(): StateFlow<Map<String, SyncAttempt>>

    suspend fun record(deviceId: String, attempt: SyncAttempt)

    /** Forgets what is known about [deviceId] (it was unpaired). */
    suspend fun forget(deviceId: String)
}

/**
 * One line of text per attempt: `<time>|<tag>[|<args>]`. Plain text in `SharedPreferences`, not the database:
 * it holds no secret and no user data, and keeping it out of Room means no schema change.
 */
object SyncAttemptCodec {
    private const val SEPARATOR = '|'
    private const val SPLIT_LIMIT = 3

    /** Null for results that are not an attempt ([SyncResult.NotPaired], [SyncResult.AlreadyRunning]). */
    fun encode(attempt: SyncAttempt): String? {
        val tail = when (val result = attempt.result) {
            is SyncResult.Synced -> "synced$SEPARATOR${result.received}$SEPARATOR${result.sentUpTo}"
            is SyncResult.NotReached -> "not_reached$SEPARATOR${result.kind?.name.orEmpty()}"
            is SyncResult.Refused -> "refused$SEPARATOR${result.code}"
            SyncResult.ClockMismatch -> "clock"
            SyncResult.Failed -> "failed"
            SyncResult.Interrupted -> "interrupted"
            SyncResult.NotPaired, SyncResult.AlreadyRunning -> return null
        }
        return "${attempt.atMs}$SEPARATOR$tail"
    }

    /** Null for anything that does not read back (an older format, damage): the screen then shows nothing. */
    fun decode(text: String): SyncAttempt? {
        // time, tag, and everything after the tag in one piece (a refusal code is the peer's text and may hold '|')
        val parts = text.split(SEPARATOR, limit = SPLIT_LIMIT)
        val atMs = parts.getOrNull(0)?.toLongOrNull() ?: return null
        val rest = parts.getOrNull(2)
        val result = when (parts.getOrNull(1)) {
            "synced" -> decodeSynced(rest)
            "not_reached" -> SyncResult.NotReached(rest?.let(::kindOf))
            "refused" -> rest?.let { SyncResult.Refused(it) }
            "clock" -> SyncResult.ClockMismatch
            "failed" -> SyncResult.Failed
            "interrupted" -> SyncResult.Interrupted
            else -> null
        }
        return result?.let { SyncAttempt(atMs, it) }
    }

    private fun decodeSynced(rest: String?): SyncResult? {
        val numbers = rest?.split(SEPARATOR, limit = 2)
        val received = numbers?.getOrNull(0)?.toIntOrNull()
        val sentUpTo = numbers?.getOrNull(1)?.toLongOrNull()
        return if (received != null && sentUpTo != null) SyncResult.Synced(received, sentUpTo) else null
    }

    private fun kindOf(name: String): TransportException.Kind? =
        TransportException.Kind.entries.firstOrNull { it.name == name }
}

/**
 * The attempts, in `SharedPreferences` (one entry per computer, keyed by its device id) with an in-memory copy the
 * screens observe. Background work and the screens share one process, so the copy is always the latest.
 */
@Singleton
class PrefsSyncStatusStore(private val prefs: SharedPreferences) : SyncStatusStore {
    @Inject
    constructor(@ApplicationContext context: Context) : this(context.getSharedPreferences(FILE, Context.MODE_PRIVATE))

    private val state = MutableStateFlow(load())

    override fun observe(): StateFlow<Map<String, SyncAttempt>> = state.asStateFlow()

    override suspend fun record(deviceId: String, attempt: SyncAttempt) {
        val text = SyncAttemptCodec.encode(attempt) ?: return
        prefs.edit().putString(deviceId, text).apply()
        state.value = state.value + (deviceId to attempt)
    }

    override suspend fun forget(deviceId: String) {
        prefs.edit().remove(deviceId).apply()
        state.value = state.value - deviceId
    }

    private fun load(): Map<String, SyncAttempt> = prefs.all.mapNotNull { (key, value) ->
        (value as? String)?.let(SyncAttemptCodec::decode)?.let { key to it }
    }.toMap()

    private companion object {
        const val FILE = "os11_sync_status"
    }
}

/**
 * Records how every attempt ended, whoever started it (the Sync now button or background work), then passes the
 * result on. Not an attempt: [SyncResult.NotPaired] and [SyncResult.AlreadyRunning] (another run is doing the work).
 * A run that is cancelled records nothing.
 */
class RecordingSyncNow(private val delegate: SyncNow, private val status: SyncStatusStore, private val clock: Clock) :
    SyncNow {
    override suspend fun syncNow(deviceId: String): SyncResult {
        val result = delegate.syncNow(deviceId)
        status.record(deviceId, SyncAttempt(clock.wallMs(), result))
        return result
    }
}

/** What the status line shows for this attempt: a finished session over a minute old reads "Synced 2 min ago". */
fun SyncAttempt?.visibleResult(nowMs: Long): SyncResult? = when {
    this == null -> null
    result is SyncResult.Synced && nowMs - atMs >= FRESH_MS -> null
    else -> result
}

private const val FRESH_MS = 60_000L

/** Which computer is being synced right now, by anyone (the button, background work), or null. */
interface SyncActivity {
    val active: StateFlow<String?>
}
