package com.paranoidtv.app.privacy

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MemoryLogStoreAndPrivacyTest {

    @Test
    fun redactsKeysPasswordsUuidsAndVpsUris() {
        val raw = "PrivateKey = SECRETKEY123 password=myPass " +
            "id=11111111-2222-3333-4444-555555555555 " +
            "vless://secret@host.com:443?pbk=abc"
        val safe = LogPrivacy.redact(raw)

        assertFalse(safe.contains("SECRETKEY123"))
        assertFalse(safe.contains("myPass"))
        assertFalse(safe.contains("11111111-2222-3333-4444-555555555555"))
        assertFalse(safe.contains("host.com"))
        assertTrue(safe.contains("<redacted>"))
        assertTrue(safe.contains("<uuid>"))
    }

    @Test
    fun enforcesRamRingBufferLimitAndClears() {
        MemoryLogStore.clear()
        repeat(MemoryLogStore.MAX_LINES + 50) { i ->
            MemoryLogStore.info("line-$i")
        }
        val snapshot = MemoryLogStore.lines.value
        assertEquals(MemoryLogStore.MAX_LINES, snapshot.size)
        assertEquals("line-50", snapshot.first().message)
        assertEquals("line-${MemoryLogStore.MAX_LINES + 49}", snapshot.last().message)

        MemoryLogStore.clear()
        assertTrue(MemoryLogStore.lines.value.isEmpty())
    }
}
