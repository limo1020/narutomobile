package com.aliothmoon.maafw.automation

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import com.aliothmoon.maafw.R
import com.aliothmoon.maafw.i18n.UiText
import com.aliothmoon.maafw.i18n.uiTextOf
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class KeepAwakeUiState(
    val enabled: Boolean = false,
    val message: UiText? = null,
)

class KeepAwakeManager(
    private val context: Context,
    scope: CoroutineScope,
) {
    private val mutableState = MutableStateFlow(KeepAwakeUiState())
    val state = mutableState.asStateFlow()

    init {
        scope.launch {
            KeepAwakeService.active.collect { active ->
                mutableState.update { it.copy(enabled = active) }
            }
        }
        scope.launch {
            KeepAwakeService.failure.collect { failed ->
                if (failed) {
                    mutableState.update { it.copy(message = uiTextOf(R.string.assistant_overlay_failed)) }
                }
            }
        }
    }

    fun setEnabled(enabled: Boolean) {
        mutableState.update { it.copy(message = null) }
        if (!enabled) {
            context.stopService(Intent(context, KeepAwakeService::class.java))
            return
        }
        if (!Settings.canDrawOverlays(context)) {
            mutableState.update { it.copy(message = uiTextOf(R.string.assistant_overlay_required)) }
            runCatching {
                context.startActivity(
                    Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${context.packageName}"))
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                )
            }
            return
        }
        runCatching {
            context.startForegroundService(Intent(context, KeepAwakeService::class.java))
        }.onFailure {
            mutableState.update { it.copy(message = uiTextOf(R.string.assistant_overlay_failed)) }
        }
    }
}
