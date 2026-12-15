package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.scenario

import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RuleDecisionTiming
import com.doublemoon1119.mahjongcraft.flow.common.game.service.GamePresentationPublisher
import com.doublemoon1119.mahjongcraft.flow.common.time.MonotonicClock
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.GameRepository
import com.doublemoon1119.mahjongcraft.flow.server.game.service.GameDecisionAvailabilityService
import com.doublemoon1119.mahjongcraft.flow.server.game.usecase.BeginRuleDecisionUseCase
import com.doublemoon1119.mahjongcraft.flow.server.membership.repository.PlayerMembershipRepository
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateStore
import com.doublemoon1119.mahjongcraft.logic.component.ComponentRegistry
import com.doublemoon1119.mahjongcraft.logic.module.MahjongModuleRegistry
import com.doublemoon1119.mahjongcraft.logic.table.TurnPhase
import com.doublemoon1119.mahjongcraft.platform.minecraft.environment.MinecraftEnvironment
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.logging.mahjongCraftLogger
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.GameEventExclusions
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.PresentationBatchResult
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.TablePresentationBusyTracker
import com.doublemoon1119.mahjongcraft.platform.minecraft.room.GameConfigPresentationRegistry
import com.doublemoon1119.mahjongcraft.platform.minecraft.server.game.debug.scenario.DebugGameScenario
import com.doublemoon1119.mahjongcraft.platform.minecraft.server.game.debug.scenario.DebugGameScenarioContext
import com.doublemoon1119.mahjongcraft.platform.minecraft.server.game.debug.scenario.DebugGameScenarioLoadResult
import com.doublemoon1119.mahjongcraft.platform.minecraft.server.game.debug.scenario.DebugGameScenarioPresentation
import com.doublemoon1119.mahjongcraft.platform.minecraft.server.game.debug.scenario.DebugGameScenarioResult
import com.doublemoon1119.mahjongcraft.platform.minecraft.server.game.debug.scenario.continueAutomaticControls
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.uuid.Uuid

/**
 * 驗證、一次替換並同步只在開發環境使用的權威對局情境。
 *
 * - 嘗試在牌桌上載入情境，原本的場次就不再產生進度、統計、事件掛勾與歷史紀錄，不論載入成功或失敗，和其他經過
 *   `DebugPlayerTableScope` 的 debug 指令相同。換上的情境場次也一樣。
 * - 牌桌正在播演出，或對局在換局途中時，等到可以換上情境再載入，等待有上限。
 * - 以完整開局呈現的情境（[DebugGameScenarioPresentation.InitialRound]）與正式開局相同：發牌呈現後開啟局首的規則選擇，例如
 *   台灣麻將的補花。
 * - 情境換上的是新的一場：被換掉的那一場以未完成結束、留下的資源由一般的移除對局清除排出，新的場次沒有開場事實、
 *   不寫入歷史。換上、清除排入與提交整批桌面呈現在同一次場地寫入持有內完成，產生的呈現都排在整批之後；
 *   指令等整批呈現結束才回覆，結果不成功時提示重新載入。
 * - 載入情境是測試的佈置，不經遊戲推進的准許：世界暫停時也會換上；換上之後的推進照常等到准許。
 * - 使用限制：牌桌空閒時載入。載入後的呈現期間同場地有其他呈現（例如玩家選牌、未經場地寫入的刷新）時，
 *   桌面可能不一致，重新載入情境即可。
 *
 * @property minecraftEnvironment 判斷是否允許使用開發情境。
 * @property registry 查詢可載入的情境。
 * @property validator 驗證情境產生的權威狀態。
 * @property membershipRepository 查詢玩家所在的牌桌。
 * @property gameRepository 原子更新目前對局。
 * @property busyTracker 查詢牌桌呈現是否仍在執行，壓力重播期間也以它讓牌桌保持忙碌。
 * @property presentationSynchronizer 提交情境的整批桌面呈現。
 * @property decisionAvailabilityService 更新可操作狀態與計時。
 * @property exclusions 成就與事件掛勾共用的 debug 場次排除名單。
 * @property stateStore 持有場地寫入並停止情境場次的歷史記錄。
 * @property moduleRegistry 取得情境載入後使用的規則模組。
 * @property gameConfigPresentationRegistry 依情境載入後的規則整理流程設定，例如規則選擇時間。
 * @property beginRuleDecisionUseCase 完整開局情境呈現後開啟局首的規則選擇。
 * @property componentRegistry 交給情境初始化規則組件。
 * @property clock 計算等牌桌可以換上的期限，以遊戲時間計，世界暫停時不前進。
 * @property presentationPublisher 換上之後清除被換掉的那一場留下的資源，和一般的移除對局相同。
 */
