package com.paranoidtv.app.vpn

/**
 * Czyste reguły polityki Kill Switch (testowalne bezpośrednio na JVM).
 */
object KillSwitchPolicy {

    enum class BootAction { DO_NOTHING, START_VPN_SERVICE }
    enum class QrRestoreAction { NONE, RESTART_TUNNEL, RESTORE_KILL_SWITCH_BLACKHOLE }

    /**
     * Określa akcję przy starcie systemu (`BOOT_COMPLETED` / `MY_PACKAGE_REPLACED`):
     * gdy włączony jest Kill Switch, usługa VPN musi wystartować nawet przy braku sieci,
     * aby założyć blokujący interfejs TUN zamiast po cichu zrezygnować.
     */
    fun bootAction(
        autoConnectOnBoot: Boolean,
        startedByUser: Boolean,
        killSwitchEnabled: Boolean,
        hasNetwork: Boolean,
    ): BootAction {
        if (!autoConnectOnBoot || !startedByUser) return BootAction.DO_NOTHING
        return if (hasNetwork || killSwitchEnabled) {
            BootAction.START_VPN_SERVICE
        } else {
            BootAction.DO_NOTHING
        }
    }

    /**
     * Flaga `startedByUser` jest zerowana WYŁĄCZNIE po świadomym rozłączeniu użytkownika lub `onRevoke()`,
     * nigdy po nieudanym starcie (`failStart`) ani tymczasowej pauzie (np. na czas QR).
     */
    fun shouldClearStartedByUser(
        userInitiatedStop: Boolean,
        systemRevoked: Boolean,
        startFailed: Boolean,
    ): Boolean = (userInitiatedStop || systemRevoked) && !startFailed

    fun requiresQrPauseConsent(currentStatus: TunnelStatus): Boolean =
        currentStatus == TunnelStatus.STARTED || currentStatus == TunnelStatus.KILL_SWITCH_BLOCKED

    fun qrRestoreAction(previousStatus: TunnelStatus, wasPausedByQr: Boolean): QrRestoreAction {
        if (!wasPausedByQr) return QrRestoreAction.NONE
        return when (previousStatus) {
            TunnelStatus.STARTED -> QrRestoreAction.RESTART_TUNNEL
            TunnelStatus.KILL_SWITCH_BLOCKED -> QrRestoreAction.RESTORE_KILL_SWITCH_BLACKHOLE
            else -> QrRestoreAction.NONE
        }
    }
}
