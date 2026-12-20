package com.aliothmoon.maafw.runner

import com.aliothmoon.maafw.R
import com.aliothmoon.maafw.config.ConfigurationResolver
import com.aliothmoon.maafw.config.InMemoryUserConfigurationStore
import com.aliothmoon.maafw.domain.*
import com.aliothmoon.maafw.i18n.uiTextOf
import com.aliothmoon.maafw.project.FakeProjectRepository
import com.aliothmoon.maafw.project.ProjectState
import java.io.File
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlinx.serialization.json.JsonObject
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class RunInsightsTest {
    @get:Rule val folder = TemporaryFolder()
    private val id = RunConfigurationId("c1")
    private fun task(key: String) = TaskDefinition(
        name = key, entry = key, label = key, description = null,
        groups = emptyList(), optionNames = emptyList(), pipelineOverride = JsonObject(emptyMap()),
        controllers = emptyList(), resources = emptyList(), defaultCheck = true,
    )
    private val project = ProjectDefinition(
        name = "demo", version = "1", controllers = listOf(ControllerDefinition()),
        resources = listOf(ResourceDefinition("官服", listOf("./base"))),
        tasks = listOf("start_up","daily","switch_account").map(::task),
        groups = listOf(TaskGroupDefinition(name = "ungrouped", isUngrouped = true)),
        options = emptyMap(), templates = emptyList(),
    )
    private val tasks = listOf(ConfiguredTask("start_up", instanceId = "boot")) +
        listOf("a", "b", "c", "d").map { ConfiguredTask("daily", instanceId = it) }
    private fun config(items: List<ConfiguredTask> = tasks) = UserConfiguration(
        initialized = true, activeResourceName = "官服",
        configurations = listOf(RunConfiguration(id, "日常", items)), activeConfigurationId = id,
    )
    private fun plan(selected: Set<String>? = null) =
        (RunPlanBuilder.build(project, config(), onlyInstances = selected) as RunPlanResult.Success).plan
    private val key = HistoryKey.of(project, config(), id)!!
    private val start = listOf(TaskResult("start_up", true), TaskResult("daily", true), TaskResult("daily", false))
    private fun state(result: ExecutionResult, stopped: Int? = null, round: String = "x") = RunnerState(
        latestResult = result,
        presentation = RunPresentation(round, id, tasks.map { it.taskName }, 0L, cancelledIndex = stopped,
            endedNs = 42, observedMs = listOf(500L, 1000L, 7000L, 1200L, 1500L)),
    )
    private fun previous() = RoundSnapshot(key, null, null, 5).finish(
        plan(), "x", state(ExecutionResult.CompletedWithFailures(start)),
    )

    @Test fun nonContiguousRetryKeepsOrderAndDoesNotChangeSelection() {
        val selected = plan(linkedSetOf("d","b"))
        assertEquals(listOf("b","d"), selected.tasks.map { it.instanceId })
        assertTrue(selected.prepareGameBeforeStart)
        assertEquals("start_up", selected.startPreparation?.entry)
        assertEquals(listOf("boot","a","b","c","d"), plan().tasks.map { it.instanceId })
        assertFalse(plan().prepareGameBeforeStart)
        assertEquals(plan().tasks[2],selected.tasks.first())
    }

    @Test fun emptyDisabledUnknownAndStartTasksCannotBeDispatched() {
        val config = config(tasks.map { if (it.instanceId == "c") it.copy(enabled = false) else it })
        for (ids in listOf(emptySet(), setOf("c"), setOf("b","other"), setOf("boot"))) {
            assertEquals(RunPlanResult.StartTaskUnavailable, RunPlanBuilder.build(project,config,onlyInstances=ids))
        }
        assertEquals(RunPlanResult.StartTaskUnavailable,
            RunPlanBuilder.build(project,config,startFromTaskInstanceId="a",onlyInstances=setOf("a")))
    }

    @Test fun cancelledAndUnknownWorkIsNotClassifiedAsNew() {
        val interrupted = RoundSnapshot(key,null,null,5).finish(plan(),"x",state(ExecutionResult.Cancelled(start),2))
        assertEquals(mapOf("b" to Remainder.Interrupted, "c" to Remainder.NotStarted, "d" to Remainder.NotStarted), interrupted.pending)
        val lost = RoundSnapshot(key,null,null,5).finish(plan(),"x",state(ExecutionResult.Failed(
            uiTextOf(R.string.msg_fail_default),start)))
        assertEquals(Remainder.Unconfirmed, lost.pending["c"])
        assertEquals(Remainder.Failed, lost.pending["b"])
        assertFalse(lost.durations.containsKey("b"))
    }

    @Test fun duplicatedNamesAndPartialRetryKeepUnselectedItems() {
        val last = previous()
        assertEquals(setOf("b","c","d"),last.pending.keys)
        val chosen = setOf("b","d")
        val next = RoundSnapshot(key,last,chosen,5).finish(plan(chosen),"y",
            state(ExecutionResult.Completed(listOf(TaskResult("daily",true),TaskResult("daily",true))),round="y"))
        assertEquals(mapOf("c" to Remainder.NotStarted), next.pending)
        val done = RoundSnapshot(key,next,setOf("c"),5).finish(plan(setOf("c")),"z",
            state(ExecutionResult.Completed(listOf(TaskResult("daily",true))),round="z"))
        assertTrue(done.pending.isEmpty())
        assertEquals(setOf("boot","a","b","c","d"),done.durations.keys)
    }

    @Test fun failedTaskDoesNotBecomeFreshIfRetryIsStoppedEarly() {
        val selected=setOf("b","c")
        val stopped = RoundSnapshot(key,previous(),selected,5).finish(plan(selected),"x",state(ExecutionResult.Cancelled(emptyList())))
        assertEquals(Remainder.Failed,stopped.pending["b"])
        assertEquals(Remainder.NotStarted,stopped.pending["d"])
    }

    @Test fun expiredOffersAndChangedConfigurationAreRefused() {
        val old = previous()
        val request = CatchUpRequest(id, "x", setOf("b"))
        assertTrue(key.allows(old, request, 5))
        assertFalse(key.allows(old, request, 6))
        assertFalse(key.allows(old, request.copy(selected=setOf("a")), 5))
        assertFalse(key.allows(old, request.copy(round="other"), 5))
        assertFalse(key.allows(old, request.copy(configurationId=RunConfigurationId("other")), 5))
        val changed = config().copy(globalOptionValues = mapOf("server" to OptionValue.SingleCase("2")))
        assertFalse(HistoryKey.of(project,changed,id)!!.allows(old,request,5))
        assertNotEquals(key, HistoryKey.of(project, config(tasks.reversed()), id))
        assertNotEquals(key, HistoryKey.of(project.copy(version="2"), config(), id))
        assertEquals(key,HistoryKey.of(project,config().copy(themeMode = ThemeMode.PureDark),id))
        assertNull(HistoryKey.of(project,config(tasks + tasks[1]),id))
    }

    @Test fun noSuggestionsForAccountSwitching() {
        for (entry in listOf("switch_account","start_up")) {
            val c = config(tasks + ConfiguredTask(entry))
            val multi = HistoryKey.of(project,c,id)!!
            val old = previous().copy(fingerprint = multi.fingerprint)
            assertFalse(multi.allows(old, CatchUpRequest(id,"x",setOf("b")),5))
            val active = ConfigurationResolver.resolve(project, c).activeConfiguration!!
            assertNull(multi.offer(mapOf(id.value to old),active,5))
        }
    }

    @Test fun taskClockRejectsBadSamplesAndUsesRollingMedian() {
        val running = RunPresentation("x", id, listOf("a","b","c"), 1, activeIndex=0, activeSinceNs=100,
            typicalMs=listOf(15_000, 5_000, 30_000))
        assertEquals(RemainingTime(48_000,false), running.remaining(2_000_000_100))
        assertEquals(RemainingTime(36_000,true),running.remaining(20_000_000_100))
        assertNull(running.ended().remaining(10))
        assertEquals(listOf(3900L),running.afterTask(0,true,false,3_900_000_100L).observedMs)
        assertNull(running.afterTask(0,true,true,5000).observedMs.single())
        assertNull(running.afterTask(0,false,false,5000).observedMs.single())
        val prior=previous().copy(durations=mapOf("a" to listOf(1L, 10L, 20L, 30L, 40L, 50L, 99_999L)))
        val snapshot = RoundSnapshot(key,prior,null,5)
        assertEquals(30L,snapshot.typical(plan().tasks)[1])
        val latest=snapshot.finish(plan(),"x",state(ExecutionResult.CompletedWithFailures(start)))
        assertEquals(listOf(10L,20L,30L,40L,50L,99_999L,1000L),latest.durations["a"])
    }

    @Test fun coldStartWaitsForEnoughDataBeforeEstimating() {
        val now=RunPresentation("x",id,listOf("a","b","c"),0,activeIndex=2,activeSinceNs=5,
            typicalMs=listOf(null,null,null))
        assertNull(now.remaining(100L))
        assertNull(now.copy(observedMs=listOf(1000L,null)).remaining(100L))
        assertEquals(RemainingTime(3000,true),now.copy(observedMs=listOf(2000L,4000L)).remaining(100L))
    }

    @Test fun fileSurvivesRestartAndDoesNotStoreInputs() = runBlocking {
        val file = File(folder.root,"book")
        val secret = "do-not-store-this"
        val cfg = config().copy(globalOptionValues=mapOf("login" to OptionValue.Inputs(mapOf("pin" to secret),setOf("pin"))))
        val memory=RunInsights(file,this)
        assertTrue(memory.load().isEmpty())
        val row = previous().copy(fingerprint=HistoryKey.of(project,cfg,id)!!.fingerprint)
        memory.save(id,row)
        assertFalse(file.readText().contains(secret))
        assertEquals(row,RunInsights(file,this).load()[id.value])
        file.writeText("incomplete file")
        assertTrue(RunInsights(file,this).load().isEmpty())
    }

    @Test fun normalRunThenCatchUpAndStaleConfirmationAcrossTheLauncher() = runBlocking {
        val memory=RunInsights(File(folder.root,"recent"),this)
        val runs=mutableListOf<Pair<String,RunPlan>>()
        val runner = object: RunnerPort {
            override val state=MutableStateFlow(RunnerState())
            override val events = emptyFlow<RunnerEventEnvelope>()
            override suspend fun start(plan: RunPlan, executionId: String): RunnerCommandResult {
                runs += executionId to plan
                state.value=RunnerState(phase=RunnerPhase.Running)
                return RunnerCommandResult.Accepted
            }
            override suspend fun stop() = RunnerCommandResult.Accepted
        }
        val token=ConfirmToken("test")
        val launcher=RunLauncher(
            FakeProjectRepository(ProjectState.Ready(project, emptyList())), InMemoryUserConfigurationStore(config()),
            runner,listOf(RunPrecheck { ctx ->
                if (ctx.plan.prepareGameBeforeStart && token !in ctx.acknowledged)
                    Verdict.NeedsConfirmation(token,uiTextOf(R.string.msg_fail_default)) else Verdict.Pass
            }),emptyList(),{ RunMode.BACKGROUND },this,DiscardingRunJournal,{"ok"},memory,
        )
        assertEquals(RunLaunchResult.Started,launcher.launch(RunTrigger.Manual))
        runner.state.value=state(ExecutionResult.CompletedWithFailures(start),round=runs.first().first)
        val previous=withTimeout(5000){memory.book.first { it[id.value]?.pending?.size==3 }[id.value]!!}
        val active=ConfigurationResolver.resolve(project,config()).activeConfiguration!!
        val offer=key.offer(memory.book.value,active,today())!!
        assertEquals(previous.round,offer.round)
        val intent=offer.request(setOf("b","d"))
        assertTrue(launcher.launch(RunTrigger.Manual,configurationId=id,catchUp=intent) is RunLaunchResult.NeedsConfirmation)
        assertEquals(1,runs.size)
        assertEquals(RunLaunchResult.Started,launcher.launch(RunTrigger.Manual,setOf(token),id,catchUp=intent))
        assertEquals(listOf("b","d"),runs.last().second.tasks.map { it.instanceId })
        runner.state.value=state(ExecutionResult.Completed(listOf(TaskResult("daily",true),TaskResult("daily",true))),round=runs.last().first)
        val remaining=withTimeout(5000){memory.book.first { it[id.value]?.pending?.size==1 }[id.value]!!}
        assertEquals(setOf("c"),remaining.pending.keys)
        assertTrue(launcher.launch(RunTrigger.Manual,setOf(token),id,catchUp=intent) is RunLaunchResult.Rejected)
        assertEquals(2,runs.size)
    }
}
