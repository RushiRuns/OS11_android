@file:Suppress("ktlint:standard:max-line-length", "MaxLineLength")

package com.os11.app.data

import com.os11.domain.logic.sync.Change
import com.os11.domain.logic.sync.FieldWrite
import com.os11.domain.logic.sync.Operation
import com.os11.domain.logic.sync.SyncItem
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonPrimitive
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * The settings on the allowlist (SCHEMA.md) travel as `settings` entities keyed by `key` with one field, `value`, the JSON
 * text as stored. The phone used to send them but ignore the ones it received; the desktop now sends and applies them too.
 */
@RunWith(RobolectricTestRunner::class)
class SettingsSyncTest {
    private lateinit var phone: RoomDevice
    private lateinit var computer: RoomDevice

    @Before
    fun setUp() {
        phone = RoomDevice("aaaa0001")
        computer = RoomDevice("bbbb0002")
        phone.pairWith(computer)
        computer.pairWith(phone)
    }

    @After
    fun tearDown() {
        phone.close()
        computer.close()
    }

    private fun value(d: RoomDevice, key: String) = runBlocking { d.db.settingDao().getValue(key) }

    private fun fromPeer(
        d: RoomDevice,
        key: String,
        text: String?,
        seq: Long,
        operation: Operation = Operation.UPSERT,
        hlc: String = "1760000100000-0000-bbbb0002",
    ) = runBlocking {
        d.store.applyFromPeer(
            "bbbb0002",
            listOf(
                SyncItem(
                    seq,
                    Change(
                        id = "c-$seq",
                        operation = operation,
                        entity = "settings",
                        entityId = key,
                        fields = if (text ==
                            null
                        ) {
                            emptyMap()
                        } else {
                            mapOf("value" to FieldWrite(JsonPrimitive(text), hlc))
                        },
                        deleteHlc = if (operation == Operation.DELETE) hlc else null,
                    ),
                ),
            ),
            seq,
        )
    }

    @Test
    fun `a synced setting changed on one device arrives on the other, in both directions`() {
        runBlocking { phone.writer.writeSetting("day_starts_at", "\"07:00\"") }
        sync(phone, computer)
        assertEquals("\"07:00\"", value(computer, "day_starts_at"))

        phone.clock.advanceBy(60_000)
        computer.clock.advanceBy(120_000) // the later change wins
        runBlocking { computer.writer.writeSetting("pomodoro_work_minutes", "50") }
        sync(phone, computer)
        assertEquals("50", value(phone, "pomodoro_work_minutes"))
    }

    @Test
    fun `the later of two values wins on both devices`() {
        runBlocking { phone.writer.writeSetting("waiting_stale_days", "3") }
        computer.clock.advanceBy(60_000)
        runBlocking { computer.writer.writeSetting("waiting_stale_days", "14") }
        sync(phone, computer)
        sync(phone, computer)
        assertEquals("14", value(phone, "waiting_stale_days"))
        assertEquals("14", value(computer, "waiting_stale_days"))
    }

    @Test
    fun `a key that is not on the allowlist is never accepted from the other device`() {
        val before = value(phone, "app_lock_enabled")
        for ((i, key) in listOf(
            "app_lock_enabled",
            "appearance_mode",
            "secure_screen",
            "sync_attachment_max_mb",
            "accent_color",
        ).withIndex()) {
            fromPeer(phone, key, "\"hacked\"", seq = i + 1L)
        }
        assertEquals(before, value(phone, "app_lock_enabled"))
        assertNull(value(phone, "secure_screen")?.takeIf { it == "\"hacked\"" })
        assertEquals(
            false,
            listOf("appearance_mode", "sync_attachment_max_mb", "accent_color").any {
                value(phone, it) ==
                    "\"hacked\""
            },
        )
    }

    @Test
    fun `a value that is not JSON text is ignored, and a setting is never deleted by the other device`() {
        fromPeer(phone, "day_starts_at", "not json", seq = 1)
        assertEquals("\"00:00\"", value(phone, "day_starts_at")) // the seeded default is untouched

        fromPeer(phone, "day_starts_at", "\"06:30\"", seq = 2)
        assertEquals("\"06:30\"", value(phone, "day_starts_at"))
        fromPeer(
            phone,
            "day_starts_at",
            null,
            seq = 3,
            operation = Operation.DELETE,
            hlc = "1760000200000-0000-bbbb0002",
        )
        assertEquals("\"06:30\"", value(phone, "day_starts_at"))
    }
}
