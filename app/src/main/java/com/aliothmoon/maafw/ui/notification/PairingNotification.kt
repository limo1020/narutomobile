package com.aliothmoon.maafw.ui.notification

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.RemoteInput
import android.content.Context
import android.content.Intent
import android.graphics.drawable.Icon
import androidx.annotation.RequiresApi
import com.aliothmoon.maafw.MainActivity
import com.aliothmoon.maafw.R
import com.aliothmoon.maafw.privileged.direct.PairingStage

@RequiresApi(31)
internal class PairingNotification(private val context: Context) {
    companion object {
        const val CHANNEL = "man.direct.pairing"
        const val ACTIVE = 1006
        const val RESULT = 1007
        const val REPLY = "man.direct.input"
    }

    private val manager = checkNotNull(context.getSystemService(NotificationManager::class.java))

    fun allowed(): Boolean {
        if (!manager.areNotificationsEnabled()) return false
        val name = context.getString(R.string.direct_title)
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL, name, NotificationManager.IMPORTANCE_DEFAULT).apply {
                setShowBadge(false)
                setSound(null, null)
                enableVibration(false)
                lockscreenVisibility = Notification.VISIBILITY_SECRET
            }
        )
        return (manager.getNotificationChannel(CHANNEL)?.importance ?: 0) > NotificationManager.IMPORTANCE_NONE
    }

    private fun base(title: Int, body: Int): Notification.Builder {
        val message = context.getString(body)
        return Notification.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(context.getString(title))
            .setContentText(message)
            .setStyle(Notification.BigTextStyle().bigText(message))
            .setShowWhen(false)
            .setOnlyAlertOnce(true)
            .setLocalOnly(true)
            .setVisibility(Notification.VISIBILITY_SECRET)
            .setAllowSystemGeneratedContextualActions(false)
            .setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE)
    }

    fun active(stage: PairingStage, hint: Int?, reply: PendingIntent?, cancel: PendingIntent): Notification {
        val title = when (stage) {
            PairingStage.Pairing -> R.string.direct_pairing_now
            PairingStage.Connecting -> R.string.direct_connecting
            PairingStage.ConnectionPort -> R.string.direct_port_title
            else -> R.string.direct_notify_title
        }
        val body = hint ?: when (stage) {
            PairingStage.Code -> R.string.direct_notify_body
            PairingStage.CodeWithPort -> R.string.direct_pair_port_missing
            PairingStage.ConnectionPort -> R.string.direct_need_port
            PairingStage.Pairing -> R.string.direct_hold
            else -> R.string.direct_connecting_hint
        }
        val builder = base(title, body).setOngoing(true).setDeleteIntent(cancel)
        val icon = Icon.createWithResource(context, R.drawable.ic_notification)
        if (reply != null) {
            val label = when (stage) {
                PairingStage.ConnectionPort -> R.string.direct_reply_port
                PairingStage.CodeWithPort -> R.string.direct_reply_both
                else -> R.string.direct_reply_code
            }
            val input = RemoteInput.Builder(REPLY).setLabel(context.getString(label))
                .setAllowFreeFormInput(true).build()
            builder.addAction(
                Notification.Action.Builder(icon, context.getString(label), reply)
                    .addRemoteInput(input)
                    .setAllowGeneratedReplies(false)
                    .setAuthenticationRequired(true)
                    .setSemanticAction(Notification.Action.SEMANTIC_ACTION_REPLY)
                    .build()
            )
        }
        return builder.addAction(
            Notification.Action.Builder(icon, context.getString(R.string.direct_back), cancel).build()
        ).build()
    }

    fun update(notification: Notification) = manager.notify(ACTIVE, notification)
    fun clearResult() = manager.cancel(RESULT)

    fun result(title: Int, body: Int) {
        val launch = Intent(context, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        val open = PendingIntent.getActivity(context, RESULT, launch, PendingIntent.FLAG_IMMUTABLE)
        manager.notify(RESULT, base(title, body).setContentIntent(open)
            .setAutoCancel(true).setTimeoutAfter(45_000L).build())
    }
}
