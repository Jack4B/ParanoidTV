package com.paranoidtv.app

import com.paranoidtv.app.storage.InMemorySharedPreferences
import com.paranoidtv.app.vpn.KillSwitchPolicy
import com.paranoidtv.app.vpn.QrPauseStore
import com.paranoidtv.app.vpn.TunnelStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class KillSwitchPolicyTest {

    @Test
    fun bootStartsVpnServiceWithoutNetworkWhenKillSwitchEnabled() {
        assertEquals(
            KillSwitchPolicy.BootAction.START_VPN_SERVICE,
            KillSwitchPolicy.bootAction(
                autoConnectOnBoot = true,
                startedByUser = true,
                killSwitchEnabled = true,
                hasNetwork = false,
            ),
        )
        assertEquals(
            KillSwitchPolicy.BootAction.DO_NOTHING,
            KillSwitchPolicy.bootAction(
                autoConnectOnBoot = true,
                startedByUser = true,
                killSwitchEnabled = false,
                hasNetwork = false,
            ),
        )
        assertEquals(
            KillSwitchPolicy.BootAction.START_VPN_SERVICE,
            KillSwitchPolicy.bootAction(
                autoConnectOnBoot = true,
                startedByUser = true,
                killSwitchEnabled = false,
                hasNetwork = true,
            ),
        )
    }

    @Test
    fun failStartNeverClearsStartedByUserFlag() {
        assertFalse(
            KillSwitchPolicy.shouldClearStartedByUser(
                userInitiatedStop = false,
                systemRevoked = false,
                startFailed = true,
            ),
        )
        assertTrue(
            KillSwitchPolicy.shouldClearStartedByUser(
                userInitiatedStop = true,
                systemRevoked = false,
                startFailed = false,
            ),
        )
        assertTrue(
            KillSwitchPolicy.shouldClearStartedByUser(
                userInitiatedStop = false,
                systemRevoked = true,
                startFailed = false,
            ),
        )
    }

    @Test
    fun qrScreenRequiresConsentAndRestoresExactPreviousProtectionState() {
        assertTrue(KillSwitchPolicy.requiresQrPauseConsent(TunnelStatus.STARTED))
        assertTrue(KillSwitchPolicy.requiresQrPauseConsent(TunnelStatus.KILL_SWITCH_BLOCKED))
        assertFalse(KillSwitchPolicy.requiresQrPauseConsent(TunnelStatus.STOPPED))

        assertEquals(
            KillSwitchPolicy.QrRestoreAction.RESTART_TUNNEL,
            KillSwitchPolicy.qrRestoreAction(TunnelStatus.STARTED, wasPausedByQr = true),
        )
        assertEquals(
            KillSwitchPolicy.QrRestoreAction.RESTORE_KILL_SWITCH_BLACKHOLE,
            KillSwitchPolicy.qrRestoreAction(TunnelStatus.KILL_SWITCH_BLOCKED, wasPausedByQr = true),
        )
        assertEquals(
            KillSwitchPolicy.QrRestoreAction.NONE,
            KillSwitchPolicy.qrRestoreAction(TunnelStatus.STARTED, wasPausedByQr = false),
        )
    }

    @Test
    fun qrSessionRestoresExactlyOnceOnStopOrExpiryAndRequiresReconsent() {
        val prefs = InMemorySharedPreferences()
        val session = KillSwitchPolicy.QrProtectionSession(
            initialStatus = TunnelStatus.STARTED,
            persistPending = { QrPauseStore.savePendingRestore(prefs, it) },
        )
        assertFalse(session.consentGranted)

        session.grantPause(TunnelStatus.STARTED)
        assertTrue(session.consentGranted)
        assertTrue(session.isPausedByQr)

        // ON_STOP przywraca tunel dokładnie raz i cofa zgodę przed powrotem na ekran QR
        assertEquals(KillSwitchPolicy.QrRestoreAction.RESTART_TUNNEL, session.onHostStop())
        assertFalse(session.consentGranted)
        assertFalse(session.isPausedByQr)
        // Kolejne wywołania (expiry + onDispose) nie mogą przywrócić drugi raz
        assertEquals(KillSwitchPolicy.QrRestoreAction.NONE, session.onServerExpired())
        assertEquals(KillSwitchPolicy.QrRestoreAction.NONE, session.onDispose())
        assertEquals(KillSwitchPolicy.QrRestoreAction.NONE, QrPauseStore.consumePendingRestoreAction(prefs))

        // Po ponownej zgodzie z Kill Switch wygaśnięcie 60 s przywraca blokadę dokładnie raz i cofa zgodę
        session.grantPause(TunnelStatus.KILL_SWITCH_BLOCKED)
        assertTrue(session.consentGranted)
        assertEquals(KillSwitchPolicy.QrRestoreAction.RESTORE_KILL_SWITCH_BLACKHOLE, session.onServerExpired())
        assertFalse(session.consentGranted)
        assertEquals(KillSwitchPolicy.QrRestoreAction.NONE, session.onDispose())
    }

    @Test
    fun qrPauseStoreRecoversProtectionOnceAfterProcessKill() {
        val prefs = InMemorySharedPreferences()
        QrPauseStore.savePendingRestore(prefs, TunnelStatus.STARTED)
        assertEquals(KillSwitchPolicy.QrRestoreAction.RESTART_TUNNEL, QrPauseStore.consumePendingRestoreAction(prefs))
        assertEquals(KillSwitchPolicy.QrRestoreAction.NONE, QrPauseStore.consumePendingRestoreAction(prefs))

        QrPauseStore.savePendingRestore(prefs, TunnelStatus.KILL_SWITCH_BLOCKED)
        assertEquals(
            KillSwitchPolicy.QrRestoreAction.RESTORE_KILL_SWITCH_BLACKHOLE,
            QrPauseStore.consumePendingRestoreAction(prefs),
        )
        assertEquals(KillSwitchPolicy.QrRestoreAction.NONE, QrPauseStore.consumePendingRestoreAction(prefs))
    }

    @Test
    fun staleStopCommandDoesNotKillServiceWhenNewerStartArrived() {
        assertTrue(KillSwitchPolicy.shouldStopServiceAfterStop(stopSeq = 5L, latestCommandSeq = 5L))
        assertFalse(KillSwitchPolicy.shouldStopServiceAfterStop(stopSeq = 5L, latestCommandSeq = 6L))

        val coord = KillSwitchPolicy.ServiceLifecycleCoordinator()
        coord.onStartRequested(startId = 1)
        val stopSeq = coord.onStopRequested(startId = 2)
        // ACTION_PING (startId=3) i ACTION_RELOAD (startId=4) po ACTION_STOP NIE blokują zatrzymania
        // i dostarczają najnowsze startId=4 do stopSelf(4), aby usługa oraz powiadomienie zniknęły!
        assertTrue(coord.onAuxiliaryCommand(startId = 3))
        assertTrue(coord.onAuxiliaryCommand(startId = 4))
        val decisionAfterAux = coord.stopDecision(stopSeq)
        assertTrue(decisionAfterAux.shouldStop)
        assertEquals(4, decisionAfterAux.stopStartId)

        // Natomiast nowszy ACTION_START (startId=5) blokuje zatrzymanie ze starego stopSeq
        coord.onStartRequested(startId = 5)
        assertFalse(coord.stopDecision(stopSeq).shouldStop)
    }

    @Test
    fun startedByUserTransitionMatchesVpnServiceStopRevokePauseAndFailStartPaths() {
        val vault = InMemorySharedPreferences()
        val flags = InMemorySharedPreferences()
        com.paranoidtv.app.storage.SecureStorage.initForTest(vault, flags, usingFallback = false)

        // 1. failStart: NIE czyści startedByUser
        com.paranoidtv.app.storage.SecureStorage.startedByUser = true
        if (KillSwitchPolicy.shouldClearStartedByUser(userInitiatedStop = false, systemRevoked = false, startFailed = true)) {
            com.paranoidtv.app.storage.SecureStorage.startedByUser = false
        }
        assertTrue(com.paranoidtv.app.storage.SecureStorage.startedByUser)

        // 2. Tymczasowa pauza (QR): NIE czyści startedByUser
        if (KillSwitchPolicy.shouldClearStartedByUser(userInitiatedStop = false, systemRevoked = false, startFailed = false)) {
            com.paranoidtv.app.storage.SecureStorage.startedByUser = false
        }
        assertTrue(com.paranoidtv.app.storage.SecureStorage.startedByUser)

        // 3. Świadome rozłączenie użytkownika: czyści startedByUser (zarówno w vault jak i plain flags)
        if (KillSwitchPolicy.shouldClearStartedByUser(userInitiatedStop = true, systemRevoked = false, startFailed = false)) {
            com.paranoidtv.app.storage.SecureStorage.startedByUser = false
        }
        assertFalse(com.paranoidtv.app.storage.SecureStorage.startedByUser)
        assertFalse(flags.getBoolean("started_by_user", true))

        // 4. onRevoke(): czyści startedByUser
        com.paranoidtv.app.storage.SecureStorage.startedByUser = true
        if (KillSwitchPolicy.shouldClearStartedByUser(userInitiatedStop = false, systemRevoked = true, startFailed = false)) {
            com.paranoidtv.app.storage.SecureStorage.startedByUser = false
        }
        assertFalse(com.paranoidtv.app.storage.SecureStorage.startedByUser)
        assertFalse(flags.getBoolean("started_by_user", true))
    }
}
