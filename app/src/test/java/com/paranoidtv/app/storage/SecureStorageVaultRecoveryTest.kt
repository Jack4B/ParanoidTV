package com.paranoidtv.app.storage

import com.paranoidtv.app.vpn.KillSwitchPolicy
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
        assertTrue(outcome.error.contains("nie zostały usunięte"))

        // Awaryjny magazyn w pamięci działa bez crasha
        outcome.prefs.edit().putString("k", "v").putBoolean("b", true).putInt("n", 42).apply()
        assertEquals("v", outcome.prefs.getString("k", null))
        assertTrue(outcome.prefs.getBoolean("b", false))
        assertEquals(42, outcome.prefs.getInt("n", 0))
        outcome.prefs.edit().remove("k").apply()
        assertNull(outcome.prefs.getString("k", null))
    }

    @Test
    fun protectionFlagsMigrateToPlainPrefsAndSurviveKeystoreFallback() {
        val encryptedVault = InMemorySharedPreferences().apply {
            edit()
                .putBoolean("started_by_user", true)
                .putBoolean("kill_switch_enabled", true)
                .putBoolean("auto_connect_on_boot", true)
                .commit()
        }
        val plainFlags = InMemorySharedPreferences()

        // 1. Migracja istniejących wartości przy normalnym starcie
        SecureStorage.initForTest(encryptedVault, plainFlags, usingFallback = false)
        assertTrue(plainFlags.getBoolean("started_by_user", false))
        assertTrue(plainFlags.getBoolean("kill_switch_enabled", false))
        assertTrue(plainFlags.getBoolean("auto_connect_on_boot", false))

        // 2. Symulacja błędu Keystore przy kolejnym starcie (puste InMemorySharedPreferences jako fallback)
        val freshFallbackRam = InMemorySharedPreferences()
        SecureStorage.initForTest(freshFallbackRam, plainFlags, usingFallback = true)
        assertTrue(SecureStorage.isVaultInFallbackMode)
        assertTrue(SecureStorage.startedByUser)
        assertTrue(SecureStorage.current.killSwitchEnabled)
        assertTrue(SecureStorage.current.autoConnectOnBoot)

        // 3. Polityka przy fallbacku + startedByUser + killSwitch wybiera blokujący TUN zamiast stopSelf()
        assertEquals(
            KillSwitchPolicy.RecoveryStartDecision.ENGAGE_KILL_SWITCH_BLACKHOLE,
            KillSwitchPolicy.recoveryStartDecision(
                vaultInFallbackMode = true,
                startedByUser = SecureStorage.startedByUser,
                killSwitchEnabled = SecureStorage.current.killSwitchEnabled,
            ),
        )
        assertEquals(
            KillSwitchPolicy.RecoveryStartDecision.STOP_SERVICE,
            KillSwitchPolicy.recoveryStartDecision(
                vaultInFallbackMode = true,
                startedByUser = true,
                killSwitchEnabled = false,
            ),
        )
        assertEquals(
            KillSwitchPolicy.RecoveryStartDecision.START_TUNNEL,
            KillSwitchPolicy.recoveryStartDecision(
                vaultInFallbackMode = false,
                startedByUser = true,
                killSwitchEnabled = true,
            ),
        )
    }

    @Test
    fun fallbackUserChangeWinsOnVaultRecoveryAndVaultWinsWhenUnchanged() {
        val encryptedVault = InMemorySharedPreferences().apply {
            edit()
                .putBoolean("started_by_user", true)
                .putBoolean("kill_switch_enabled", true)
                .putBoolean("auto_connect_on_boot", true)
                .commit()
        }
        val plainFlags = InMemorySharedPreferences()

        // 1. Normalny start — kill switch włączony, zsynchronizowany do zwykłych flag
        SecureStorage.initForTest(encryptedVault, plainFlags, usingFallback = false)
        assertTrue(SecureStorage.current.killSwitchEnabled)
        assertTrue(plainFlags.getBoolean("kill_switch_enabled", false))

        // 2. Awaria Keystore -> tryb awaryjny RAM
        SecureStorage.initForTest(InMemorySharedPreferences(), plainFlags, usingFallback = true)
        assertTrue(SecureStorage.isVaultInFallbackMode)
        assertTrue(SecureStorage.current.killSwitchEnabled)

        // 3. Użytkownik wyłącza Kill Switch w trybie awaryjnym
        SecureStorage.setKillSwitch(false)
        SecureStorage.flushDiskWritesForTest()
        assertFalse(SecureStorage.current.killSwitchEnabled)
        assertFalse(plainFlags.getBoolean("kill_switch_enabled", true))

        // 4. Odzyskanie zaszyfrowanego magazynu — zmiana użytkownika musi wygrać i trafić do magazynu
        SecureStorage.recoverVaultForTest(encryptedVault)
        assertFalse(SecureStorage.isVaultInFallbackMode)
        assertFalse(SecureStorage.current.killSwitchEnabled)
        assertFalse(encryptedVault.getBoolean("kill_switch_enabled", true))
        assertFalse(plainFlags.getBoolean("kill_switch_enabled", true))
        // Pozostałe niezmienione flagi pozostają zgodne z magazynem
        assertTrue(SecureStorage.current.autoConnectOnBoot)
        assertTrue(plainFlags.getBoolean("auto_connect_on_boot", false))
        assertTrue(SecureStorage.startedByUser)

        // 5. Bez zmian w trybie awaryjnym źródłem prawdy jest magazyn (nawet jeśli zwykłe flagi się rozjechały)
        plainFlags.edit().putBoolean("auto_connect_on_boot", false).commit()
        SecureStorage.initForTest(encryptedVault, plainFlags, usingFallback = false)
        assertTrue(SecureStorage.current.autoConnectOnBoot)
        assertTrue(plainFlags.getBoolean("auto_connect_on_boot", false))
    }
}
