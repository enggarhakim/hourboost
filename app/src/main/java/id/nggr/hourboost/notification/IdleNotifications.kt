package id.nggr.hourboost.notification

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import id.nggr.hourboost.MainActivity
import id.nggr.hourboost.R
import id.nggr.hourboost.service.IdleService
import id.nggr.hourboost.steam.idle.IdlePhase
import id.nggr.hourboost.steam.session.ConnectionStatus
import id.nggr.hourboost.steam.session.Notice
import id.nggr.hourboost.steam.session.SteamState
import id.nggr.hourboost.ui.components.noticeText
import id.nggr.hourboost.ui.components.statusText
import id.nggr.hourboost.util.Durations
import id.nggr.hourboost.util.SystemClocks

object IdleNotifications {
    const val ONGOING_ID = 1
    private const val ALERT_ID = 2
    private const val ONGOING_CHANNEL = "idle_session"
    private const val ALERT_CHANNEL = "alerts"

    fun createChannels(context: Context) {
        context.getSystemService(NotificationManager::class.java).createNotificationChannels(
            listOf(
                NotificationChannel(
                    ONGOING_CHANNEL,
                    context.getString(R.string.channel_session),
                    NotificationManager.IMPORTANCE_LOW,
                ).apply { setShowBadge(false) },
                NotificationChannel(
                    ALERT_CHANNEL,
                    context.getString(R.string.channel_alerts),
                    NotificationManager.IMPORTANCE_DEFAULT,
                ),
            ),
        )
    }

    fun ongoing(context: Context, state: SteamState): Notification {
        val idle = state.idle
        val signingIn = state.status == ConnectionStatus.SIGNING_IN
        val builder = NotificationCompat.Builder(context, ONGOING_CHANNEL)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(context.getString(R.string.app_name))
            .setContentIntent(openApp(context))
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)

        if (signingIn) {
            return builder.setContentText(context.getString(R.string.notification_signing_in)).build()
        }

        val games = context.resources
            .getQuantityString(R.plurals.games_idling, idle.appIds.size, idle.appIds.size)
        val elapsed = idle.elapsedMillis(SystemClocks.monotonicMillis())
        if (idle.phase == IdlePhase.RUNNING) {
            // Android counts the time itself, so the notification needs no updates while idling.
            builder.setContentText(context.getString(R.string.notification_running, games))
                .setUsesChronometer(true)
                .setShowWhen(true)
                .setWhen(SystemClocks.wallMillis() - elapsed)
        } else {
            val reason = if (idle.phase == IdlePhase.BLOCKED) {
                context.getString(R.string.idle_blocked)
            } else {
                context.getString(statusText(state.status))
            }
            builder.setContentText(
                context.getString(R.string.notification_paused, reason, Durations.clock(elapsed)),
            ).setShowWhen(false)
        }
        return builder
            .addAction(R.drawable.ic_stop, context.getString(R.string.stop_idle), stopIdle(context))
            .addAction(R.drawable.ic_open, context.getString(R.string.open_app), openApp(context))
            .build()
    }

    /** Tells the user that a session ended while the app was not on screen. */
    fun alert(context: Context, notice: Notice) = alert(context, context.getString(noticeText(notice)))

    fun alertInterrupted(context: Context) =
        alert(context, context.getString(R.string.notification_interrupted))

    private fun alert(context: Context, text: String) {
        // Without the notification permission Android drops this call silently.
        context.getSystemService(NotificationManager::class.java).notify(
            ALERT_ID,
            NotificationCompat.Builder(context, ALERT_CHANNEL)
                .setSmallIcon(R.drawable.ic_notification)
                .setContentTitle(context.getString(R.string.app_name))
                .setContentText(text)
                .setStyle(NotificationCompat.BigTextStyle().bigText(text))
                .setContentIntent(openApp(context))
                .setAutoCancel(true)
                .build(),
        )
    }

    fun clearAlert(context: Context) =
        context.getSystemService(NotificationManager::class.java).cancel(ALERT_ID)

    private fun openApp(context: Context): PendingIntent = PendingIntent.getActivity(
        context,
        0,
        Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    private fun stopIdle(context: Context): PendingIntent = PendingIntent.getService(
        context,
        1,
        Intent(context, IdleService::class.java).setAction(IdleService.ACTION_STOP),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )
}
