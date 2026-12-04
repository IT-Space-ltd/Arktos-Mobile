// SPDX-License-Identifier: MPL-2.0
// Copyright Arktos contributors
package com.arktosbrowser.mobile.utils

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * SEC02 — encrypted backup archive round-trip tests. PBKDF2 + AES-GCM
 * run on the JVM, so the whole seal/open path is unit-testable.
 */
class BackupCryptoTest {

    private val payload = """{"v":1,"settings":"{}","bookmarks":"{}"}"""
        .toByteArray(Charsets.UTF_8)

    @Test
    fun `round trip restores the payload`() {
        val blob = BackupCrypto.encrypt(payload, "hunter2")
        assertTrue(BackupCrypto.isBackupBlob(blob))
        assertArrayEquals(payload, BackupCrypto.decrypt(blob, "hunter2"))
    }

    @Test
    fun `wrong password is rejected`() {
        val blob = BackupCrypto.encrypt(payload, "right")
        assertThrows(BackupCrypto.BackupCryptoException::class.java) {
            BackupCrypto.decrypt(blob, "wrong")
        }
    }

    @Test
    fun `truncated blob is rejected`() {
        val blob = BackupCrypto.encrypt(payload, "pw")
        assertThrows(BackupCrypto.BackupCryptoException::class.java) {
            BackupCrypto.decrypt(blob.copyOf(blob.size - 4), "pw")
        }
    }

    @Test
    fun `foreign file is rejected`() {
        assertFalse(BackupCrypto.isBackupBlob("plain text".toByteArray()))
        assertThrows(BackupCrypto.BackupCryptoException::class.java) {
            BackupCrypto.decrypt("plain text".toByteArray(), "pw")
        }
    }

    @Test
    fun `tampering breaks the tag`() {
        val blob = BackupCrypto.encrypt(payload, "pw")
        blob[blob.size - 1] = (blob[blob.size - 1] + 1).toByte()
        assertThrows(BackupCrypto.BackupCryptoException::class.java) {
            BackupCrypto.decrypt(blob, "pw")
        }
    }

    @Test
    fun `salt and iv are random per archive`() {
        val a = BackupCrypto.encrypt(payload, "pw")
        val b = BackupCrypto.encrypt(payload, "pw")
        assertNotEquals(a.toList(), b.toList())
    }
}
