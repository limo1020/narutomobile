package com.aliothmoon.maafw.runner

import com.aliothmoon.maafw.i18n.isResource
import com.aliothmoon.maafw.domain.RemoteBackend
import com.aliothmoon.maafw.privileged.RemoteAccessFailure
import com.aliothmoon.maafw.privileged.ServiceConnectResult
import com.aliothmoon.maafw.ITextInputSink
import com.aliothmoon.maafw.MaaDispatchers
import com.aliothmoon.maafw.R
import com.aliothmoon.maafw.constant.AppPaths
import com.aliothmoon.maafw.domain.ControllerDefinition
import com.aliothmoon.maafw.domain.ResourceDefinition
import com.aliothmoon.maafw.domain.RunConfigurationId
import com.aliothmoon.maafw.domain.RunMode
import com.aliothmoon.maafw.i18n.uiTextOf
import com.aliothmoon.maafw.privileged.FakePrivilegedService
import com.aliothmoon.maafw.privileged.FakePrivilegedServicePort
import com.aliothmoon.maafw.privileged.PrivilegedServiceState
import com.aliothmoon.maafw.project.PiInstaller
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.unmockkObject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class MaaFrameworkRunnerPortTest {

    @get:Rule
    val temp = TemporaryFolder()

    private val dispatcher = StandardTestDispatcher()

    // 同 bindRunnerCallback：JVM 单测构造不了 AIDL Stub，只拿接口本身验注册
    private val textInputSink = mockk<ITextInputSink>()

    @Before
    fun setUp() {
        mockkObject(MaaDispatchers)
        every { MaaDispatchers.IO } returns dispatcher
        every { MaaDispatchers.Default } returns dispatcher
        mockkObject(AppPaths)
        val root = temp.newFolder("external")
        every { AppPaths.ROOT } returns root
        every { AppPaths.LOG_DIR } returns File(root, "log").apply { mkdirs() }
    }

    @After
    fun tearDown() {
        unmockkObject(MaaDispatchers)
        unmockkObject(AppPaths)
    }

    private fun plan() = RunPlan(
        projectName = "demo",
        projectVersion = "1",
        controller = ControllerDefinition(),
        resource = ResourceDefinition("官服", listOf("./base")),
        runConfigurationId = RunConfigurationId("c1"),
        tasks = listOf(RuntimeTask("启动游戏", "Start", emptyList())),
    )

    private fun twoTaskPlan() = plan().copy(
        tasks = listOf(
            RuntimeTask("启动游戏", "Start", emptyList(), label = "启动"),
            RuntimeTask("领取奖励", "Reward", emptyList(), label = "领奖"),
        ),
    )

    private fun TestScope.recordCallbacks(
        runner: MaaFrameworkRunnerPort,
    ): Pair<MutableList<MaaFrameworkRunnerPort.ExecutionCallback>, MutableList<RunnerEventEnvelope>> {
        val callbacks = mutableListOf<MaaFrameworkRunnerPort.ExecutionCallback>()
        val events = mutableListOf<RunnerEventEnvelope>()
        runner.bindRunnerCallback = { _, callback -> callbacks += callback }
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            runner.events.collect { events += it }
        }
        return callbacks to events
    }

    private fun port(
        scope: TestScope,
        service: FakePrivilegedService = FakePrivilegedService(),
        servicePort: FakePrivilegedServicePort = FakePrivilegedServicePort(service),
        saveOnError: () -> Boolean = { true },
        resolutionPreset: () -> ResolutionPreset = { ResolutionPresets.builtIn.first() },
        debugMode: () -> Boolean = { false },
        previewFrameRate: () -> Int = { 30 },
        recoverAfterFailure: () -> Boolean = { true },
        taskTimeoutMinutes: () -> Int = { 30 },
    ): Pair<MaaFrameworkRunnerPort, FakePrivilegedServicePort> {
        val installer = mockk<PiInstaller>()
        every { installer.installedDir() } returns temp.newFolder("pi")
        val runner = MaaFrameworkRunnerPort(
            installer = installer,
            apkPath = "/apk",
            nativeLibraryDir = "/lib",
            runMode = { RunMode.BACKGROUND },
            resolutionPreset = resolutionPreset,
            previewFrameRate = previewFrameRate,
            recoverAfterFailure = recoverAfterFailure,
            taskTimeoutMinutes = taskTimeoutMinutes,
            debugMode = debugMode,
            saveOnError = saveOnError,
            scope = scope.backgroundScope,
            servicePort = servicePort,
            textInputSink = { textInputSink },
        )
        // JVM 单测构造不了 AIDL Stub；本文件只测 phase，不测回调转发
        runner.bindRunnerCallback = { _, _ -> }
        return runner to servicePort
    }

    @Test
    fun `selected frame rate is read when starting and applied before creating the display`() = runTest(dispatcher) {
        var selectedRate = 30
        val service = FakePrivilegedService()
        val (runner, _) = port(this, service, previewFrameRate = { selectedRate })
        selectedRate = 120

        assertEquals(RunnerCommandResult.Accepted, runner.start(plan(), "fps"))
        advanceUntilIdle()

        assertEquals(120, service.requestedPreviewFrameRate)
        assertEquals(120, service.previewFrameRateAtDisplayStart)
    }

    @Test
    fun `stop during prepare is retried after start returns`() = runTest(dispatcher) {
        val service = FakePrivilegedService()
        val hold = CompletableDeferred<Unit>()
        val servicePort = FakePrivilegedServicePort(service).apply { holdUseService = hold }
        val (runner, _) = port(this, service, servicePort)

        val started = async { runner.start(plan(), "e1") }
        advanceUntilIdle()
        assertEquals(RunnerPhase.Preparing, runner.state.value.phase)

        assertEquals(RunnerCommandResult.Accepted, runner.stop())
        assertEquals(RunnerPhase.Stopping, runner.state.value.phase)

        hold.complete(Unit)
        advanceUntilIdle()

        assertEquals(RunnerCommandResult.Accepted, started.await())
        assertEquals(RunnerPhase.Stopping, runner.state.value.phase)
        assertEquals(2, service.stopRunCount)
    }

    @Test
    fun `saveOnError is read per run and pushed to the service`() = runTest(dispatcher) {
        val service = FakePrivilegedService()
        val (runner, _) = port(this, service, saveOnError = { false })

        assertEquals(RunnerCommandResult.Accepted, runner.start(plan(), "e1"))
        advanceUntilIdle()

        assertFalse(service.saveOnError)
    }

    /** dpi 跟着预设走，不再是写死的常量 */
    @Test
    fun `background run builds the virtual display from the selected preset`() = runTest(dispatcher) {
        val service = FakePrivilegedService()
        val preset = ResolutionPresets.builtIn[1]
        val (runner, _) = port(this, service, resolutionPreset = { preset })

        assertEquals(RunnerCommandResult.Accepted, runner.start(plan(), "e1"))
        advanceUntilIdle()

        assertEquals(Triple(1920, 1080, 280), service.lastVirtualDisplayResolution)
    }

    /** 对齐 MaaPiCli：先 resource.path，再 controller.attach_resource_path */
    @Test
    fun `controller attach resource paths are loaded after resource paths`() = runTest(dispatcher) {
        val service = FakePrivilegedService()
        val (runner, _) = port(this, service)
        val attached = plan().copy(
            controller = ControllerDefinition(attachResourcePaths = listOf("resource_adb")),
        )

        assertEquals(RunnerCommandResult.Accepted, runner.start(attached, "e1"))
        advanceUntilIdle()

        val payload = runPlanWireJson.decodeFromString(RunPlanPayload.serializer(), service.lastRunPlanJson!!)
        val piRoot = File(temp.root, "pi")
        assertEquals(
            listOf(File(piRoot, "./base").absolutePath, File(piRoot, "resource_adb").absolutePath),
            payload.resourcePaths,
        )
    }

    /** 特权进程可能在两轮之间重启过，sink 要每轮都注册，不能只在绑定时注册一次 */
    @Test
    fun `text input sink is registered on every run`() = runTest(dispatcher) {
        val service = FakePrivilegedService()
        val (runner, _) = port(this, service)

        assertEquals(RunnerCommandResult.Accepted, runner.start(plan(), "e1"))
        advanceUntilIdle()

        assertTrue(service.textInputSink === textInputSink)
    }

    @Test
    fun `start rejection during Stopping returns to Idle`() = runTest(dispatcher) {
        val service = FakePrivilegedService()
        val hold = CompletableDeferred<Unit>()
        val servicePort = FakePrivilegedServicePort(service).apply { holdUseService = hold }
        val (runner, _) = port(this, service, servicePort)

        val started = async { runner.start(plan(), "e1") }
        advanceUntilIdle()
        assertEquals(RunnerPhase.Preparing, runner.state.value.phase)

        assertEquals(RunnerCommandResult.Accepted, runner.stop())
        service.startRunResult = false
        hold.complete(Unit)
        advanceUntilIdle()

        assertTrue(started.await() is RunnerCommandResult.Rejected)
        assertEquals(RunnerPhase.Idle, runner.state.value.phase)
        assertTrue(runner.state.value.latestResult is ExecutionResult.Cancelled)
    }

    /** 以前是 IllegalStateException 的英文 message 原样进触发日志 */
    @Test
    fun `a backend that is not ready rejects with a localized reason`() = runTest(dispatcher) {
        val servicePort = FakePrivilegedServicePort().apply {
            connectResult = ServiceConnectResult.NotReady(RemoteBackend.SHIZUKU, RemoteAccessFailure.UNAVAILABLE)
        }
        val (runner, _) = port(this, servicePort = servicePort)

        val rejected = runner.start(plan(), "e1") as RunnerCommandResult.Rejected

        assertTrue(rejected.reason.isResource(R.string.msg_backend_not_running))
        assertEquals(RunnerPhase.Idle, runner.state.value.phase)
    }

    @Test
    fun `cancellation during prepare rethrows and returns to Idle`() = runTest(dispatcher) {
        val hold = CompletableDeferred<Unit>()
        val servicePort = FakePrivilegedServicePort().apply { holdUseService = hold }
        val (runner, _) = port(this, servicePort = servicePort)

        val started = async { runner.start(plan(), "e1") }
        advanceUntilIdle()
        assertEquals(RunnerPhase.Preparing, runner.state.value.phase)

        started.cancel()
        advanceUntilIdle()

        try {
            started.await()
            error("expected CancellationException")
        } catch (_: CancellationException) {
        }
        assertEquals(RunnerPhase.Idle, runner.state.value.phase)
        assertTrue(runner.state.value.latestResult is ExecutionResult.Failed)
    }

    @Test
    fun `events carry the task that was current when they arrived`() = runTest(dispatcher) {
        val (runner, _) = port(this)
        val (callbacks, events) = recordCallbacks(runner)

        runner.start(twoTaskPlan(), "e1")
        val callback = callbacks.single()
        callback.onTaskStarted("启动游戏", 0, 2)
        callback.onEvent("Tasker.Task.Failed", """{"entry":"Start"}""")
        callback.onTaskStarted("领取奖励", 1, 2)

        val failed = events.single { (it.event as? RunnerEvent.Callback)?.message == "Tasker.Task.Failed" }
        assertEquals("e1", failed.executionId)
        assertEquals("启动", failed.taskLabel)
        assertEquals("领取奖励", runner.state.value.activeExecution?.currentTaskName)
    }

    @Test
    fun `a task cut short by stop is marked cancelled on its finish marker`() = runTest(dispatcher) {
        val (runner, _) = port(this)
        val (callbacks, events) = recordCallbacks(runner)

        runner.start(twoTaskPlan(), "e1")
        val callback = callbacks.single()
        callback.onTaskStarted("启动游戏", 0, 2)
        callback.onTaskFinished("启动游戏", false, "Failed", true)

        val finished = events.single { it.event is RunnerEvent.TaskFinished }.event
        assertEquals(RunnerEvent.TaskFinished(0, success = false, cancelled = true), finished)
    }

    @Test
    fun `the terminal marker is emitted before state turns idle`() = runTest(dispatcher) {
        val (runner, _) = port(this)
        val (callbacks, events) = recordCallbacks(runner)
        var phaseAtMarker: RunnerPhase? = null
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            runner.events.collect {
                if (it.event is RunnerEvent.ExecutionFinished) phaseAtMarker = runner.state.value.phase
            }
        }

        runner.start(plan(), "e1")
        callbacks.single().onFinished(RunOutcome.COMPLETED, null)

        assertEquals(RunnerPhase.Running, phaseAtMarker)
        assertEquals(RunnerPhase.Idle, runner.state.value.phase)
        assertEquals(listOf("e1"), events.filter { it.event is RunnerEvent.ExecutionFinished }.map { it.executionId })
    }

    /** 测试用的 APK 路径读不到描述，名字退到 agent[n] */
    @Test
    fun `an agent launch failure names the agent and points at debug mode`() = runTest(dispatcher) {
        val (runner, _) = port(this)
        val (callbacks, _) = recordCallbacks(runner)

        runner.start(plan(), "e1")
        callbacks.single().onFinished(RunOutcome.AGENT_LAUNCH_FAILED, "1")

        assertEquals(
            uiTextOf(R.string.msg_fail_debug_hint, uiTextOf(R.string.msg_fail_agent_launch, "agent[1]")),
            (runner.state.value.latestResult as ExecutionResult.Failed).reason,
        )
    }

    @Test
    fun `an agent launch failure drops the hint once debug mode is on`() = runTest(dispatcher) {
        var debug = false
        val (runner, _) = port(this, debugMode = { debug })
        val (callbacks, _) = recordCallbacks(runner)

        runner.start(plan(), "e1")
        debug = true
        callbacks.single().onFinished(RunOutcome.AGENT_LAUNCH_FAILED, "")

        assertEquals(
            uiTextOf(R.string.msg_fail_agent_launch_any),
            (runner.state.value.latestResult as ExecutionResult.Failed).reason,
        )
    }

    @Test
    fun `a callback from the previous run cannot touch the next one`() = runTest(dispatcher) {
        val (runner, _) = port(this)
        val (callbacks, events) = recordCallbacks(runner)

        runner.start(plan(), "e1")
        val stale = callbacks.single()
        stale.onFinished(RunOutcome.COMPLETED, null)
        runner.start(plan(), "e2")

        stale.onEvent("Tasker.Task.Failed", """{"entry":"Start"}""")
        stale.onTaskFinished("启动游戏", false, "late", false)
        stale.onFinished(RunOutcome.FAILED, "late")

        val active = runner.state.value.activeExecution
        assertEquals("e2", active?.executionId)
        assertEquals(emptyList<TaskResult>(), active?.taskResults)
        assertEquals(RunnerPhase.Running, runner.state.value.phase)
        assertEquals("e1", events.last().executionId)
        assertEquals(1, events.count { it.event is RunnerEvent.ExecutionFinished })
    }

    @Test
    fun `an aborted run still emits its terminal marker`() = runTest(dispatcher) {
        val servicePort = FakePrivilegedServicePort()
        val (runner, _) = port(this, servicePort = servicePort)
        val (_, events) = recordCallbacks(runner)

        runner.start(plan(), "e1")
        servicePort.emit(PrivilegedServiceState.Died)
        repeat(4) { testScheduler.runCurrent() }

        assertEquals(RunnerPhase.Idle, runner.state.value.phase)
        assertEquals(listOf("e1"), events.filter { it.event is RunnerEvent.ExecutionFinished }.map { it.executionId })
    }

    private fun resumablePlan() = twoTaskPlan().copy(
        tasks = twoTaskPlan().tasks.mapIndexed { index, task -> task.copy(instanceId = "task-" + index) },
    )

    @Test
    fun `cancelled task keeps its exact restart instance`() = runTest(dispatcher) {
        val (runner, _) = port(this)
        val (callbacks, _) = recordCallbacks(runner)
        val plan = resumablePlan()
        runner.start(plan, "resume")
        val callback = callbacks.single()
        callback.onTaskStarted("领取奖励", 1, 2)
        callback.onTaskFinished("领取奖励", false, null, true)
        callback.onFinished(RunOutcome.CANCELLED, null)
        assertEquals(plan.resumePointAt(1), runner.state.value.resumePoint)
        assertEquals(RunnerPhase.Idle, runner.state.value.phase)
    }

    @Test
    fun `cancellation between tasks resumes the next unfinished task`() = runTest(dispatcher) {
        val (runner, _) = port(this)
        val (callbacks, _) = recordCallbacks(runner)
        val plan = resumablePlan()
        runner.start(plan, "boundary")
        val callback = callbacks.single()
        callback.onTaskStarted("启动游戏", 0, 2)
        callback.onTaskFinished("启动游戏", true, null, false)
        callback.onFinished(RunOutcome.CANCELLED, null)
        assertEquals(plan.resumePointAt(1), runner.state.value.resumePoint)
    }

    @Test
    fun `completed run clears the restart point`() = runTest(dispatcher) {
        val (runner, _) = port(this)
        val (callbacks, _) = recordCallbacks(runner)
        runner.start(resumablePlan(), "complete")
        val callback = callbacks.single()
        callback.onTaskStarted("领取奖励", 1, 2)
        callback.onTaskFinished("领取奖励", true, null, false)
        callback.onFinished(RunOutcome.COMPLETED, null)
        assertEquals(null, runner.state.value.resumePoint)
    }

    @Test
    fun `late callback cannot replace the new run restart point`() = runTest(dispatcher) {
        val (runner, _) = port(this)
        val (callbacks, _) = recordCallbacks(runner)
        val plan = resumablePlan()
        runner.start(plan, "old")
        callbacks[0].onTaskStarted("启动游戏", 0, 2)
        callbacks[0].onFinished(RunOutcome.CANCELLED, null)
        runner.start(plan, "new")
        callbacks[1].onTaskStarted("领取奖励", 1, 2)
        callbacks[0].onTaskStarted("启动游戏", 0, 2)
        assertEquals(plan.resumePointAt(1), runner.state.value.resumePoint)
    }


    @Test
    fun `failure policy is frozen in the binder payload for each run`() = runTest(dispatcher) {
        var automatic = false
        val service = FakePrivilegedService()
        val (runner, _) = port(this, service, recoverAfterFailure = { automatic })
        val (callbacks, _) = recordCallbacks(runner)
        runner.start(plan(), "manual-policy")
        advanceUntilIdle()
        assertFalse(runPlanWireJson.decodeFromString<RunPlanPayload>(service.lastRunPlanJson!!).recoverAfterFailure)
        callbacks.single().onFinished(RunOutcome.COMPLETED, null)
        automatic = true
        runner.start(plan(), "auto-policy")
        advanceUntilIdle()
        assertTrue(runPlanWireJson.decodeFromString<RunPlanPayload>(service.lastRunPlanJson!!).recoverAfterFailure)
    }

    @Test
    fun `recovery logs preserve the failed task and hide native cleanup completions`() = runTest(dispatcher) {
        val (runner, _) = port(this)
        val (callbacks, events) = recordCallbacks(runner)
        runner.start(resumablePlan(), "recovery-logs")
        val callback = callbacks.single()
        callback.onTaskStarted("领取奖励", 1, 2)
        callback.onEvent("Tasker.Task.Starting", """{"entry":"Reward","runner_managed":true}""")
        callback.onEvent("Tasker.Task.Succeeded", """{"entry":"Reward","runner_managed":true}""")
        callback.onTaskFinished("领取奖励", false, "invalid(0)", false)
        callback.onEvent("Tasker.Task.Starting", """{"entry":"back_main_screen_and_stop","runner_managed":true,"internal_recovery":true}""")
        callback.onEvent("Tasker.Task.Succeeded", """{"entry":"man_recovery_verify_home","runner_managed":true,"internal_recovery":true}""")
        callback.onEvent("Node.Action.Starting", """{"focus":{"Node.Action.Starting":"已确认回到主页，继续后续任务"}}""")
        val composer = RunLogComposer()
        val rows = events.mapIndexedNotNull { index, envelope -> composer.compose(
            envelope.event, index.toLong(), index * 1000L, RunLogContext(currentTaskName = envelope.taskLabel),
        ) }
        assertEquals(1, rows.count { it.kind == RunLogKind.Error })
        assertEquals(0, rows.count { it.kind == RunLogKind.Success })
        assertEquals(RunLogKind.Focus, rows.last().kind)
        // The original native callback still reaches telemetry, including its diagnostic fields.
        assertTrue(events.any { (it.event as? RunnerEvent.Callback)?.details?.contains("internal_recovery") == true })
    }

    @Test
    fun `manual stop callback produces a stopped sentence`() = runTest(dispatcher) {
        val (runner, _) = port(this)
        val (callbacks, events) = recordCallbacks(runner)
        runner.start(resumablePlan(), "stop-logs")
        callbacks.single().onTaskStarted("启动游戏", 0, 2)
        callbacks.single().onTaskFinished("启动游戏", false, "stopped", true)
        val finalCallback = events.mapNotNull { it.event as? RunnerEvent.Callback }.last()
        assertEquals("Tasker.Task.Cancelled", finalCallback.message)
    }

    @Test
    fun `every task receives the frozen timeout setting`() = runTest(dispatcher) {
        val service = FakePrivilegedService()
        val (runner, _) = port(this, service, taskTimeoutMinutes = { 60 })
        recordCallbacks(runner)
        runner.start(resumablePlan(), "timeout-policy")
        advanceUntilIdle()
        val payload = runPlanWireJson.decodeFromString<RunPlanPayload>(service.lastRunPlanJson!!)
        assertEquals(60, payload.taskTimeoutMinutes)
        assertEquals(2, payload.tasks.size)
    }

    @Test
    fun `partial start home preparation crosses the process boundary without becoming a user task`() = runTest(dispatcher) {
        val service = FakePrivilegedService()
        val (runner, _) = port(this, service)
        recordCallbacks(runner)
        runner.start(resumablePlan().copy(
            prepareGameBeforeStart = true,
            startPreparation = RuntimeTask("火影启动", "start_up", emptyList()),
        ), "selected-start")
        advanceUntilIdle()
        val payload = runPlanWireJson.decodeFromString<RunPlanPayload>(service.lastRunPlanJson!!)
        assertTrue(payload.prepareGameBeforeStart)
        assertEquals("start_up", payload.startPreparation?.entry)
        assertEquals(2, payload.tasks.size)
        assertFalse(payload.tasks.any { it.entry == "start_up" })
    }


    @Test
    fun rejectedStopRestoresControlsAndAllowsRetry() = runTest(dispatcher) {
        val service = object : FakePrivilegedService() {
            var acceptStop = false
            override fun stopRun() = acceptStop
        }
        val (runner, _) = port(this, service)
        assertEquals(RunnerCommandResult.Accepted, runner.start(plan(), "retry"))
        assertTrue(runner.stop() is RunnerCommandResult.Rejected)
        assertEquals(RunnerPhase.Running, runner.state.value.phase)
        service.acceptStop = true
        assertEquals(RunnerCommandResult.Accepted, runner.stop())
        assertEquals(RunnerPhase.Stopping, runner.state.value.phase)
    }

    @Test
    fun lowPowerTargetReachesTheDisplayBeforeCreation() = runTest(dispatcher) {
        val service = FakePrivilegedService()
        val (runner, _) = port(this, service, previewFrameRate = { 20 })
        assertEquals(RunnerCommandResult.Accepted, runner.start(plan(), "eco"))
        assertEquals(20, service.previewFrameRateAtDisplayStart)
    }
}
