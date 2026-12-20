package com.aliothmoon.maafw.ui.notification

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.annotation.RequiresApi
import com.aliothmoon.maafw.MainActivity
import com.aliothmoon.maafw.R
import com.aliothmoon.maafw.privileged.direct.DirectSessionService
import com.aliothmoon.maafw.privileged.direct.DirectSessionService.Companion.CHANNEL
import com.aliothmoon.maafw.privileged.direct.DirectSessionService.Companion.DISCONNECT
import com.aliothmoon.maafw.privileged.direct.DirectSessionService.Companion.NOTIFICATION

@RequiresApi(31)
internal fun Context.directSessionNotification(busy: Boolean = false): Notification {
    val manager = getSystemService(NotificationManager::class.java)!!
    manager.createNotificationChannel(
        NotificationChannel(CHANNEL, getString(R.string.direct_session_channel), NotificationManager.IMPORTANCE_LOW).apply {
            setShowBadge(false)
            setSound(null, null)
            enableVibration(false)
        }
    )
    val open = PendingIntent.getActivity(this, NOTIFICATION,
        Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    val stop = PendingIntent.getService(this, NOTIFICATION,
        Intent(this, DirectSessionService::class.java).setAction(DISCONNECT), PendingIntent.FLAG_IMMUTABLE)
    val body = getString(if (busy) R.string.direct_session_busy else R.string.direct_session_body)
    return Notification.Builder(this, CHANNEL)
        .setSmallIcon(R.drawable.ic_notification)
        .setContentTitle(getString(R.string.direct_connected))
        .setContentText(body)
        .setStyle(Notification.BigTextStyle().bigText(body))
        .setOnlyAlertOnce(true).setShowWhen(false).setOngoing(true)
        .setLocalOnly(true).setVisibility(Notification.VISIBILITY_PRIVATE)
        .setContentIntent(open)
        .addAction(Notification.Action.Builder(null as android.graphics.drawable.Icon?,
            getString(R.string.direct_disconnect), stop).setAuthenticationRequired(true).build())
        .build()
}
