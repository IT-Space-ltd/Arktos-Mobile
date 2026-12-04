// SPDX-License-Identifier: MPL-2.0
// Copyright Arktos contributors
package com.arktosbrowser.mobile.di

import java.io.File
import java.nio.file.Files
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** STORE01 recovery — corrupt stores are preserved aside, not silently left in place. */
class StoreQuarantineTest {

    @Test
    fun `quarantine moves database and journal siblings`() {
        val dir = Files.createTempDirectory("arktos-store-quarantine").toFile()
        val db = File(dir, "arktos.db")
        db.writeText("database")
        File(dir, "arktos.db-wal").writeText("wal")
        File(dir, "arktos.db-shm").writeText("shm")

        quarantineUnreadableStore(db)

        assertFalse(db.exists())
        assertFalse(File(dir, "arktos.db-wal").exists())
        assertEquals("database", File(dir, "arktos.db.unreadable").readText())
        assertEquals("wal", File(dir, "arktos.db.unreadable-wal").readText())
        assertEquals("shm", File(dir, "arktos.db.unreadable-shm").readText())
    }

    @Test
    fun `quarantine tolerates absent journal siblings`() {
        val dir = Files.createTempDirectory("arktos-store-quarantine-empty").toFile()
        val db = File(dir, "arktos.db")
        db.writeText("database")

        quarantineUnreadableStore(db)

        assertTrue(File(dir, "arktos.db.unreadable").isFile)
    }
}
