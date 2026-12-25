package com.paranoidtv.app

import com.paranoidtv.app.vpn.KillSwitchPolicy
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
}