class DebugGameScenarioLoader(
    private val minecraftEnvironment: MinecraftEnvironment,
    private val registry: DebugGameScenarioRegistry,
    private val validator: DebugGameScenarioValidator,
    private val membershipRepository: PlayerMembershipRepository,
    private val gameRepository: GameRepository,
    private val busyTracker: TablePresentationBusyTracker,
    private val presentationSynchronizer: DebugGameScenarioPresenter,
    private val decisionAvailabilityService: GameDecisionAvailabilityService,
    private val exclusions: GameEventExclusions,
    private val stateStore: AuthoritativeStateStore,
    private val moduleRegistry: MahjongModuleRegistry,
    private val gameConfigPresentationRegistry: GameConfigPresentationRegistry,
    private val beginRuleDecisionUseCase: BeginRuleDecisionUseCase,
    private val componentRegistry: ComponentRegistry,
    private val clock: MonotonicClock,
    private val presentationPublisher: GamePresentationPublisher,
) {
    /** 情境載入失敗的專用 logger。 */
    private val logger = mahjongCraftLogger(DebugGameScenarioLoader::class)

    /** 每張牌桌已採用的情境換上次數（不含壓力重播的重複），本次伺服器 session 有效。 */
    private val adoptedLoads = MutableStateFlow<Map<Uuid, Long>>(emptyMap())

    /**
     * 牌桌已採用的情境換上次數，例如恢復載入用來判斷中途是否有另一筆載入先換上。
     *
     * @param tableId 牌桌。
     * @return 次數；還沒有換上過時為 0。
     */
    internal fun loadSerial(tableId: Uuid): Long = adoptedLoads.value[tableId] ?: 0L

    /**
     * 載入情境，要求牌桌的對局仍是 [expected] 的那一場，而且沒有另一筆載入先換上。供恢復載入使用，見 [DebugScenarioRecovery]。
     *
     * - 換上之前那一場已結束時不寫入，回報 [ExpectedLoadResult.Ended]，由呼叫端等回房後重開。
     * - 牌桌換成別場、另一筆載入先換上、呼叫者不在這一場時拒絕。
     * - 到了 [deadline] 還沒換上就不寫入；換上的交易內同樣檢查。換上被採用之後的呈現與局首選擇照一般載入完成。
     *
     * @param playerId 發起的玩家。
     * @param scenarioId 情境識別碼。
     * @param tableId 牌桌。
     * @param expected 要換掉的場次與受理時的換上次數。
     * @param deadline 期限，以 [clock] 的時間表示。
     * @return 載入結果。
     */
    internal suspend fun loadExpecting(
        playerId: Uuid,
        scenarioId: String,
        tableId: Uuid,
        expected: ExpectedLoad,
        deadline: Duration,
    ): ExpectedLoadResult {
        if (!minecraftEnvironment.isDevelopment) return ExpectedLoadResult.Rejected("Not a development environment")
        val scenario = registry.get(scenarioId) ?: return ExpectedLoadResult.Rejected("Unknown scenario: $scenarioId")
        val attempt = try {
            replaceWhenReady(tableId, playerId, scenario, stressHold = null, deadline = deadline, expected = expected)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            logger.warn("Debug scenario {} could not be loaded at table {}", scenarioId, tableId, error)
            val reason = error.message ?: "Scenario validation failed"
            // 換上次數在採用時、提交呈現之前就已記下：變了代表情境已換上，之後的步驟才失敗。
            if (loadSerial(tableId) != expected.loadSerial) return ExpectedLoadResult.Loaded(DebugGameScenarioLoadResult.Rejected(reason))
            return ExpectedLoadResult.Rejected(reason)
        }
        return when (attempt) {
            is ReplaceAttempt.Replaced -> ExpectedLoadResult.Loaded(presentLoaded(tableId, scenarioId, attempt.replacement, presentationCount = 1, stressHold = null))
            ReplaceAttempt.Ended -> ExpectedLoadResult.Ended
            ReplaceAttempt.Expired -> ExpectedLoadResult.Rejected("The table did not become ready within $READY_TIMEOUT")
            is ReplaceAttempt.Superseded -> ExpectedLoadResult.Rejected(attempt.reason)
        }
    }

    /**
     * 將情境套用到玩家目前所在的進行中遊戲。
     *
     * @param playerId 發起指令的玩家識別碼。
     * @param scenarioId 已登記的開發情境識別碼。
     * @return 載入成功或拒絕原因。呈現失敗時權威替換可能已完成，不會回復原局面。
     */
    suspend fun load(playerId: Uuid, scenarioId: String): DebugGameScenarioLoadResult = loadAndRepeatPresentation(playerId, scenarioId, presentationCount = 1)

    /**
     * 載入情境並連續重建正式桌面呈現，以重現生命週期問題。
     *
     * - 次數大於一時，從第一次載入的寫入到最後一次重建結束為止，牌桌對其他人一直算忙碌：計時暫停，伺服器不推進對局
     *   （例如替莊家摸牌或 AI 出牌），玩家也不能操作，每一次重建都從同一個開局開始。重建結束後牌桌照常進行，再開局首的規則選擇。
     *   次數為一時與 [load] 相同。
     * - 忙碌標記在第一次載入的場地寫入持有內、提交整批呈現之前取得，與載入之間沒有空檔。
     * - 仍可能被其他寫入打斷，例如所有真人離線超過時限而中止對局，或管理指令改寫對局。下一次重建前發現時，依改變的部分拒絕；
     *   其他時候依整批呈現或局首選擇的結果拒絕。
     *
     * @param playerId 發起指令的玩家識別碼。
     * @param scenarioId 已登記的開發情境識別碼。
     * @param presentationCount 重建呈現的次數，必須為正數。
     * @return 載入成功或拒絕原因。失敗不保證權威狀態尚未變更。
     * @throws IllegalArgumentException 次數不是正數時拋出。
     */
    suspend fun stress(playerId: Uuid, scenarioId: String, presentationCount: Int): DebugGameScenarioLoadResult {
        require(presentationCount > 0) { "Presentation count must be positive" }
        return loadAndRepeatPresentation(playerId, scenarioId, presentationCount)
    }

    /**
     * 為自動測試載入情境，呈現完成後讓牌桌保持忙碌、對局停在載入的局面，直到 [hold] 結束。
     *
     * - 與 [load] 相同的替換與呈現，但不設等待上限：等牌桌可以換上時每一輪檢查 [hold]，已結束就不再等。
     * - 只接受符合 [shape] 的局面（見 [heldFixture]）、沒有換局途中也不是完整開局呈現的情境。不符合時拒絕，不排除場次也不寫入。
     * - 換上的局面中，發起的玩家不在強制自動操作中，也沒有啟用的自動操作，所以只有發起的玩家自己的操作會推進局面。
     * - 寫入對局的那一次更新內，情境建立並驗證之後才預留換上，見 [DebugScenarioFixtureHold.tryReserve]；
     *   預留之後才排除原本的場次並寫入。忙碌標記在同一次場地寫入內、提交整批呈現之前取得。
     * - 任何拒絕或例外都結束 [hold]；呈現沒有提交或沒有完成時也是。
     * - 指定 [expectedMatchId] 時，換上的那一次更新內牌桌的對局不是這一場就拒絕，不預留也不寫入。
     *
     * @param playerId 發起的玩家。
     * @param scenarioId 情境識別碼。
     * @param hold 這次載入使用的持有，只用一次。
     * @param shape 要求的局面種類。
     * @param expectedMatchId 只換掉這一場。null 時換掉牌桌上的任何一場。
     * @return 換上的局面，或拒絕原因。
     */
    @Suppress("SuspendFunSwallowedCancellation") // 取消先由前一個 catch 結束持有再往外丟，取消沒有被吞掉。
    internal suspend fun loadHeld(
        playerId: Uuid,
        scenarioId: String,
        hold: DebugScenarioFixtureHold,
        shape: DebugHeldScenarioShape,
        expectedMatchId: Uuid? = null,
    ): DebugHeldScenarioOutcome {
        var reserved = false
        val outcome = try {
            loadHeldOrReject(playerId = playerId, scenarioId = scenarioId, hold = hold, shape = shape, expectedMatchId = expectedMatchId) { reserved = true }
        } catch (cancelled: CancellationException) {
            hold.close()
            throw cancelled
        } catch (error: Exception) {
            logger.warn("Debug scenario {} could not be loaded and held", scenarioId, error)
            DebugHeldScenarioOutcome.Rejected(error.message ?: "Scenario loading failed", committed = reserved)
        }
        if (outcome is DebugHeldScenarioOutcome.Rejected) hold.close()
        return outcome
    }

    /**
     * [loadHeld] 的流程，拒絕與例外由呼叫端結束持有。
     *
     * @param playerId 發起的玩家。
     * @param scenarioId 情境識別碼。
     * @param hold 這次載入使用的持有。
     * @param shape 要求的局面種類。
     * @param expectedMatchId 只換掉這一場。null 時換掉牌桌上的任何一場。
     * @param onReserved 預留成功時呼叫。
     * @return 換上的局面，或拒絕原因。
     */
    private suspend fun loadHeldOrReject(
        playerId: Uuid,
        scenarioId: String,
        hold: DebugScenarioFixtureHold,
        shape: DebugHeldScenarioShape,
        expectedMatchId: Uuid?,
        onReserved: () -> Unit,
    ): DebugHeldScenarioOutcome {
        if (!minecraftEnvironment.isDevelopment) return DebugHeldScenarioOutcome.Rejected("Not a development environment", committed = false)
        val scenario = registry.get(scenarioId) ?: return DebugHeldScenarioOutcome.Rejected("Unknown scenario: $scenarioId", committed = false)
        val tableId = membershipRepository.getVenueId(playerId)
            ?: return DebugHeldScenarioOutcome.Rejected("Player is not in a Mahjong game", committed = false)
        val replacement = replaceHeldWhenReady(
            tableId = tableId,
            playerId = playerId,
            scenario = scenario,
            hold = hold,
            shape = shape,
            expectedMatchId = expectedMatchId,
            onReserved = onReserved,
        )
            ?: return DebugHeldScenarioOutcome.Rejected("The fixture hold was closed before the scenario was loaded", committed = false)
        val game = replacement.replacement.result.game
        rejectionOf(replacement.replacement.admission, timeout = null)?.let { reason -> return DebugHeldScenarioOutcome.Rejected(reason, committed = true) }
        decisionAvailabilityService.reconcile(tableId)
        return DebugHeldScenarioOutcome.Held(
            tableId = tableId,
            loadGeneration = replacement.loadGeneration,
            matchId = game.matchId,
            openingGeneration = game.openingGeneration,
            roundSerial = game.tableState.roundSerial,
            wait = replacement.fixture.wait,
            handTileIds = replacement.fixture.handTileIds,
        )
    }

    /**
     * [loadHeld] 等牌桌可以換上時換上情境，見 [replaceWhenReady]。
     *
     * @param tableId 牌桌。
     * @param playerId 發起的玩家。
     * @param scenario 情境。
     * @param hold 這次載入使用的持有。
     * @param shape 要求的局面種類。
     * @param expectedMatchId 只換掉這一場。牌桌是別場時丟出，不預留也不寫入。null 時換掉任何一場。
     * @param onReserved 預留成功時呼叫。
     * @return 採用的情境結果、呈現提交與局面。持有在換上之前已結束時為 null。
     */
    @Suppress("SuspendFunSwallowedCancellation") // 例外（包括取消）只在放開持有之後原樣往外丟，取消沒有被吞掉。
    private suspend fun replaceHeldWhenReady(
        tableId: Uuid,
        playerId: Uuid,
        scenario: DebugGameScenario,
        hold: DebugScenarioFixtureHold,
        shape: DebugHeldScenarioShape,
        expectedMatchId: Uuid?,
        onReserved: () -> Unit,
    ): HeldReplacement? {
        while (true) {
            while (busyTracker.isBusy(tableId)) {
                if (hold.isClosed) return null
                delay(PRESENTATION_POLL_INTERVAL)
            }
            if (hold.isClosed) return null
            var closedAtCutoff = false
            var reserved = false
            val replacement = stateStore.writeVenue(tableId) { proof ->
                try {
                    var adopted: Game? = null
                    var replaced: Uuid? = null
                    val loaded = try {
                        gameRepository.updateGame(
                            gameId = tableId,
                            afterReleased = { game, _ ->
                                adopted = game
                                clearReplaced(tableId, replaced)
                            },
                            held = proof,
                        ) { currentGame ->
                            requireNotNull(currentGame) { "The table does not have a running game" }
                            require(!currentGame.isMatchOver) { "The game has already ended" }
                            require(expectedMatchId == null || currentGame.matchId == expectedMatchId) { "The table holds another match ${currentGame.matchId}" }
                            if (currentGame.pendingTransition != null || busyTracker.isBusyFor(tableId, currentGame.matchId)) return@updateGame currentGame to null
                            val result = scenario.buildReplacement(
                                context = DebugGameScenarioContext(currentGame, playerId, componentRegistry),
                                validator = validator,
                                configure = { it.withRuleFlowConfig().withoutAutomationFor(playerId) },
                            )
                            val fixture = result.heldFixture(playerId, shape)
                            if (!hold.tryReserve(result.game.matchId)) {
                                closedAtCutoff = true
                                return@updateGame currentGame to null
                            }
                            reserved = true
                            onReserved()
                            excludeSwap(currentGame, result)
                            replaced = currentGame.matchId
                            result.game to (result to fixture)
                        }
                    } finally {
                        adopted?.let { recordLoad(tableId) }
                    }
                    loaded?.let { (result, fixture) ->
                        val matchId = checkNotNull(adopted) { "The scenario replacement was not adopted" }.matchId
                        // 場地寫入持有內讀，權威狀態不會在這之間重新載入。
                        val loadGeneration = stateStore.published.value.loadGeneration
                        hold.adopt(busyTracker.beginPending(tableId, matchId, HELD_FIXTURE_OPERATION))
                        val admitted = admit(result, adopted)
                        if (admitted.admission is DebugGameScenarioAdmission.Admitted) hold.finishHandoff() else hold.fail()
                        HeldReplacement(admitted, fixture, loadGeneration)
                    }
                } catch (error: Throwable) {
                    if (reserved) hold.fail()
                    throw error
                }
            }
            if (replacement != null) return replacement
            if (closedAtCutoff) return null
            delay(PRESENTATION_POLL_INTERVAL)
        }
    }

    /**
     * 共用一般載入與壓力重建的驗證、權威狀態替換及同步流程。
     *
     * @param playerId 發起指令的玩家識別碼。
     * @param scenarioId 已登記的情境識別碼。
     * @param presentationCount 要重建的呈現次數。
     * @return 載入成功或拒絕原因。換上時排除原本的場次，之後失敗也不回復；已提交的狀態不因後續失敗回復。
     *   場地在某次呈現前已換成別的場次或開局時拒絕，不再做之後的呈現與局前選擇；呈現後場地已不是這一局，或局首選擇開窗失敗時拒絕，
     *   不做之後的同步，見 [openRoundStartDecision]。
     */
    private suspend fun loadAndRepeatPresentation(
        playerId: Uuid,
        scenarioId: String,
        presentationCount: Int,
    ): DebugGameScenarioLoadResult {
        if (!minecraftEnvironment.isDevelopment) return DebugGameScenarioLoadResult.Rejected("Not a development environment")
        val scenario = registry.get(scenarioId) ?: return DebugGameScenarioLoadResult.Rejected("Unknown scenario: $scenarioId")
        val tableId = membershipRepository.getVenueId(playerId)
            ?: return DebugGameScenarioLoadResult.Rejected("Player is not in a Mahjong game")
        val stressHold = if (presentationCount > 1) StressHold(tableId) else null
        try {
            return presentAndOpen(tableId, playerId, scenarioId, scenario, presentationCount, stressHold)
        } finally {
            stressHold?.release()
        }
    }

    /**
     * 換上情境、依次數重建呈現，最後開局首的規則選擇並交接計時。
     *
     * @param tableId 牌桌識別碼。
     * @param playerId 發起指令的玩家識別碼。
     * @param scenarioId 情境識別碼。
     * @param scenario 要載入的情境。
     * @param presentationCount 要重建的呈現次數。
     * @param stressHold 壓力重播的忙碌標記，單次載入為 null。最後一次重建結束後在這裡釋放，例外時由呼叫端釋放。
     * @return 載入成功或拒絕原因，見 [loadAndRepeatPresentation]。
     */
    private suspend fun presentAndOpen(
        tableId: Uuid,
        playerId: Uuid,
        scenarioId: String,
        scenario: DebugGameScenario,
        presentationCount: Int,
        stressHold: StressHold?,
    ): DebugGameScenarioLoadResult {
        val attempt = try {
            replaceWhenReady(tableId, playerId, scenario, stressHold, deadline = clock.now() + READY_TIMEOUT)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            logger.warn("Debug scenario {} could not be loaded at table {}", scenarioId, tableId, error)
            return DebugGameScenarioLoadResult.Rejected(error.message ?: "Scenario validation failed")
        }
        val replacement = when (attempt) {
            is ReplaceAttempt.Replaced -> attempt.replacement
            ReplaceAttempt.Expired -> return DebugGameScenarioLoadResult.Rejected("The table did not become ready within $READY_TIMEOUT")
            // 一般載入不指定場次，換上前對局已結束時在交易內丟出，不會走到這兩種。
            ReplaceAttempt.Ended, is ReplaceAttempt.Superseded -> error("A load without an expected match ended with $attempt")
        }
        return presentLoaded(tableId, scenarioId, replacement, presentationCount, stressHold)
    }

    /**
     * 換上之後依次數重建呈現，最後開局首的規則選擇並交接計時。
     *
     * @param tableId 牌桌識別碼。
     * @param scenarioId 情境識別碼。
     * @param loaded 已採用的換上。
     * @param presentationCount 要重建的呈現次數。
     * @param stressHold 壓力重播的忙碌標記，單次載入為 null。最後一次重建結束後在這裡釋放，例外時由呼叫端釋放。
     * @return 載入成功或拒絕原因，見 [loadAndRepeatPresentation]。
     */
    private suspend fun presentLoaded(
        tableId: Uuid,
        scenarioId: String,
        loaded: ScenarioReplacement,
        presentationCount: Int,
        stressHold: StressHold?,
    ): DebugGameScenarioLoadResult {
        var replacement = loaded
        try {
            try {
                for (iteration in 0 until presentationCount) {
                    if (iteration > 0) {
                        if (!awaitPresentationAvailable(tableId, stressHold?.lease)) return DebugGameScenarioLoadResult.Rejected(PRESENTATION_BUSY)
                        replacement = when (val next = presentAgain(tableId, replacement, stressHold)) {
                            is PresentAgainOutcome.Presented -> next.replacement
                            is PresentAgainOutcome.Changed -> return DebugGameScenarioLoadResult.Rejected(
                                reason = "The game moved on before the scenario was presented again; changed: ${next.changedParts.joinToString()}",
                            )
                        }
                    }
                    rejectionOf(replacement.admission)?.let { reason -> return DebugGameScenarioLoadResult.Rejected(reason) }
                }
                if (stressHold != null && !awaitPresentationAvailable(tableId, stressHold.lease)) return DebugGameScenarioLoadResult.Rejected(PRESENTATION_BUSY)
            } finally {
                stressHold?.release()
            }
            if (replacement.result.presentation is DebugGameScenarioPresentation.InitialRound) {
                val rejection = openRoundStartDecision(
                    loaded = replacement.result.game,
                    currentGame = { gameRepository.getGame(tableId) },
                    begin = { basis -> beginRuleDecisionUseCase(tableId, RuleDecisionTiming.ROUND_START, expectedBasis = basis) },
                )
                if (rejection != null) return DebugGameScenarioLoadResult.Rejected(rejection)
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            logger.warn("Debug scenario {} could not be presented at table {}", scenarioId, tableId, error)
            return DebugGameScenarioLoadResult.Rejected(error.message ?: "Scenario presentation failed")
        }
        decisionAvailabilityService.reconcile(tableId)
        return DebugGameScenarioLoadResult.Success(scenarioId, presentationCount)
    }

    /**
     * 等牌桌可以換上情境時換上，並在同一次場地寫入持有內提交整批桌面呈現。
     *
     * - 條件：牌桌沒有在播演出，對局也不在換局途中。
     * - 對局會在等待期間繼續進行，所以在同一次權威更新內重新確認條件再換上，不成立時繼續等。
     * - 到了 [deadline] 就不再等，換上的交易內同樣檢查，過期時不寫入。
     * - 指定 [expected] 時，換上前那一場已結束回報 [ReplaceAttempt.Ended]；牌桌換成別場、另一筆載入先換上或呼叫者不在這一場時回報
     *   [ReplaceAttempt.Superseded]，都不寫入。
     *
     * @param tableId 牌桌識別碼。
     * @param playerId 發起指令的玩家識別碼。
     * @param scenario 要載入的情境。
     * @param stressHold 壓力重播的忙碌標記，在換上之後、提交整批呈現之前取得。單次載入為 null。
     * @param deadline 期限，以 [clock] 的時間表示。
     * @param expected 要換掉的場次與受理時的換上次數。null 時換掉牌桌上任何一場進行中的對局。
     * @return 換上的結果。
     * @throws IllegalArgumentException 沒有指定 [expected] 而沒有進行中的對局、對局已結束，或情境驗證失敗時拋出。
     */
    private suspend fun replaceWhenReady(
        tableId: Uuid,
        playerId: Uuid,
        scenario: DebugGameScenario,
        stressHold: StressHold?,
        deadline: Duration,
        expected: ExpectedLoad? = null,
    ): ReplaceAttempt {
        while (true) {
            while (busyTracker.isBusy(tableId)) {
                if (clock.now() >= deadline) return ReplaceAttempt.Expired
                delay(PRESENTATION_POLL_INTERVAL)
            }
            if (clock.now() >= deadline) return ReplaceAttempt.Expired
            var stopped: ReplaceAttempt? = null
            val replacement = stateStore.writeVenue(tableId) { proof ->
                var adopted: Game? = null
                var replaced: Uuid? = null
                val loaded = try {
                    gameRepository.updateGame(
                        gameId = tableId,
                        afterReleased = { game, _ ->
                            adopted = game
                            clearReplaced(tableId, replaced)
                        },
                        held = proof,
                    ) { currentGame ->
                        stopped = expected?.let { expectedLoadStop(tableId, playerId, currentGame, it) }
                            ?: ReplaceAttempt.Expired.takeIf { clock.now() >= deadline }
                        if (stopped != null) return@updateGame currentGame to null
                        requireNotNull(currentGame) { "The table does not have a running game" }
                        require(!currentGame.isMatchOver) { "The game has already ended" }
                        if (currentGame.pendingTransition != null || busyTracker.isBusyFor(tableId, currentGame.matchId)) return@updateGame currentGame to null
                        val result = scenario.buildReplacement(
                            context = DebugGameScenarioContext(currentGame, playerId, componentRegistry),
                            validator = validator,
                            configure = { it.withRuleFlowConfig() },
                        )
                        // 建立與驗證情境期間遊戲時間仍會前進，提出換上前再確認一次期限。
                        if (clock.now() >= deadline) {
                            stopped = ReplaceAttempt.Expired
                            return@updateGame currentGame to null
                        }
                        excludeSwap(currentGame, result)
                        replaced = currentGame.matchId
                        result.game to result
                    }
                } finally {
                    adopted?.let { recordLoad(tableId) }
                }
                loaded?.let {
                    val matchId = checkNotNull(adopted) { "The scenario replacement was not adopted" }.matchId
                    stressHold?.take(matchId)
                    admit(it, adopted)
                }
            }
            if (replacement != null) return ReplaceAttempt.Replaced(replacement)
            stopped?.let { return it }
            delay(PRESENTATION_POLL_INTERVAL)
        }
    }

    /**
     * 恢復載入在換上的交易內要停下的情況。
     *
     * @param tableId 牌桌。
     * @param playerId 發起的玩家。
     * @param currentGame 交易讀到的對局。
     * @param expected 要換掉的場次與受理時的換上次數。
     * @return 要停下時的結果；可以繼續時為 null。
     */
    private fun expectedLoadStop(tableId: Uuid, playerId: Uuid, currentGame: Game?, expected: ExpectedLoad): ReplaceAttempt? = when {
        loadSerial(tableId) != expected.loadSerial -> ReplaceAttempt.Superseded("Another scenario load replaced the game first")
        currentGame == null -> ReplaceAttempt.Ended
        currentGame.matchId != expected.matchId -> ReplaceAttempt.Superseded("The table started another match ${currentGame.matchId}")
        currentGame.tableState.players.none { it.id == playerId } -> ReplaceAttempt.Superseded("The player is not in the match")
        currentGame.isMatchOver -> ReplaceAttempt.Ended
        else -> null
    }

    /**
     * 換上之前把被換掉的場次與換上的新場次都排除在成就與事件之外。在換上的交易內呼叫。
     *
     * 牌譜不需另外停錄：被換掉的場次在換上的同一次提交以未完成結束，新的場次沒有開場事實，不會被記錄。
     *
     * @param currentGame 被換掉的對局。
     * @param result 要換上的情境。
     */
    private fun excludeSwap(currentGame: Game, result: DebugGameScenarioResult) {
        exclusions.exclude(currentGame.matchId)
        exclusions.exclude(result.game.matchId)
    }

    /**
     * 換上被採用時，取得放開場地寫入之前清除被換掉的那一場留下的資源的動作，見 [GamePresentationPublisher.clearRemovedMatch]。
     *
     * @param tableId 牌桌。
     * @param replacedMatchId 被換掉的場次；沒有換上時為 null。
     * @return 清除的動作；沒有換上時為 null。
     */
    private fun clearReplaced(tableId: Uuid, replacedMatchId: Uuid?): (() -> Unit)? = replacedMatchId?.let { matchId -> { presentationPublisher.clearRemovedMatch(tableId, matchId) } }

    /**
     * 記下牌桌採用了一次情境換上。在場地寫入持有內呼叫，交易回報提交後通知的失敗而丟出例外時也呼叫。
     *
     * @param tableId 牌桌。
     */
    private fun recordLoad(tableId: Uuid) {
        adoptedLoads.update { loads -> loads + (tableId to (loads[tableId] ?: 0L) + 1L) }
    }

    /**
     * 壓力重播的下一次重複：場地目前的對局除了計時狀態之外仍與上一次採用的相同時，以目前的對局作為新的一場寫入，
     * 並在同一次持有內提交整批桌面呈現。
     *
     * - 計時狀態（剩餘思考時間、中斷時的計時基準、離線暫停時間與決策修訂）在重播之間會因計時暫停而寫入，不影響要重擺的桌面，所以不比較，
     *   寫入的值保留。
     * - 其他內容（包括不公開的內容）有任何改變就停止，不把桌面重設成過期的牌。
     *
     * @param tableId 牌桌識別碼。
     * @param previous 上一次採用的情境結果。
     * @param stressHold 壓力重播的忙碌標記，換上之後改為這一場的標記。
     * @return 這一次採用的情境結果與它的呈現提交；對局已改變或已移除時停止重播，並回報改變的部分。
     */
    private suspend fun presentAgain(tableId: Uuid, previous: ScenarioReplacement, stressHold: StressHold?): PresentAgainOutcome = stateStore.writeVenue(tableId) { proof ->
        var adopted: Game? = null
        var changedParts: List<String> = emptyList()
        val next = try {
            gameRepository.updateGame(
                gameId = tableId,
                afterReleased = { game, _ ->
                    adopted = game
                    clearReplaced(tableId, previous.result.game.matchId)
                },
                held = proof,
            ) { currentGame ->
                if (currentGame == null) {
                    changedParts = listOf(REMOVED_GAME_PART)
                    return@updateGame null to null
                }
                changedParts = currentGame.changedPartsExceptTimerState(previous.result.game)
                if (changedParts.isNotEmpty()) return@updateGame currentGame to null
                val result = previous.result.copy(game = currentGame).asNewMatch()
                excludeSwap(currentGame, result)
                result.game to result
            }
        } finally {
            adopted?.let { recordLoad(tableId) }
        }
        next?.let {
            stressHold?.take(checkNotNull(adopted) { "The scenario replacement was not adopted" }.matchId)
            PresentAgainOutcome.Presented(admit(it, adopted))
        } ?: PresentAgainOutcome.Changed(changedParts)
    }

    /**
     * 以實際採用的對局提交整批桌面呈現。在場地寫入持有內呼叫。
     *
     * @param result 寫入的情境結果。
     * @param adopted 實際採用的對局。
     * @return 採用的情境結果與它的呈現提交。
     */
    private fun admit(result: DebugGameScenarioResult, adopted: Game?): ScenarioReplacement {
        val applied = result.copy(game = checkNotNull(adopted) { "The scenario replacement was not adopted" })
        return ScenarioReplacement(applied, presentationSynchronizer.admit(applied))
    }

    /**
     * 等整批呈現的結果，不成功時回傳回覆給指令來源的原因。
     *
     * @param admission 呈現的提交。
     * @param timeout 等整批呈現結束的上限。為 null 時不設上限。
     * @return 成功時為 null，否則為原因。
     */
    private suspend fun rejectionOf(admission: DebugGameScenarioAdmission, timeout: Duration? = PRESENTATION_TIMEOUT): String? = when (admission) {
        DebugGameScenarioAdmission.Superseded -> "The table moved on before the scenario was presented"
        is DebugGameScenarioAdmission.Admitted -> when (if (timeout == null) admission.result() else withTimeoutOrNull(timeout) { admission.result() }) {
            null -> "The scenario presentation did not finish within $timeout; load the scenario again"
            PresentationBatchResult.COMPLETED -> null
            PresentationBatchResult.REJECTED -> "The presentation queue is closed"
            PresentationBatchResult.ADMISSION_FAILED -> "The scenario presentation could not be queued; load the scenario again"
            PresentationBatchResult.NOT_STARTED -> "The scenario presentation stopped before it started; load the scenario again"
            PresentationBatchResult.CANCELLED -> "The scenario presentation was cancelled; load the scenario again"
            PresentationBatchResult.FAILED -> "The scenario presentation failed; load the scenario again"
        }
    }

    /**
     * 讓流程設定符合情境載入後的規則。例如規則需要玩家選擇時補上規則選擇時間，不需要時清除。
     *
     * @receiver 情境建立的結果。
     * @return 流程設定已整理的結果。
     */
    private fun DebugGameScenarioResult.withRuleFlowConfig(): DebugGameScenarioResult {
        val ruleConfig = game.tableState.config
        val flowConfig = gameConfigPresentationRegistry.normalizeFlowConfig(
            ruleModuleId = moduleRegistry.getModule(ruleConfig).id,
            ruleConfig = ruleConfig,
            current = game.flowConfig,
        )
        return copy(game = game.copy(flowConfig = flowConfig))
    }

    /**
     * 壓力重播期間讓牌桌對其他人保持忙碌的標記。
     *
     * @property tableId 牌桌識別碼。
     */
    private inner class StressHold(private val tableId: Uuid) {
        /** 已取得的忙碌標記。還沒取得時為 null。 */
        var lease: TablePresentationBusyTracker.PendingLease? = null
            private set

        /**
         * 為 [matchId] 這一場取得忙碌標記。每次重播換上新的場次，新的標記取得之後才釋放上一場的。
         *
         * @param matchId 換上情境的場次。
         */
        fun take(matchId: Uuid) {
            val previous = lease
            lease = busyTracker.beginPending(tableId, matchId, STRESS_HOLD_OPERATION)
            previous?.complete()
        }

        /** 釋放忙碌標記。沒有取得或已釋放時不做任何事。 */
        fun release() {
            lease?.complete()
        }
    }

    /**
     * 等待上一輪桌面呈現解除忙碌，最多等待設定的上限。
     *
     * @param tableId 要等待的牌桌識別碼。
     * @param hold 壓力重播自己持有的忙碌標記，不列入等待。
     * @return 在上限內解除忙碌時為 true。
     */
    private suspend fun awaitPresentationAvailable(tableId: Uuid, hold: TablePresentationBusyTracker.PendingLease?): Boolean = withTimeoutOrNull(PRESENTATION_TIMEOUT) {
        while (busyTracker.isBusy(tableId, excluding = hold)) delay(PRESENTATION_POLL_INTERVAL)
    } != null

    /** 等待牌桌與呈現的上限與檢查間隔。 */
    private companion object {
        /** 等牌桌可以換上情境的上限。 */
        val READY_TIMEOUT: Duration = 2.minutes

        /** 每輪等待桌面呈現完成的上限。 */
        val PRESENTATION_TIMEOUT: Duration = 30.seconds

        /** 呈現等待超過上限時回覆的原因。 */
        val PRESENTATION_BUSY: String = "The table stayed busy for $PRESENTATION_TIMEOUT; load the scenario again"

        /** 自動測試載入並保持局面時持有的忙碌標記名稱。 */
        const val HELD_FIXTURE_OPERATION: String = "debugScenarioFixtureHold"

        /** 壓力重播持有的忙碌標記名稱。 */
        const val STRESS_HOLD_OPERATION: String = "debugScenarioStress"

        /** Busy 狀態的輪詢間隔。 */
        val PRESENTATION_POLL_INTERVAL: Duration = 50.milliseconds
    }
}

/**
 * 情境換上的是新的一場：新的場次識別碼，開局世代從 `0` 開始。
 *
 * 換上之後，舊場次的牌、骰子、桌中央物件與排隊中的呈現工作都屬於已離開牌桌的場次，由換場時的清理移除，
 * 包括之後才載入的；新牌的實體 UUID 由新的場次導出，不會與舊牌相撞。
 *
 * @receiver 情境建立的結果。
 * @return 場次與開局世代已指定的結果。
 */
internal fun DebugGameScenarioResult.asNewMatch(): DebugGameScenarioResult = copy(game = game.copy(matchId = Uuid.random(), openingGeneration = 0L))

/**
 * 建立要換上的情境結果並驗證。
 *
 * - 沿用目前對局的自動控制設定，再交給 [configure] 整理。
 * - 換上的是新的一場，見 [asNewMatch]。
 * - 以上都完成後才交給 [validator]。
 *
 * @receiver 要換上的情境。
 * @param context 情境建構輸入。
 * @param validator 檢查結果是否符合對局約束。
 * @param configure 依載入後的規則整理結果，例如流程設定。
 * @return 已驗證的情境結果。
 * @throws IllegalArgumentException 結果未通過驗證時。
 */
internal fun DebugGameScenario.buildReplacement(
    context: DebugGameScenarioContext,
    validator: DebugGameScenarioValidator,
    configure: (DebugGameScenarioResult) -> DebugGameScenarioResult,
): DebugGameScenarioResult {
    val result = configure(build(context).continueAutomaticControls(context.currentGame)).asNewMatch()
    validator.validate(context, result)
    return result
}

/**
 * 一次情境替換實際採用的結果與它的呈現提交。
 *
 * @property result 情境結果，對局是實際採用的物件。
 * @property admission 整批桌面呈現的提交。
 */
private class ScenarioReplacement(val result: DebugGameScenarioResult, val admission: DebugGameScenarioAdmission)

/** 一次等待並換上情境的結果，見 `DebugGameScenarioLoader.replaceWhenReady`。 */
private sealed interface ReplaceAttempt {
    /**
     * 換上已被採用。
     *
     * @property replacement 採用的情境結果與它的呈現提交。
     */
    class Replaced(val replacement: ScenarioReplacement) : ReplaceAttempt

    /** 到期還沒換上，沒有寫入。 */
    data object Expired : ReplaceAttempt

    /** 要換掉的那一場在換上前已結束，沒有寫入。 */
    data object Ended : ReplaceAttempt

    /**
     * 要換掉的那一場已被取代，沒有寫入。
     *
     * @property reason 原因。
     */
    data class Superseded(val reason: String) : ReplaceAttempt
}

/**
 * [DebugGameScenarioLoader.loadHeld] 換上的情境。
 *
 * @property replacement 採用的情境結果與它的呈現提交。
 * @property fixture 換上的局面。
 * @property loadGeneration 換上時權威狀態的載入代數。
 */
private class HeldReplacement(val replacement: ScenarioReplacement, val fixture: HeldFixture, val loadGeneration: Long)

/**
 * [DebugGameScenarioLoader.loadHeld] 可以保持的局面。
 *
 * @property wait 局面在等發起的玩家做什麼。
 * @property handTileIds 發起的玩家的立牌與摸牌。
 */
internal data class HeldFixture(val wait: DebugHeldScenarioWait, val handTileIds: List<Uuid>)

/**
 * 確認情境結果可以由 [DebugGameScenarioLoader.loadHeld] 保持，並取出局面。
 *
 * 可以保持：沒有換局途中、不是完整開局呈現，[playerId] 的立牌與摸牌不為空也不重複，而且符合 [shape]：
 * - [DebugHeldScenarioShape.DISCARD_REACTION]：停在等待打牌反應，只有 [playerId] 能反應。
 * - [DebugHeldScenarioShape.OWN_DISCARD]：輪到 [playerId] 行動或打牌，[playerId] 手上有剛摸的牌。
 *
 * @receiver 情境結果。
 * @param playerId 發起的玩家。
 * @param shape 要求的局面種類。
 * @return 局面。
 * @throws IllegalArgumentException 不能保持時拋出。
 */
internal fun DebugGameScenarioResult.heldFixture(playerId: Uuid, shape: DebugHeldScenarioShape): HeldFixture {
    require(game.pendingTransition == null) { "A held scenario must not be between rounds" }
    require(presentation !is DebugGameScenarioPresentation.InitialRound) { "A held scenario must not present an initial round" }
    val tableState = game.tableState
    val hand = requireNotNull(tableState.players.firstOrNull { it.id == playerId }) { "The invoking player is not seated" }.hand
    val handTileIds = hand.standingTiles.map { it.id }
    require(handTileIds.isNotEmpty() && handTileIds.toSet().size == handTileIds.size) { "A held scenario needs distinct hand tiles: $handTileIds" }
    val phase = tableState.turnPhase
    val wait = when (shape) {
        DebugHeldScenarioShape.DISCARD_REACTION -> {
            require(phase is TurnPhase.AwaitingDiscardReaction && phase.reaction.eligiblePlayerIds == setOf(playerId)) {
                "A held scenario must await a discard reaction from the invoking player only; it is $phase"
            }
            DebugHeldScenarioWait.DiscardReaction(phase.reaction.id)
        }

        DebugHeldScenarioShape.OWN_DISCARD -> {
            val drawn = hand.lastDrawn
            val ownTurn = phase == TurnPhase.AwaitingAction || phase == TurnPhase.AwaitingDiscard
            require(ownTurn && tableState.currentPlayer.id == playerId && drawn != null) {
                "A held scenario must await the invoking player's discard of a drawn tile; it is $phase"
            }
            DebugHeldScenarioWait.OwnDiscard(drawn.id)
        }
    }
    return HeldFixture(wait = wait, handTileIds = handTileIds)
}

/**
 * 讓發起的玩家不在強制自動操作中，也沒有啟用的自動操作。其他玩家不變。
 *
 * @receiver 情境結果，自動操作設定已接續載入前的對局。
 * @param playerId 發起的玩家。
 * @return 整理後的結果。
 */
internal fun DebugGameScenarioResult.withoutAutomationFor(playerId: Uuid): DebugGameScenarioResult = copy(
    game = game.copy(
        forcedAutoPlayPlayerIds = game.forcedAutoPlayPlayerIds - playerId,
        enabledAutomaticControlIdsByPlayerId = game.enabledAutomaticControlIdsByPlayerId - playerId,
    ),
)

/** 單次壓力重播的結果。 */
private sealed interface PresentAgainOutcome {
    /**
     * 換上了新的開局。
     *
     * @property replacement 這一次採用的情境結果與它的呈現提交。
     */
    class Presented(val replacement: ScenarioReplacement) : PresentAgainOutcome

    /**
     * 對局已改變或已移除，沒有換上。
     *
     * @property changedParts 改變的部分，見 [changedPartsExceptTimerState]。
     */
    class Changed(val changedParts: List<String>) : PresentAgainOutcome
}

/** 對局已從場地移除時回報的改變部分。 */
private const val REMOVED_GAME_PART = "game removed"

/**
 * 兩局除了計時狀態之外有哪些部分不同，供壓力重播比較重播之間對局是否改變，並在拒絕時說明改變了什麼。
 *
 * - 不比較剩餘思考時間、中斷時的計時基準、離線暫停時間與決策修訂。
 * - 逐一比較其他屬性，以屬性名稱回報。
 * - 列出的屬性都相同，但把計時狀態換成 [other] 的值之後兩局仍不同時，回報 `other`。
 *
 * @receiver 目前的對局。
 * @param other 要比較的對局。
 * @return 不同的部分，依屬性宣告順序；只有計時狀態不同或完全相同時為空。
 */
internal fun Game.changedPartsExceptTimerState(other: Game): List<String> {
    val parts = buildList {
        if (tableState != other.tableState) add("tableState")
        if (flowConfig != other.flowConfig) add("flowConfig")
        if (forcedAutoPlayPlayerIds != other.forcedAutoPlayPlayerIds) add("forcedAutoPlayPlayerIds")
        if (enabledAutomaticControlIdsByPlayerId != other.enabledAutomaticControlIdsByPlayerId) add("enabledAutomaticControlIdsByPlayerId")
        if (automaticControlRevision != other.automaticControlRevision) add("automaticControlRevision")
        if (isMatchOver != other.isMatchOver) add("isMatchOver")
        if (pendingTransition != other.pendingTransition) add("pendingTransition")
        if (roundCompletion != other.roundCompletion) add("roundCompletion")
        if (matchEndReasonId != other.matchEndReasonId) add("matchEndReasonId")
        if (matchResult != other.matchResult) add("matchResult")
        if (pendingRuleDecision != other.pendingRuleDecision) add("pendingRuleDecision")
        if (ruleDecisionWin != other.ruleDecisionWin) add("ruleDecisionWin")
        if (hostId != other.hostId) add("hostId")
        if (roomPlayerIds != other.roomPlayerIds) add("roomPlayerIds")
        if (aiPlayerStrategyKeys != other.aiPlayerStrategyKeys) add("aiPlayerStrategyKeys")
        if (matchId != other.matchId) add("matchId")
        if (roomAdmission != other.roomAdmission) add("roomAdmission")
        if (matchSeed != other.matchSeed) add("matchSeed")
        if (roundActivity != other.roundActivity) add("roundActivity")
        if (inactiveRoundStreak != other.inactiveRoundStreak) add("inactiveRoundStreak")
        if (openingGeneration != other.openingGeneration) add("openingGeneration")
    }
    if (parts.isNotEmpty()) return parts
    val timerOnly = copy(
        remainingReserveByPlayerId = other.remainingReserveByPlayerId,
        interruptedBaseByPlayerId = other.interruptedBaseByPlayerId,
        offlinePauseElapsed = other.offlinePauseElapsed,
        decisionRevision = other.decisionRevision,
    ) == other
    return if (timerOnly) emptyList() else listOf("other")
}
