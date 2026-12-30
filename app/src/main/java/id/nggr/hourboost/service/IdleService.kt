package id.nggr.hourboost.service

import android.annotation.SuppressLint
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import id.nggr.hourboost.HourBoostApp
import id.nggr.hourboost.notification.IdleNotifications
import id.nggr.hourboost.steam.session.ConnectionStatus
import id.nggr.hourboost.steam.session.SteamState
import id.nggr.hourboost.util.DiagnosticLog
import id.nggr.hourboost.util.localized
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/**
 * Keeps the process alive while games are idled or a sign-in is being approved. It owns no Steam
 * logic: it shows the state of the session manager and stops itself when it is not needed.
 *
 * The type is "specialUse" because no other foreground service type describes holding a status
 * connection open. "dataSync" would also be cut off after six hours a day from Android 15 on.
 */
class IdleService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val graph get() = (application as HourBoostApp).graph
    private val texts get() = localized(graph.settings.settings.value.language)
    private lateinit var wakeLock: PowerManager.WakeLock
    private var inForeground = false
    private var following = false

    /** True until it is known whether there is a session to resume. */
    private var resuming = false

    override fun onCreate() {
        super.onCreate()
        wakeLock = getSystemService(PowerManager::class.java)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "HourBoost:idle")
            .apply { setReferenceCounted(false) }
        inForeground = enterForeground()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (!inForeground) {
            // Android refused to restart the session in the background, so the user has to do it.
            IdleNotifications.alertInterrupted(texts)
            stopSelf()
            return START_NOT_STICKY
        }
        when {
            intent?.action == ACTION_STOP -> graph.session.stopIdle()

            // Android recreated the service after ending the process.
            intent == null -> {
                resuming = true
                graph.session.resumeInterruptedIdle {
                    scope.launch {
                        resuming = false
                        stopIfUnused()
                    }
                }
            }
        }
        followState()
        return START_STICKY
    }

    private fun followState() {
        if (following) return
        following = true
        scope.launch {
            graph.session.state.map { it.forNotification() }.distinctUntilChanged().collect(::show)
        }
    }

    private fun enterForeground(): Boolean = try {
        val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
        } else {
            0
        }
        ServiceCompat.startForeground(
            this,
            IdleNotifications.ONGOING_ID,
            IdleNotifications.ongoing(texts, graph.session.state.value),
            type,
        )
        true
    } catch (e: IllegalStateException) { // ForegroundServiceStartNotAllowedException, API 31+
        graph.log.add(TAG, "Foreground start refused: ${e.javaClass.simpleName}")
        false
    }

    private fun show(state: SteamState) {
        if (state.status == ConnectionStatus.LOADING) return
        updateWakeLock(state)
        if (state.needsService) {
            getSystemService(NotificationManager::class.java)
                .notify(IdleNotifications.ONGOING_ID, IdleNotifications.ongoing(texts, state))
        } else {
            stopIfUnused()
        }
    }

    private fun stopIfUnused() {
        val state = graph.session.state.value
        if (resuming || state.needsService || state.status == ConnectionStatus.LOADING) return
        state.notice?.let { if (!graph.isOnScreen) IdleNotifications.alert(texts, it) }
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    /**
     * Steam expects a heartbeat every few seconds, and Android does not run timers while the
     * processor sleeps. The lock is released whenever there is no network, because the system
     * wakes the app when one returns.
     */
    @SuppressLint("WakelockTimeout") // The session has no fixed length, and onDestroy releases it.
    private fun updateWakeLock(state: SteamState) {
        val needed = state.needsService && state.status != ConnectionStatus.WAITING_FOR_NETWORK
        if (needed && !wakeLock.isHeld) wakeLock.acquire()
        if (!needed && wakeLock.isHeld) wakeLock.release()
    }

    override fun onDestroy() {
        scope.cancel()
        if (wakeLock.isHeld) wakeLock.release()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    /** Drops what the notification does not show, so that it is not rebuilt for nothing. */
    private fun SteamState.forNotification() =
        copy(guard = null, signInError = null, libraryLoading = false, libraryUpdatedAt = 0L)

    companion object {
        const val ACTION_STOP = "id.nggr.hourboost.action.STOP_IDLE"
        private const val TAG = "service"

        fun start(context: Context, log: DiagnosticLog) {
            try {
                ContextCompat.startForegroundService(context, Intent(context, IdleService::class.java))
            } catch (e: IllegalStateException) { // Not allowed from the background, API 31+
                log.add(TAG, "Service start refused: ${e.javaClass.simpleName}")
            }
        }
    }
}
