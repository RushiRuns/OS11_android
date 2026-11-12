package com.os11.domain.id

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.UUID

class DeterministicIdsTest {

    /**
     * ADR-A15 decision 1: the default workspace and area use the desktop's literal ids, so one synced row means the
     * same row on both devices. These two strings are part of the sync contract: changing them needs a
     * `sync_schema_version` bump on both apps, not just a new test value.
     */
    @Test
    fun default_workspace_and_area_ids_are_the_desktop_literals() {
        assertEquals("ws_default", DeterministicIds.defaultWorkspaceId())
        assertEquals("area_default", DeterministicIds.defaultAreaId())
        assertEquals(DeterministicIds.DEFAULT_WORKSPACE_ID, DeterministicIds.defaultWorkspaceId())
        assertEquals(DeterministicIds.DEFAULT_AREA_ID, DeterministicIds.defaultAreaId())
        assertNotEquals(DeterministicIds.defaultWorkspaceId(), DeterministicIds.defaultAreaId())
    }

    @Test
    fun default_ids_are_not_uuids_so_nothing_may_assume_every_id_is_one() {
        assertThrows(IllegalArgumentException::class.java) { UUID.fromString(DeterministicIds.defaultWorkspaceId()) }
        assertThrows(IllegalArgumentException::class.java) { UUID.fromString(DeterministicIds.defaultAreaId()) }
    }

    @Test
    fun uuidv5_still_follows_rfc_4122_for_recurring_occurrences() {
        // Published RFC 4122 style check: version 5, variant 2, and the same input always gives the same output.
        val uuid = DeterministicIds.uuidv5(DeterministicIds.OS11_NAMESPACE, "occurrence:task-1:2026-10-15")
        assertEquals(5, uuid.version())
        assertEquals(2, uuid.variant())
        assertEquals(uuid, DeterministicIds.uuidv5(DeterministicIds.OS11_NAMESPACE, "occurrence:task-1:2026-10-15"))
    }

    @Test
    fun recurring_occurrence_id_is_deterministic() {
        val id1 = DeterministicIds.recurringOccurrenceId("task-123", "2026-10-15")
        val id2 = DeterministicIds.recurringOccurrenceId("task-123", "2026-10-15")
        val id3 = DeterministicIds.recurringOccurrenceId("task-123", "2026-10-16")

        assertEquals(id1, id2)
        assertNotEquals(id1, id3)
    }

    @Test
    fun random_id_generator_produces_valid_uuid_v4() {
        val generator = DefaultIdGenerator()
        val id = generator.randomId()
        val uuid = UUID.fromString(id)
        assertEquals(4, uuid.version())
        assertTrue(id.isNotBlank())
    }
}
