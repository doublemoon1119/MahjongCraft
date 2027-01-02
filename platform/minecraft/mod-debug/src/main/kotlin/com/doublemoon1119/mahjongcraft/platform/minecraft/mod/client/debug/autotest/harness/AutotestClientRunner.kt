package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.vanilla.applyGuiSize
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.vanilla.setMenuBackgroundBlur
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.loader.ClientEvents
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest.AutotestCheck
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest.AutotestClientEvidence
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest.AutotestPendingWaits
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest.AutotestPlayEvidence
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest.AutotestReport
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest.AutotestReportIdentity
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest.AutotestReportRetention
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest.AutotestReportShard
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest.AutotestRunEvidence
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest.AutotestSelection
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest.AutotestSoundRecord
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest.AutotestStatus
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest.AutotestStepResult
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest.AutotestTickMode
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest.AutotestTiming
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest.autotestReportMarkdown
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.time.DebugRealTimeClock
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.loader.OptionalModCalls
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.logging.mahjongCraftLogger
import com.doublemoon1119.mahjongcraft.platform.minecraft.server.game.debug.support.DebugRandomness
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import net.minecraft.client.CloudStatus
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.screens.AccessibilityOnboardingScreen
import net.minecraft.client.gui.screens.TitleScreen
import net.minecraft.client.tutorial.TutorialSteps
import net.minecraft.server.MinecraftServer
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.Executor
import java.util.concurrent.atomic.AtomicLongArray
import kotlin.time.Duration

/**
 * 用戶端自動測試的執行者：遊戲到主選單後依序執行各步驟，寫出報告並關閉遊戲。
 *
 * - 報告寫在遊戲資料夾的 `autotest/<開始時間>/`，包含 `report.md`、`report.json` 與截圖。
 * - `autotest/latest.txt` 記錄最近一次的資料夾名稱，只供人查看；總報告依這一輪的紀錄（[AutotestRunEvidence]）找報告。
 * - 只保留最近幾次的報告（[AutotestReportRetention]），更舊的在開始時刪掉。
 * - 遊戲在測試途中被關閉時，仍寫出報告，未完成的步驟記為中止。
 *
 * @property selection 要執行的步驟。
 * @property steps 全部步驟，依執行順序。第一個步驟建立並進入測試世界，一律執行。
 * @property shard 只執行其中一份時的分法。執行全部選到的步驟時為 null。
 */
