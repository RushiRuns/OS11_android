package com.os11.app.data.sync.pairing

import com.os11.app.data.db.OS11Database
import com.os11.app.data.db.entities.DeviceEntity
import com.os11.app.platform.security.SecretStore
import com.os11.domain.logic.sync.DeviceAuth
import com.os11.domain.logic.sync.PairedPeer
import com.os11.domain.result.AppError
import com.os11.domain.result.AppResult
import com.os11.domain.time.Clock
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import javax.inject.Inject
import javax.inject.Singleton

/** A desktop this phone trusts. Everything but the secret: that stays in the [SecretStore] and is read only to sync. */
data class PairedDesktop(
    val deviceId: String,
    val name: String,
    val host: String,
    val port: Int,
    val fingerprint: String,
    val lastConnectedAt: String?,
)

/** The paired desktops (SCHEMA.md `devices`) and the secrets that go with them. */
interface PairedDesktopStore {
    fun observe(): Flow<List<PairedDesktop>>

    /** Saves a desktop after first pairing. One that is already known is refreshed and keeps its cursors. */
    suspend fun save(peer: PairedPeer): AppResult<Unit>

    /** The device secret for the challenge-response, or null when this desktop is not paired. */
    suspend fun secretOf(deviceId: String): ByteArray?

    suspend fun find(deviceId: String): PairedDesktop?

    /** Forgets the desktop: its row (and with it its sync cursors) and its secret. */
    suspend fun remove(deviceId: String)

    suspend fun markConnected(deviceId: String)

    /**
     * Remembers where the desktop was last reached, for when discovery finds nothing. Meant to be called after a
     * connection to that address has proved, by the pinned certificate, that it is this desktop. Keeps the secret.
     */
    suspend fun updateAddress(deviceId: String, host: String, port: Int): AppResult<Unit>
}

/**
 * `devices` holds who the phone trusts; the secret, the pinned fingerprint and the last known address are one JSON
 * entry in the [SecretStore] under `sync.peer.<device id>` (SCHEMA.md: they live in SecretStore, keyed by the
 * device id). One entry means a crash can never leave a secret without its fingerprint or the reverse.
 */
@Singleton
class DefaultPairedDesktopStore @Inject constructor(
    db: OS11Database,
    private val secrets: SecretStore,
    private val clock: Clock,
) : PairedDesktopStore {

    @Serializable
    private class Entry(val host: String, val port: Int, val fp: String, val secret: String)

    private val devices = db.deviceDao()
    private val json = Json { ignoreUnknownKeys = true }

    override fun observe(): Flow<List<PairedDesktop>> = devices.observeAll().map { rows ->
        rows.filter { it.deviceType == DESKTOP }.mapNotNull { row -> entry(row.id)?.let { toDesktop(row, it) } }
    }

    override suspend fun save(peer: PairedPeer): AppResult<Unit> {
        val entry = Entry(peer.host, peer.port, peer.fingerprint, DeviceAuth.toHex(peer.secret))
        val stored = secrets.storeString(keyOf(peer.deviceId), json.encodeToString(Entry.serializer(), entry))
        if (stored is AppResult.Err) return stored
        if (devices.getById(peer.deviceId) == null) {
            devices.upsert(
                DeviceEntity(
                    id = peer.deviceId,
                    deviceName = peer.deviceName,
                    deviceType = DESKTOP,
                    createdAt = clock.nowIso(),
                ),
            )
        } else {
            devices.updatePaired(peer.deviceId, peer.deviceName)
        }
        return AppResult.ok(Unit)
    }

    override suspend fun secretOf(deviceId: String): ByteArray? = entry(deviceId)?.let { DeviceAuth.fromHex(it.secret) }

    override suspend fun find(deviceId: String): PairedDesktop? {
        val row = devices.getById(deviceId)?.takeIf { it.deviceType == DESKTOP } ?: return null
        return entry(deviceId)?.let { toDesktop(row, it) }
    }

    override suspend fun remove(deviceId: String) {
        devices.deleteById(deviceId)
        secrets.removeSecret(keyOf(deviceId))
    }

    override suspend fun markConnected(deviceId: String) {
        devices.markConnected(deviceId, clock.nowIso())
    }

    override suspend fun updateAddress(deviceId: String, host: String, port: Int): AppResult<Unit> {
        val current = entry(deviceId) ?: return AppResult.err(AppError.NotFound)
        val updated = Entry(host, port, current.fp, current.secret)
        return secrets.storeString(keyOf(deviceId), json.encodeToString(Entry.serializer(), updated))
    }

    private suspend fun entry(deviceId: String): Entry? {
        val text = secrets.getString(keyOf(deviceId)).getOrNull() ?: return null
        return try {
            json.decodeFromString(Entry.serializer(), text)
        } catch (_: SerializationException) {
            null
        }
    }

    private fun toDesktop(row: DeviceEntity, entry: Entry) =
        PairedDesktop(row.id, row.deviceName, entry.host, entry.port, entry.fp, row.lastConnected)

    private fun keyOf(deviceId: String) = "sync.peer.$deviceId"

    private companion object {
        const val DESKTOP = "desktop"
    }
}
