package com.paranoidtv.app.vpn

import android.content.Context
import android.content.SharedPreferences

/**
 * Czyste reguły polityki Kill Switch (testowalne bezpośrednio na JVM).
 */
object KillSwitchPolicy {

    enum class BootAction { DO_NOTHING, START_VPN_SERVICE }
    enum class QrRestoreAction { NONE, RESTART_TUNNEL, RESTORE_KILL_SWITCH_BLACKHOLE }
    enum class RecoveryStartDecision { STOP_SERVICE, START_TUNNEL, ENGAGE_KILL_SWITCH_BLACKHOLE }

    /**
     * Decyzja przy starcie po `intent == null` lub starcie systemu:
     * gdy zaszyfrowany magazyn nadal jest w trybie awaryjnym RAM (mimo ponowienia),
     * a `startedByUser` i `killSwitchEnabled` są włączone, usługa zakłada blokujący TUN zamiast `stopSelf()`.
     */
    fun recoveryStartDecision(
        vaultInFallbackMode: Boolean,
        startedByUser: Boolean,
        killSwitchEnabled: Boolean,
    ): RecoveryStartDecision {
        if (!startedByUser) return RecoveryStartDecision.STOP_SERVICE
        if (vaultInFallbackMode) {
            return if (killSwitchEnabled) {
                RecoveryStartDecision.ENGAGE_KILL_SWITCH_BLACKHOLE
            } else {
                RecoveryStartDecision.STOP_SERVICE
            }
        }
        return RecoveryStartDecision.START_TUNNEL
    }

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

    /**
     * Chroni przed wyścigiem w `ParanoidVpnService`: starszy `stopTunnel` / `failStart`
     * NIE może zatrzymać usługi, jeśli w międzyczasie nadeszła nowsza komenda cyklu życia
     * (np. `ACTION_START` lub `ACTION_ENGAGE_KILL_SWITCH`).
     */
    fun shouldStopServiceAfterStop(stopSeq: Long, latestCommandSeq: Long): Boolean =
        stopSeq == latestCommandSeq

    data class StopServiceDecision(
        val shouldStop: Boolean,
        val stopStartId: Int,
    )

    /**
     * Koordynator cyklu życia `ParanoidVpnService` (testowalny na JVM):
     * - `lifecycleSeq` zwiększają WYŁĄCZNIE komendy cyklu życia (START / STOP / PAUSE / ENGAGE / RESTART / REVOKE).
     * - Komendy pomocnicze (`ACTION_PING`, `ACTION_RELOAD`) aktualizują `latestStartId`, ale NIE zwiększają
     *   `lifecycleSeq`, dzięki czemu nigdy nie blokują zatrzymania usługi po wcześniejszym `ACTION_STOP`.
     * - `stopDecision(stopSeq)` zwraca aktualne `latestStartId`, aby `stopSelf(latestStartId)` faktycznie
     *   zakończyło usługę nawet wtedy, gdy po `ACTION_STOP` przyszło nowsze `startId` z `ACTION_PING`/`ACTION_RELOAD`.
     */
    class ServiceLifecycleCoordinator {
        private val lock = Any()
        private var lifecycleSeq: Long = 0L
        private var latestStartId: Int = -1
        private var activeDesired: Boolean = false

        fun currentSeq(): Long = synchronized(lock) { lifecycleSeq }
        fun currentStartId(): Int = synchronized(lock) { latestStartId }

        fun onStartRequested(startId: Int): Long = synchronized(lock) {
            if (startId > 0) latestStartId = startId
            activeDesired = true
            ++lifecycleSeq
        }

        fun onStopRequested(startId: Int = -1): Long = synchronized(lock) {
            if (startId > 0) latestStartId = startId
            activeDesired = false
            ++lifecycleSeq
        }

        /**
         * Rejestruje komendę pomocniczą (`ACTION_PING` / `ACTION_RELOAD`).
         * Zwraca `true`, jeśli usługa nie powinna działać (np. była zatrzymywana/zatrzymana)
         * i wywołujący powinien od razu wywołać `stopSelf(startId)` bez uruchamiania pracy.
         */
        fun onAuxiliaryCommand(startId: Int): Boolean = synchronized(lock) {
            if (startId > 0) latestStartId = startId
            !activeDesired
        }