internal class AutotestClientRunner(
    private val selection: AutotestSelection,
    private val steps: List<AutotestStep>,
    private val shard: AutotestShard? = AutotestShard.current,
) {
    /** 分份執行時這一份的步驟，見 [shardPart]。沒有分份時為 null。 */
    private val part: Set<String>? = shard?.let(::shardPart)

    /** 記錄自動測試進度的 logger。 */
    private val logger = mahjongCraftLogger(AutotestClientRunner::class)

    /** 是否已經開始。 */
    private var started = false

    /** 已完成的步驟結果。 */
    private val results = mutableListOf<AutotestStepResult>()

    /** 正在執行的步驟，沒有時為 null。 */
    @Volatile
    private var running: String? = null

    /** 正在執行的步驟的環境，沒有時為 null；遊戲在步驟途中關閉時以它記下已有的檢查與牌譜。 */
    @Volatile
    private var runningContext: AutotestContext? = null

    /** `play` 產生的證據；沒有時為 null。 */
    @Volatile
    private var playEvidence: AutotestPlayEvidence? = null

    /** 報告是否已經寫出。 */
    @Volatile
    private var reported = false

    /** 開始時間。 */
    private val startedAt = DebugRealTimeClock.localNow()

    /** 開始時的單調時間。 */
    private val startMark = DebugRealTimeClock.elapsed.markNow()

    /** 報告所在的資料夾。 */
    private lateinit var outputDirectory: Path

    /** 這一輪的紀錄。啟動時沒有收到清單的路徑（例如從 IDE 執行）時為 null。 */
    private val evidence = AutotestRunEvidence.open(target = target(), phase = PHASE, clock = DebugRealTimeClock.utc)

    /** 之前的步驟已經回報過的、因為出錯而停用的整合。啟動時就停用的由第一個步驟回報。 */
    private var disabledIntegrations: Set<String> = emptySet()

    /** 這一段的等待紀錄。沒有這一輪的紀錄時只保存在記憶體。 */
    private val pendingWaits = evidence?.pendingWaits()
        ?: AutotestPendingWaits.inMemory(phase = PHASE, clock = DebugRealTimeClock.utc)

    /**
     * 掛上用戶端事件。
     *
     * - 遊戲第一次到主選單、而且啟動時的資源載入已經結束時，開始執行。
     * - 第一次啟動的無障礙設定引導會被略過。
     * - 開始計算世界繪製的幀數與用戶端的刻數，見 [AutotestRenderFrames] 與 [AutotestClientTicks]。
     * - 記下遊戲已啟動（[AutotestRunEvidence.launched]）。
     *
     * @param events 登記用戶端事件用的事件來源。
     */
    fun register(events: ClientEvents) {
        evidence?.launched()
        AutotestRenderFrames.register(events)
        AutotestClientTicks.register(events)
        events.onClientTickEnd { client ->
            // Gradle 的自動測試啟動前已寫好選項，不會出現無障礙設定引導；不經過 Gradle 啟動時（例如從 IDE 執行）執行目錄
            // 第一次啟動仍會顯示，略過它並記下已完成，之後直接到主選單。
            if (!started && client.screen is AccessibilityOnboardingScreen && client.overlay == null) {
                client.options.onboardAccessibility = false
                client.options.save()
                client.setScreen(TitleScreen())
            }
            if (!started && client.screen is TitleScreen && client.overlay == null) {
                started = true
                start(client)
            }
        }
    }

    /**
     * 準備報告資料夾並在用戶端主執行緒上執行全部步驟。
     *
     * @param client 目前客戶端。
     */
    private fun start(client: Minecraft) {
        applyDisplayOptions(client)
        val root = client.gameDirectory.toPath().resolve("autotest")
        outputDirectory = root.resolve(startedAt.format(AutotestReportRetention.FOLDER_FORMAT)).toAbsolutePath().normalize()
        Files.createDirectories(outputDirectory)
        Files.writeString(root.resolve("latest.txt"), outputDirectory.fileName.toString())
        evidence?.running(outputDirectory)
        pendingWaits.start()
        val keep = AutotestReportRetention.keepCount(System.getProperty(AutotestReportRetention.KEEP_PROPERTY))
        val pruned = AutotestReportRetention.prune(root, keep)
        if (pruned.isNotEmpty()) logger.info("Autotest kept the latest {} reports and removed {} older ones", keep, pruned.size)
        Runtime.getRuntime().addShutdownHook(Thread({ writeReport(aborted = true) }, "MahjongCraft autotest report"))
        logger.info("Autotest started; report folder {}", outputDirectory)
        if (shard != null) logger.info("Autotest runs shard {}/{}: {}", shard.index, shard.count, part)
        CoroutineScope(SupervisorJob() + (client as Executor).asCoroutineDispatcher()).launch {
            unknownSelection()?.let(::record)
            var abortReason: String? = null
            steps.forEachIndexed { index, step ->
                val selected = index == 0 || (part?.contains(step.id) ?: selection.includes(step.id))
                when {
                    !selected -> record(skipped(step.id))
                    abortReason != null -> record(notRunAfterAbort(step.id, abortReason))
                    else -> abortReason = runStep(client, step)
                }
            }
            writeReport(aborted = false)
            logger.info("Autotest finished; closing the game")
            client.stop()
        }
    }

    /**
     * 選到的步驟中這一份要執行的步驟。
     *
     * - 選到的步驟需要的步驟沒有選到時也一起分配。
     * - 第一個步驟每一份都執行，所以不參加分配。
     *
     * @param shard 分法。
     * @return 這一份的步驟的識別碼。
     */
    private fun shardPart(shard: AutotestShard): Set<String> {
        val candidates = steps.drop(1).map { AutotestShard.Step(it.id, it.requires, AutotestStepDurations.seconds(it.id, tickMode())) }
        return shard.select(AutotestShard.withRequired(candidates, selection::includes)).toSet() + steps.first().id
    }

    /**
     * 列出了不存在的步驟時的失敗結果，例如拼錯名稱。不檢查的話，測試只會執行進入世界就回報通過。
     *
     * @return 失敗結果。列出的步驟都存在時為 null。
     */
    private fun unknownSelection(): AutotestStepResult? {
        val known = steps.map(AutotestStep::id)
        val unknown = selection.unknownStepIds(known).ifEmpty { return null }
        logger.error("Autotest steps {} do not exist; known steps are {}", unknown, known)
        return AutotestStepResult(
            id = SELECTION_STEP_ID,
            status = AutotestStatus.FAILED,
            durationMillis = 0,
            checks = listOf(AutotestCheck("All selected steps exist", passed = false, detail = "Unknown: ${unknown.joinToString()}; known: ${known.joinToString()}")),
            screenshots = emptyList(),
            sounds = emptyList(),
            error = null,
            timings = emptyList(),
            replays = emptyList(),
        )
    }

    /**
     * 固定影響截圖的畫面設定。
     *
     * - 固定視野、介面縮放，並關掉視角搖晃、雲與新手教學提示。
     * - 關掉畫面背景的模糊：沒有顯示卡的機器每一幀都要花很多時間畫它。`screens` 步驟會打開，確認模糊時的畫面。
     * - 設定存在自動測試獨立的執行目錄，不影響平常的開發執行。
     *
     * @param client 目前客戶端。
     */
    private fun applyDisplayOptions(client: Minecraft) {
        val options = client.options
        options.fov().set(FOV)
        options.guiScale().set(GUI_SCALE)
        options.bobView().set(false)
        options.cloudStatus().set(CloudStatus.OFF)
        setMenuBackgroundBlur(client, enabled = false)
        options.tutorialStep = TutorialSteps.NONE
        client.tutorial.setStep(TutorialSteps.NONE)
        options.save()
        // 從啟動器執行時視窗可能很小，各步驟的截圖與操作都以一般大小的視窗為準。
        if (client.window.screenWidth < MINIMUM_WINDOW_WIDTH || client.window.screenHeight < MINIMUM_WINDOW_HEIGHT) client.window.setWindowed(WINDOW_WIDTH, WINDOW_HEIGHT)
        client.applyGuiSize()
    }

    /**
     * 執行一個步驟並記錄結果。步驟拋出的例外記為失敗，不中斷之後的步驟。
     *
     * @param client 目前客戶端。
     * @param step 要執行的步驟。
     * @return 步驟要求停止之後所有步驟的原因（[AutotestContext.abortRun]）；沒有要求時為 null。
     */
    private suspend fun runStep(client: Minecraft, step: AutotestStep): String? {
        logger.info("Autotest step {} started", step.id)
        // 每一步的牌局與情境都固定，而且不受前面執行過哪些步驟影響。
        DebugRandomness.fix("autotest/${step.id}")
        val context = AutotestContext(client, outputDirectory, step.id, pendingWaits, step.stepTable)
        begin(step.id, context)
        val mark = DebugRealTimeClock.elapsed.markNow()
        AutotestRuntime.drainSounds()
        val stepJob = currentCoroutineContext().job
        var settled = false
        val error = try {
            runWithTickLease(client, step, context)
            settled = true
            null
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Throwable) {
            settled = true
            failure
        } finally {
            // 已排入的截圖寫出一律等完並登記，被取消的步驟也是，報告才列得出已寫好的截圖，影像也都會關閉。
            withContext(NonCancellable) { context.finishScreenshotWrites() }
            // 被取消時沒有結果（包括等截圖寫完時才取消）：記為中止，保留這一步已記下的內容，之後照樣傳出取消。
            if (!settled || !stepJob.isActive) {
                settled = false
                record(abortedStep(step.id, context, durationMillis = mark.elapsedNow().inWholeMilliseconds), finishesStep = true)
            }
        }
        stepJob.ensureActive()
        if (context.screenshotPhases.get(AutotestContext.SCREENSHOT_PHASES.lastIndex) > 0) {
            context.timings += AutotestTiming(
                name = AutotestContext.SCREENSHOT_TIMING,
                values = AutotestContext.SCREENSHOT_PHASES.mapIndexed { index, name -> name to context.screenshotPhases.get(index) }.toMap(),
            )
        }
        val passed = error == null && context.checks.all(AutotestCheck::passed)
        val result = AutotestStepResult(
            id = step.id,
            status = if (passed) AutotestStatus.PASSED else AutotestStatus.FAILED,
            durationMillis = mark.elapsedNow().inWholeMilliseconds,
            checks = context.checks.toList(),
            screenshots = context.screenshots.toList(),
            sounds = AutotestRuntime.drainSounds().map { AutotestSoundRecord(it.soundId, it.at.inWholeMilliseconds) },
            error = error?.stackTraceToString(),
            timings = context.timings.toList(),
            replays = context.replays.toList(),
        )
        context.playEvidence?.let { playEvidence = it }
        record(result, finishesStep = true)
        logger.info("Autotest step {} {}", step.id, if (passed) "passed" else "failed")
        context.abortReason?.let { logger.error("Autotest step {} stopped the remaining steps: {}", step.id, it) }
        return context.abortReason
    }

    /**
     * 執行步驟；加速的一輪中由執行器取得刻速租約的步驟在租約下執行，見 [AutotestStepTickLease.RUNNER]。
     *
     * - 閘門在下列任一情況關上：任何一場對局正在自動推進、在線玩家正在倒數決策時間而且倒數不能加速
     *   （見 [hasOnlinePlayerCountdown]）；
     *   租約一發布就開始，不等加速刻。
     * - 這一步期間所有對局的 AI 決策都不限等待：AI 等待上限以伺服器刻排程，閘門在刻結束才更新，加速時可能少算一刻。原速的一輪保留
     *   正式的上限。
     * - 兩邊實際完成的加速刻數記為 `tickLease` 計時，整步都在基準間隔進行的步驟看得出來。
     * - 閘門每個條件成立的刻結束次數記為 `gateClosed` 計時，看得出這一步因哪個條件以原速進行。
     * - 沒有開著的整合伺服器時以原速執行。
     * - 結束時（含失敗與取消）步驟留下的觀察暫停一律放行、逾時擋住一律關掉，並各記為一項失敗的檢查，見 [checkWorldReleased] 與
     *   [AutotestContext.checkDecisionTimeoutsReleased]。
     *
     * @param client 目前客戶端。
     * @param step 要執行的步驟。
     * @param context 步驟的環境。
     */
    private suspend fun runWithTickLease(client: Minecraft, step: AutotestStep, context: AutotestContext) {
        try {
            runLeased(client, step, context)
        } finally {
            withContext(NonCancellable) {
                context.checkWorldReleased()
                context.checkDecisionTimeoutsReleased()
                val disabled = OptionalModCalls.disabledIntegrations()
                context.checkIntegrations(disabled - disabledIntegrations)
                disabledIntegrations = disabled
            }
        }
    }

    /**
     * 執行步驟，加速的一輪中依 [AutotestStepTickLease] 取得租約，見 [runWithTickLease]。
     *
     * @param client 目前客戶端。
     * @param step 要執行的步驟。
     * @param context 步驟的環境。
     */
    private suspend fun runLeased(client: Minecraft, step: AutotestStep, context: AutotestContext) {
        if (step.tickLease != AutotestStepTickLease.RUNNER) {
            step.run(context)
            return
        }
        context.withStepTickLease(client.singleplayerServer) { step.run(context) }
    }

    /**
     * 記下開始執行的步驟與它的環境。與 [writeReport] 用同一把鎖，報告看到的步驟與環境一定屬於同一個步驟。
     *
     * @param id 步驟識別碼。
     * @param context 步驟的環境。
     */
    @Synchronized
    private fun begin(id: String, context: AutotestContext) {
        running = id
        runningContext = context
    }

    /**
     * 記下一個步驟的結果。與 [writeReport] 用同一把鎖，遊戲關閉時寫出的報告不會看到記下一半的狀態。
     *
     * @param result 步驟的結果。
     * @param finishesStep 結果屬於正在執行的步驟時為 true，同時清掉正在執行的步驟。
     */
    @Synchronized
    private fun record(result: AutotestStepResult, finishesStep: Boolean = false) {
        results += result
        if (finishesStep) {
            running = null
            runningContext = null
        }
    }

    /**
     * 寫出報告，只寫一次。兩個報告檔都寫好之後才記下這一段已完成（[AutotestRunEvidence.finished]）。
     * 寫出前先停止等待紀錄的背景寫出並寫出最後的內容，途中關閉時留下當時還在進行的等待。
     *
     * @param aborted 是否因遊戲在測試途中關閉而寫出。
     */
    @Synchronized
    private fun writeReport(aborted: Boolean) {
        if (reported || !::outputDirectory.isInitialized) return
        reported = true
        pendingWaits.stop()
        val active = running
        val stepResults = results.toList() + listOfNotNull(active?.let { abortedStep(it, runningContext, durationMillis = 0) }) +
            steps.drop(results.size + if (active != null) 1 else 0).map { skipped(it.id) }
        val status = when {
            aborted -> AutotestStatus.ABORTED
            stepResults.any { it.status == AutotestStatus.FAILED } -> AutotestStatus.FAILED
            else -> AutotestStatus.PASSED
        }
        val report = AutotestReport(
            target = target(),
            runId = evidence?.runId,
            identity = evidence?.let { run ->
                AutotestReportIdentity(
                    schema = AutotestReportIdentity.SCHEMA,
                    runId = run.runId,
                    target = target(),
                    revision = run.manifest.revision,
                    worktree = run.manifest.worktree,
                    scenario = SCENARIO,
                    scenarioVersion = SCENARIO_VERSION,
                    phase = PHASE,
                    tickMode = tickMode(),
                    handoffId = null,
                )
            },
            evidence = null,
            client = AutotestClientEvidence(schema = AutotestClientEvidence.SCHEMA, play = playEvidence),
            shard = shard?.let {
                AutotestReportShard(index = it.index, count = it.count, preparationStepIds = (listOf(steps.first().id) + steps.flatMap(AutotestStep::requires)).distinct())
            },
            startedAt = startedAt.toString(),
            durationMillis = startMark.elapsedNow().inWholeMilliseconds,
            status = status,
            notes = emptyList(),
            steps = stepResults,
        )
        AutotestRunEvidence.writeAtomically(outputDirectory.resolve("report.json"), JSON.encodeToString(AutotestReport.serializer(), report))
        AutotestRunEvidence.writeAtomically(outputDirectory.resolve("report.md"), autotestReportMarkdown(report))
        evidence?.finished(outputDirectory)
    }

    internal companion object {
        /** 列出不存在的步驟時，報告中記錄失敗的那一項的識別碼。 */
        const val SELECTION_STEP_ID = "selection"

        /** 開發執行以這個系統屬性傳入測試的目標。 */
        const val TARGET_PROPERTY = "mahjongcraft.autotest.target"

        /** 這一段在一輪紀錄中的名稱。 */
        const val PHASE = "client"

        /**
         * 測試的目標。
         *
         * @return 系統屬性 [TARGET_PROPERTY] 的值，沒有時為 `unknown`。
         */
        fun target(): String = System.getProperty(TARGET_PROPERTY) ?: "unknown"

        /** 開發執行以這個系統屬性要求加速的一輪。 */
        const val ACCELERATE_PROPERTY = "mahjongcraft.autotest.accelerate"

        /** 執行器管理的刻速租約在步驟計時中的名稱。 */
        const val TICK_LEASE_TIMING = "tickLease"

        /** 閘門各條件成立的刻結束次數在步驟計時中的名稱。 */
        const val GATE_TIMING = "gateClosed"

        /** 閘門的條件，依序為自動推進、在線倒數；也是 [GATE_TIMING] 的欄位名稱。 */
        val GATE_CONDITIONS = listOf("advancing", "onlineCountdown")

        /** 用戶端自動測試的情境名稱，記在報告的執行身分。 */
        const val SCENARIO = "client-steps"

        /** 用戶端自動測試的情境版本。步驟或固定開局的內容改變時遞增，並同步改報告比對的 `AutotestClientComparison.SCENARIO_VERSION`。 */
        const val SCENARIO_VERSION = 3

        /**
         * 以執行器的刻速租約執行 [block]，條件與計時見 [runWithTickLease]。原速的一輪或沒有開著的整合伺服器時直接執行。
         * 給在步驟內只讓一部分在租約下執行的步驟使用，例如其中有存檔離開再進入的案例。
         *
         * @param server 整合伺服器。沒有時為 null。
         * @param block 要執行的工作。
         * @return [block] 執行完，而且刻速已確認回到原速時為 true。為 false 時失敗已記錄，呼叫端不應接著存檔或離開世界。
         */
        internal suspend fun AutotestContext.withStepTickLease(server: MinecraftServer?, block: suspend () -> Unit): Boolean {
            if (tickMode() != AutotestTickMode.ACCELERATED || server == null) {
                block()
                return true
            }
            val world = AutotestWorldServices.services(server)
            return AutotestWorldServices.debug(server).aiDecisionTimeouts.overrideAll(Duration.INFINITE).use {
                // 每個條件成立的刻結束次數，依序為自動推進、在線倒數；在伺服器執行緒寫入。
                val closedBy = AtomicLongArray(GATE_CONDITIONS.size)
                val gateClosed = {
                    val conditions = listOf(world.advanceManager.isAnyAdvancing(), hasOnlinePlayerCountdown(server, world))
                    conditions.forEachIndexed { index, held -> if (held) closedBy.incrementAndGet(index) }
                    conditions.any { it }
                }
                val ran = withTickLease(server, gateClosed = gateClosed, awaitFastTick = false) { block() }
                ran?.second?.let { lease ->
                    timings += AutotestTiming(TICK_LEASE_TIMING, mapOf("serverCompleted" to lease.serverCompleted, "clientCompleted" to lease.clientCompleted))
                }
                timings += AutotestTiming(GATE_TIMING, GATE_CONDITIONS.mapIndexed { index, name -> name to closedBy.get(index) }.toMap())
                ran != null
            }
        }

        /**
         * 這一輪要求的刻模式。
         *
         * @return 系統屬性 [ACCELERATE_PROPERTY] 為 `true` 時為 [AutotestTickMode.ACCELERATED]，否則為 [AutotestTickMode.NORMAL]。
         */
        fun tickMode(): AutotestTickMode = if (System.getProperty(ACCELERATE_PROPERTY) == "true") AutotestTickMode.ACCELERATED else AutotestTickMode.NORMAL

        /** 截圖時的視野角度。 */
        const val FOV = 70

        /** 視窗的寬度小於這個值時放大。 */
        const val MINIMUM_WINDOW_WIDTH = 1280

        /** 視窗的高度小於這個值時放大。 */
        const val MINIMUM_WINDOW_HEIGHT = 960

        /** 放大後的視窗寬度。 */
        const val WINDOW_WIDTH = 1920

        /** 放大後的視窗高度。 */
        const val WINDOW_HEIGHT = 1080

        /** 截圖時的介面縮放。 */
        const val GUI_SCALE = 2

        /** 報告的 JSON 格式。 */
        val JSON = Json { prettyPrint = true }

        /**
         * 沒有執行的步驟。
         *
         * @param id 步驟識別碼。
         * @return 略過的結果。
         */
        fun skipped(id: String) = AutotestStepResult(id, AutotestStatus.SKIPPED, 0, emptyList(), emptyList(), emptyList(), null, emptyList(), emptyList())

        /**
         * 被取消或遊戲關閉時正在執行的步驟，保留這一步已經記下的檢查、截圖、量測與牌譜。
         *
         * 遊戲關閉時報告在步驟仍在執行的執行緒之外寫出；記下的清單是同步的清單，複製時取它們的鎖。
         *
         * @param id 步驟識別碼。
         * @param context 步驟的環境；沒有時為 null。
         * @param durationMillis 步驟已經執行的時間。
         * @return 中止的結果。
         */
        fun abortedStep(id: String, context: AutotestContext?, durationMillis: Long) = AutotestStepResult(
            id = id,
            status = AutotestStatus.ABORTED,
            durationMillis = durationMillis,
            checks = context.snapshot { checks },
            screenshots = context.snapshot { screenshots },
            sounds = emptyList(),
            error = null,
            timings = context.snapshot { timings },
            replays = context.snapshot { replays },
        )

        /**
         * 複製步驟環境中記下的一份清單。
         *
         * @param T 清單的元素。
         * @param list 讀出清單。
         * @return 複製的清單；沒有環境時為空。
         */
        private fun <T> AutotestContext?.snapshot(list: AutotestContext.() -> List<T>): List<T> = this?.list()?.let { values -> synchronized(values) { values.toList() } }.orEmpty()

        /**
         * 前面的步驟要求停止之後選到的步驟：記為失敗，不執行。
         *
         * @param id 步驟識別碼。
         * @param reason 停止的原因。
         * @return 失敗的結果。
         */
        fun notRunAfterAbort(id: String, reason: String) = AutotestStepResult(
            id = id,
            status = AutotestStatus.FAILED,
            durationMillis = 0,
            checks = listOf(AutotestCheck("An earlier step left the run usable", passed = false, detail = reason)),
            screenshots = emptyList(),
            sounds = emptyList(),
            error = null,
            timings = emptyList(),
            replays = emptyList(),
        )
    }
}
