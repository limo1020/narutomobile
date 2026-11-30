package com.aliothmoon.maafw.ui.home

import androidx.compose.foundation.layout.Column
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.aliothmoon.maafw.R
import com.aliothmoon.maafw.automation.KeepAwakeUiState
import com.aliothmoon.maafw.i18n.asString
import com.aliothmoon.maafw.session.SessionIntent
import com.aliothmoon.maafw.ui.components.MaaCard
import com.aliothmoon.maafw.ui.components.MaaSwitchRow

@Composable
internal fun KeepAwakeCard(state: KeepAwakeUiState, onIntent: (SessionIntent) -> Unit) {
    Column {
        MaaSwitchRow(
            stringResource(R.string.assistant_keep_awake),
            state.enabled,
            { onIntent(SessionIntent.SetKeepAwake(it)) },
        )
        state.message?.let {
            Text(
                it.asString(),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
            )
        }
    }
}