        fun stopDecision(stopSeq: Long): StopServiceDecision = synchronized(lock) {
            if (shouldStopServiceAfterStop(stopSeq, lifecycleSeq)) {
                StopServiceDecision(shouldStop = true, stopStartId = latestStartId)
            } else {
                StopServiceDecision(shouldStop = false, stopStartId = -1)
            }
        }
    }

    /**
     * Maszyna stanów sesji pauzy VPN/Kill Switch dla ekranu QR (TV i Mobile):
     * - Przywraca ochronę dokładnie raz (przy `ON_STOP`, po wygaśnięciu 60 s lub w `onDispose`).
     * - Po przywróceniu w `ON_STOP` lub po wygaśnięciu wymaga ponownej zgody użytkownika.
     * - Zapisuje stan pauzy w trwałym magazynie, dzięki czemu po ubiciu procesu w trakcie pauzy
     *   ochrona zostanie przywrócona przy kolejnym starcie aplikacji lub usługi.
     */
    class QrProtectionSession(
        initialStatus: TunnelStatus,
        private val persistPending: (TunnelStatus?) -> Unit = {},
    ) {
        private var pausedStatus: TunnelStatus? = null
        var consentGranted: Boolean = !requiresQrPauseConsent(initialStatus)
            private set

        val isPausedByQr: Boolean get() = pausedStatus != null

        fun grantPause(currentStatus: TunnelStatus) {
            consentGranted = true
            if (requiresQrPauseConsent(currentStatus)) {
                pausedStatus = currentStatus
                persistPending(currentStatus)
            }
        }

        fun onHostStop(): QrRestoreAction {
            val action = consumeRestoreOnce()
            if (action != QrRestoreAction.NONE) {
                consentGranted = false
            }
            return action
        }

        fun onServerExpired(): QrRestoreAction {
            val action = consumeRestoreOnce()
            if (action != QrRestoreAction.NONE) {
                consentGranted = false
            }
            return action
        }

        fun onDispose(): QrRestoreAction = consumeRestoreOnce()

        fun consumeRestoreOnce(): QrRestoreAction {
            val prev = pausedStatus ?: return QrRestoreAction.NONE
            pausedStatus = null
            persistPending(null)
            return qrRestoreAction(prev, wasPausedByQr = true)
        }
    }
}

/**
 * Lekki, nieszyfrowany magazyn flagi pauzy QR (nie zawiera żadnych sekretów) —
 * pozwala przywrócić VPN / Kill Switch po ubiciu procesu w trakcie aktywnej pauzy QR.
 */
object QrPauseStore {
    private const val PREFS_NAME = "paranoidtv_qr_pause_state"
    private const val KEY_PENDING_RESTORE = "pending_qr_restore_status"

    private fun prefs(context: Context): SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun savePendingRestore(context: Context, status: TunnelStatus?) {
        savePendingRestore(prefs(context), status)
    }

    internal fun savePendingRestore(prefs: SharedPreferences, status: TunnelStatus?) {
        val serialized = when (status) {
            TunnelStatus.STARTED -> TunnelStatus.STARTED.name
            TunnelStatus.KILL_SWITCH_BLOCKED -> TunnelStatus.KILL_SWITCH_BLOCKED.name
            else -> null
        }
        prefs.edit().apply {
            if (serialized != null) putString(KEY_PENDING_RESTORE, serialized)
            else remove(KEY_PENDING_RESTORE)
        }.commit()
    }

    fun consumePendingRestoreAction(context: Context): KillSwitchPolicy.QrRestoreAction =
        consumePendingRestoreAction(prefs(context))

    internal fun consumePendingRestoreAction(prefs: SharedPreferences): KillSwitchPolicy.QrRestoreAction {
        val raw = prefs.getString(KEY_PENDING_RESTORE, null) ?: return KillSwitchPolicy.QrRestoreAction.NONE
        prefs.edit().remove(KEY_PENDING_RESTORE).commit()
        val prev = runCatching { TunnelStatus.valueOf(raw) }.getOrNull() ?: return KillSwitchPolicy.QrRestoreAction.NONE
        return KillSwitchPolicy.qrRestoreAction(prev, wasPausedByQr = true)
    }
}

