package com.aliothmoon.maafw.automation

import android.app.*
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.IBinder
import android.view.*
import android.widget.TextView
import androidx.core.app.NotificationCompat
import com.aliothmoon.maafw.MainActivity
import com.aliothmoon.maafw.R
import com.aliothmoon.maafw.i18n.uiTextOf
import com.aliothmoon.maafw.i18n.resolve
import com.aliothmoon.maafw.service.SpecialUseFgsGate
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

private fun notification(service: Service, title: Int, action: String): Notification {
    val manager = service.getSystemService(NotificationManager::class.java)
    manager.createNotificationChannel(NotificationChannel("assistant_support", uiTextOf(R.string.assistant_title).resolve(service), NotificationManager.IMPORTANCE_LOW))
    val content = PendingIntent.getActivity(service, 0, Intent(service, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    val stop = PendingIntent.getService(service, title, Intent(service, service.javaClass).setAction(action), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    return NotificationCompat.Builder(service, "assistant_support")
        .setSmallIcon(android.R.drawable.ic_lock_idle_lock)
        .setContentTitle(service.getString(title)).setContentIntent(content).setOngoing(true).setSilent(true)
        .addAction(0, uiTextOf(R.string.assistant_stop).resolve(service), stop).build()
}

class KeepAwakeService : Service() {
    private var view: TextView? = null
    override fun onBind(intent: Intent?): IBinder? = null
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == "stop") { stopSelf(); return START_NOT_STICKY }
        try {
            SpecialUseFgsGate.startForeground(this, 8201, notification(this, R.string.assistant_keep_awake, "stop"))
            if (view == null) {
                val density = resources.displayMetrics.density
                val params = WindowManager.LayoutParams(WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT,
                    WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON,
                    PixelFormat.TRANSLUCENT).apply { gravity = Gravity.TOP or Gravity.START; x = (12 * density).toInt(); y = (180 * density).toInt() }
                val widget = TextView(this).apply {
                    text = uiTextOf(R.string.assistant_awake_widget).resolve(this@KeepAwakeService)
                    textSize = 12f; typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL); setTextColor(Color.WHITE)
                    setPadding((14*density).toInt(), (12*density).toInt(), (14*density).toInt(), (12*density).toInt())
                    background = GradientDrawable().apply { setColor(0xF2172440.toInt()); cornerRadius = 10*density }
                    contentDescription = text
                    setOnClickListener { stopSelf() }
                }
                var downX = 0f; var downY = 0f; var startX = 0; var startY = 0; var moved = false
                widget.setOnTouchListener { v, event ->
                    when (event.actionMasked) {
                        MotionEvent.ACTION_DOWN -> { downX = event.rawX; downY = event.rawY; startX = params.x; startY = params.y; moved = false; true }
                        MotionEvent.ACTION_MOVE -> {
                            if (kotlin.math.abs(event.rawX-downX)+kotlin.math.abs(event.rawY-downY)>8*density) moved = true
                            if (moved) { params.x = startX+(event.rawX-downX).toInt(); params.y = startY+(event.rawY-downY).toInt(); getSystemService(WindowManager::class.java).updateViewLayout(v,params) }; true
                        }
                        MotionEvent.ACTION_UP -> { if (!moved) v.performClick(); true }
                        else -> true
                    }
                }
                getSystemService(WindowManager::class.java).addView(widget, params)
                view = widget
            }
            mutableActive.value = true
            mutableFailure.value = false
        } catch (_: Exception) { mutableFailure.value = true; stopSelf() }
        return START_NOT_STICKY
    }
    override fun onDestroy() {
        view?.let { runCatching { getSystemService(WindowManager::class.java).removeView(it) } }
        view = null; mutableActive.value = false; super.onDestroy()
    }
    companion object {
        private val mutableActive = MutableStateFlow(false)
        private val mutableFailure = MutableStateFlow(false)
        val active = mutableActive.asStateFlow()
        val failure = mutableFailure.asStateFlow()
    }
}
