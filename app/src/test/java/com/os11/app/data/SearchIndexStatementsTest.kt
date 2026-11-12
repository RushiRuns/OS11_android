package com.os11.app.data

import com.os11.app.data.db.OS11DatabaseCallback
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The search index is ensured on every open (a database made before `tasks_fts` existed had no search). A host JVM has
 * no FTS5, so what can be tested here is which statements are chosen; the statements themselves are the ones
 * `onCreate` has always run, and `DriverTransactionTest` (on a device) runs a real MATCH.
 */
class SearchIndexStatementsTest {
    @Test
    fun `a database that has the table gets the table, the triggers and a rebuild, in that order`() {
        val statements = OS11DatabaseCallback.searchIndexStatements(tableExists = false)

        assertEquals(OS11DatabaseCallback.FTS_STATEMENTS + OS11DatabaseCallback.FTS_REBUILD, statements)
        assertTrue(statements.first().contains("CREATE VIRTUAL TABLE IF NOT EXISTS tasks_fts"))
        assertEquals("INSERT INTO tasks_fts(tasks_fts) VALUES('rebuild');", statements.last())
    }

    @Test
    fun `a database that already has the table is only checked, never rebuilt`() {
        val statements = OS11DatabaseCallback.searchIndexStatements(tableExists = true)

        assertEquals(OS11DatabaseCallback.FTS_STATEMENTS, statements)
        assertFalse(statements.any { it.contains("'rebuild'") })
    }

    @Test
    fun `every statement can run again without changing anything`() {
        OS11DatabaseCallback.FTS_STATEMENTS.forEach { assertTrue(it, it.contains("IF NOT EXISTS")) }
    }

    @Test
    fun `the three triggers keep the index in step with insert, delete and update`() {
        val text = OS11DatabaseCallback.FTS_STATEMENTS.joinToString("\n")

        listOf("tasks_ai AFTER INSERT", "tasks_ad AFTER DELETE", "tasks_au AFTER UPDATE").forEach {
            assertTrue(it, text.contains(it))
        }
    }
}
