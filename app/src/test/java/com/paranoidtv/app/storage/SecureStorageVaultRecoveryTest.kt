package com.paranoidtv.app.storage

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.security.KeyStoreException

class SecureStorageVaultRecoveryTest {

    @Test
    fun transientKeystoreFailureRecoversOnRetryWithoutFallback() {
        var calls = 0
        val delays = mutableListOf<Long>()
        val backing = InMemorySharedPreferences()

        val outcome = SecureStorage.openPrefsWithRetries(
            maxAttempts = 3,
            backoffMs = 50L,
            openAttempt = {
                calls++
                if (calls < 3) throw KeyStoreException("transient keystore lock #$calls")
                backing
            },
            sleep = { delays.add(it) },
        )

        assertEquals(3, calls)
        assertEquals(3, outcome.attempts)
        assertEquals(listOf(50L, 100L), delays)
        assertFalse(outcome.usingFallback)
        assertNull(outcome.error)
        assertTrue(outcome.prefs === backing)
    }

    @Test
    fun permanentKeystoreFailureFallsBackToInMemoryWithoutCrashingOrWiping() {
        var calls = 0
        val outcome = SecureStorage.openPrefsWithRetries(
            maxAttempts = 3,
            backoffMs = 10L,
            openAttempt = {
                calls++
                throw KeyStoreException("TEE permanently unavailable")
            },
            sleep = {},
        )

        assertEquals(3, calls)
        assertEquals(3, outcome.attempts)
        assertTrue(outcome.usingFallback)
        assertNotNull(outcome.error)
        assertTrue(outcome.error!!.contains("Keystore"))
        assertTrue(outcome.error!!.contains("nie zostały usunięte"))

        // Awaryjny magazyn w pamięci działa bez crasha
        outcome.prefs.edit().putString("k", "v").putBoolean("b", true).putInt("n", 42).apply()
        assertEquals("v", outcome.prefs.getString("k", null))
        assertTrue(outcome.prefs.getBoolean("b", false))
        assertEquals(42, outcome.prefs.getInt("n", 0))
        outcome.prefs.edit().remove("k").apply()
        assertNull(outcome.prefs.getString("k", null))
    }
}
