package com.aliothmoon.maafw.privileged.direct

import android.app.PendingIntent
import android.app.RemoteInput
import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.IBinder
import androidx.annotation.RequiresApi
import com.aliothmoon.maafw.R
import com.aliothmoon.maafw.privileged.RemoteAccessCoordinator
import com.aliothmoon.maafw.ui.notification.PairingNotification
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.UUID

/** A user-initiated, two-minute window. No listener, polling, wake lock or automatic restart. */
@RequiresApi(31)
internal class PairingService : Service() {
    companion object {
        private const val OPEN = "man.direct.OPEN"
        private const val WINDOW_MS = 120_000L
        private val stage = MutableStateFlow(PairingStage.Idle)
        val state = stage.asStateFlow()

        fun begin(context: Context) {
            if (stage.value.active || !DirectAccess.selected() || DirectAccess.state.value.busy) return
            stage.value = PairingStage.Opening
            try {
                if (!PairingNotification(context).allowed()) {
                    stage.value = PairingStage.Blocked
                    return
                }
                checkNotNull(context.startForegroundService(Intent(context, PairingService::class.java).setAction(OPEN)))
            } catch (_: Exception) {
                stage.value = PairingStage.Failed
            }
        }

        fun cancel(context: Context) {
            if (stage.value.active) {
                stage.value = PairingStage.Idle
                context.stopService(Intent(context, PairingService::class.java))
            }
        }
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val notice by lazy { PairingNotification(this) }
    private var replyToken: String? = null
    private var cancelToken: String? = null
    private var replyAction: PendingIntent? = null
    private var cancelAction: PendingIntent? = null
    private var running = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val action = intent?.action
        try {
            when {
                action == OPEN && stage.value == PairingStage.Opening && !running -> startWindow()
                !running -> stopSelf(startId)
                action == null -> Unit
                action == cancelToken -> finish()
                action == replyToken && stage.value.acceptsInput -> {
                    replyToken = null
                    val input = runCatching {
                        RemoteInput.getResultsFromIntent(intent)?.getCharSequence(PairingNotification.REPLY)
                    }.getOrNull()
                    intent.clipData = null
                    receive(stage.value, input)
                }
            }
        } catch (_: Exception) {
            finish(PairingStage.Failed)
        }
        return START_NOT_STICKY
    }

    private fun startWindow() {
        notice.clearResult()
        running = true
        cancelToken = UUID.randomUUID().toString()
        cancelAction = action(checkNotNull(cancelToken), PendingIntent.FLAG_IMMUTABLE)
        show(PairingStage.Code, foreground = true)
        if (!DirectAccess.selected() || !notice.allowed()) {
            finish(if (DirectAccess.selected()) PairingStage.Blocked else PairingStage.Idle)
            return
        }
        scope.launch {
            delay(WINDOW_MS)
            expire()
        }
        scope.launch {
            RemoteAccessCoordinator.state.collect {
                if (!DirectAccess.selected()) finish()
            }
        }
    }

    private fun action(token: String, flags: Int) = PendingIntent.getService(
        this, 0, Intent(this, PairingService::class.java).setAction(token),
        flags or PendingIntent.FLAG_ONE_SHOT
    )

    private fun show(next: PairingStage, hint: Int? = null, foreground: Boolean = false) {
        if (!running) return
        replyAction?.cancel()
        replyToken = if (next.acceptsInput) UUID.randomUUID().toString() else null
        // Only RemoteInput needs mutability. The service is explicit, non-exported and one-shot.
        replyAction = replyToken?.let { action(it, PendingIntent.FLAG_MUTABLE) }
        val notification = notice.active(next, hint, replyAction, checkNotNull(cancelAction))
        if (foreground) startForeground(PairingNotification.ACTIVE, notification) else notice.update(notification)
        stage.value = next
    }

    private fun receive(before: PairingStage, value: CharSequence?) {
        val input = parseReply(before, value) ?: return show(before, before.inputHelp())
        show(if (input.code.isEmpty()) PairingStage.Connecting else PairingStage.Pairing)
        scope.launch {
            try {
                val outcome = DirectAccess.submit(input.pairPort, input.code, input.connectPort) {
                    show(PairingStage.Connecting)
                }
                val retry = outcome.retryStage(before)
                when {
                    retry != null -> show(retry, when (outcome) {
                        DirectResult.ConnectionFailed -> R.string.direct_reply_connect_failed
                        else -> outcome.error
                    })
                    outcome == DirectResult.Connected -> finish(
                        title = R.string.direct_connected, message = R.string.direct_success_hint
                    )
                    outcome == DirectResult.Unsupported || outcome == DirectResult.BridgeMissing -> finish(
                        PairingStage.Idle, R.string.direct_title, outcome.error
                    )
                    else -> finish()
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                finish(PairingStage.Failed)
            }
        }
    }

    private fun expire() = finish(PairingStage.Expired, R.string.direct_title, R.string.direct_expired)

    private fun finish(next: PairingStage = PairingStage.Idle, title: Int? = null, message: Int? = null) {
        running = false
        stage.value = next
        scope.coroutineContext.cancelChildren()
        discardActions()
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
        if (title != null && message != null) runCatching { notice.result(title, message) }
    }

    private fun discardActions() {
        replyAction?.cancel()
        cancelAction?.cancel()
        replyAction = null
        cancelAction = null
        replyToken = null
        cancelToken = null
    }

    override fun onTimeout(startId: Int) = expire()
    override fun onTimeout(startId: Int, fgsType: Int) = expire()

    override fun onDestroy() {
        if (running && stage.value.active) stage.value = PairingStage.Idle
        running = false
        scope.cancel()
        discardActions()
        super.onDestroy()
    }
}
