package com.aliothmoon.maafw.ui.tasks

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.Density
import com.aliothmoon.maafw.R
import com.aliothmoon.maafw.domain.*
import com.aliothmoon.maafw.session.SessionIntent
import com.aliothmoon.maafw.theme.MaaFwTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class TaskListInteractionTest {
    @get:Rule val ui = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun repeatedTaskNamesKeepTheRightInstanceAcrossStartAndReorder() {
        val option = OptionEditorState("mode", "Mode", null, OptionKind.Switch, 0, null, emptyList(), emptyList())
        val tasks = (1..3).map {
            ResolvedConfiguredTask("id$it", "same", "Task $it", null, true, true, false, null, listOf(option))
        }
        val active = ResolvedRunConfiguration(RunConfigurationId("demo"), "Demo", true, tasks)
        val intents = mutableListOf<SessionIntent>()
        ui.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, 1.3f)) {
                MaaFwTheme(darkTheme = false) {
                    TaskList(active, false, true, intents::add, {}, { error("Unexpected edit") }, Modifier.fillMaxSize())
                }
            }
        }
        for (task in tasks) {
            val label = ui.activity.getString(R.string.tasks_start_from_here_description, task.label)
            ui.onNodeWithContentDescription(label).performTouchInput { click() }
            ui.waitForIdle()
            assertEquals(task.instanceId, (intents.single() as SessionIntent.Start).startFromTask?.taskInstanceId)
            intents.clear()
        }
        val more = ui.activity.getString(R.string.tasks_more_description, tasks.last().label)
        val drag = ui.activity.getString(R.string.tasks_drag_reorder)
        ui.onNodeWithContentDescription(more).performTouchInput { click() }
        ui.onNodeWithText(drag).performTouchInput { click() }
        ui.onAllNodesWithContentDescription(drag)[2].performTouchInput {
            swipe(center, Offset(center.x, -height * 1.8f), durationMillis = 600)
        }
        ui.waitForIdle()
        val move = intents.single() as SessionIntent.MoveTask
        assertEquals(tasks.last().instanceId, move.taskInstanceId)
        assertTrue(move.targetIndex in 0..1)
    }
}
