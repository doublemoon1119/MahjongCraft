package com.doublemoon1119.mahjongcraft.flow.server.game.simulation

import com.doublemoon1119.mahjongcraft.ai.BuiltInAiStrategyKeys
import com.doublemoon1119.mahjongcraft.ai.MahjongAiStrategyRegistry
import com.doublemoon1119.mahjongcraft.ai.MahjongAiStrategyRegistryImpl
import com.doublemoon1119.mahjongcraft.ai.RandomAiStrategy
import com.doublemoon1119.mahjongcraft.ai.api.extension.v0.MahjongAiStrategy
import com.doublemoon1119.mahjongcraft.ai.registerBuiltInAiStrategies
import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.flow.common.game.model.PendingGameTransition
import com.doublemoon1119.mahjongcraft.flow.common.result.Outcome
import com.doublemoon1119.mahjongcraft.flow.server.game.command.dispatchThenDrive
import com.doublemoon1119.mahjongcraft.logic.base.GameAction
import com.doublemoon1119.mahjongcraft.logic.component.table.platform.initializeRuleComponents
import com.doublemoon1119.mahjongcraft.logic.config.MahjongRuleConfig
import com.doublemoon1119.mahjongcraft.logic.table.TableState
import com.doublemoon1119.mahjongcraft.logic.table.setup.platform.GameInitializer
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.component.RIICHI_STICK_POINTS
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.component.riichiPotPoints
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiFamilyRuleConfig
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.declaration.riichiDeclaration
import com.doublemoon1119.mahjongcraft.rules.testing.bundledCoreExtensionRegistries
import com.doublemoon1119.mahjongcraft.testing.flow.common.game.testMatchSeed
import kotlin.random.Random
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.uuid.Uuid

/**
 * 一位玩家在一局中的結果。
 *
 * @property playerId 玩家。
 * @property strategyKey 玩家使用的策略。
 * @property scoreDelta 這一局的分數變化，包含立直棒與本場。
 * @property won 是否以自摸或榮和和牌。
 * @property dealtIn 是否放銃。
 * @property wonByRon 是否榮和，也就是其他玩家放銃給這位玩家。
 * @property opponentRiichi 這一局結束時是否有其他玩家已經立直。
 */
internal data class SeatRoundResult(
    val playerId: Uuid,
    val strategyKey: String,
    val scoreDelta: Int,
    val won: Boolean,
    val dealtIn: Boolean,
    val wonByRon: Boolean,
    val opponentRiichi: Boolean,
)

/**
 * 模擬中偵測到的問題。
 *
 * @property reason 問題的說明。
 * @property round 發生問題的一局。無法判斷時為 null。
 * @property cause 造成問題的例外。沒有例外時為 null。
 * @property trace 發生問題前最近的 AI 決策。
 * @property seed 這場對局的數字。以同一個數字與陣容重新呼叫 `MatchSimulator.play` 會重打同一場。
 * @property reproducedOnReplay 以同一個數字從頭重打一次時是否再次發生同樣的問題。
 */
internal data class SimulationFailure(
    val reason: String,
    val round: RecordedRound?,
    val cause: Throwable?,
    val trace: List<DecisionRecord>,
    val seed: Int,
    val reproducedOnReplay: Boolean,
) {
    /**
     * 供測試失敗訊息使用的完整描述。
     *
     * @return 包含原因、例外、局況與近期決策的文字。
     */
    fun describe(): String = buildString {
        appendLine("Simulation failure: $reason")
        appendLine("Seed: $seed, reproduced on replay: $reproducedOnReplay")
        cause?.let { appendLine("Cause: $it") }
        round?.let {
            appendLine("Round: ${it.start.roundPosition}, combo ${it.start.comboCount}")
            appendLine(
                value = "Last state: live wall ${it.final.tileWall.getAllTiles().size} tiles, reserved ${it.final.reservedWallTiles.size} tiles, " +
                    "components ${it.final.components}",
            )
        }
        appendLine("Recent decisions (oldest first):")
        trace.forEach { appendLine("  ${it.strategyKey} ${it.playerId} ${it.phase}: ${it.command} (legal: ${it.legalActions})") }
    }
}

/**
 * 一場模擬對局的結果。
 *
 * @property strategyKeysByPlayer 每位玩家使用的策略。
 * @property rounds 每一局每位玩家的結果，依開局順序排列。
 * @property placementsByPlayer 整場結束時每位玩家的名次，第一名為 1。對局未正常結束時為空。
 * @property failure 偵測到的問題。正常結束時為 null。
 * @property matchEndReasonId 正式流程記錄的終局原因。未正常終局時為 null。
 * @property finalScoresByPlayer 最後一次權威結算的玩家分數，供終局驗證與失敗診斷使用。
 */
internal data class MatchResult(
    val strategyKeysByPlayer: Map<Uuid, String>,
    val rounds: List<List<SeatRoundResult>>,
    val placementsByPlayer: Map<Uuid, Int>,
    val failure: SimulationFailure?,
    val matchEndReasonId: String? = null,
    val finalScoresByPlayer: Map<Uuid, Int> = emptyMap(),
)

/**
 * 以正式規則與流程讓 AI 打完一整場對局，或從存檔讀回的對局接著打完，並檢查：沒有送出不合法命令、流程沒有卡住、點數守恆、對局正常結束。
 *
 * - 牌局與隨機出牌策略的選擇都由 `play` 收到的數字決定，同一個數字重現同一場對局。
 * - 偵測到問題時，以同一個數字從頭重打一次，記錄問題是否再次出現。失敗描述附上這個數字，之後可直接重打同一場來除錯。
 * - 點數守恆以日麻計算：所有玩家的分數加上場上立直棒的點數，等於開局總分。
 *
 * @property config 對局規則設定。
 * @property onGameWritten 每次寫入對局後收到寫入後的對局。
 * @property stalledDecisionRate 每次 AI 決策拖過等待上限的機率，模擬伺服器忙碌時改用固定命令。0 時不拖延。
 * @property registerStrategies 在原始策略 registry 登記可用的策略。預設為所有內建策略。
 */
internal class MatchSimulator(
    private val config: MahjongRuleConfig,
    private val onGameWritten: (Game) -> Unit = {},
    private val stalledDecisionRate: Double = 0.0,
    private val registerStrategies: (registry: MahjongAiStrategyRegistry, runtime: SimulationRuntime) -> Unit = { registry, _ ->
        registerBuiltInAiStrategies(registry)
    },
) {
    /**
     * 依 [lineup] 的策略讓每位玩家打完一整場。座位由開局流程隨機決定。
     *
     * @param lineup 每位玩家使用的策略 key。
     * @param recorder 累計決策時間與最近決策的紀錄。
     * @param seed 決定牌局與隨機出牌選擇的數字。
     * @return 對局結果，包含各局摘要、名次或診斷資料。
     */
    suspend fun play(lineup: List<String>, recorder: DecisionRecorder = DecisionRecorder(), seed: Int): MatchResult = finish(recorder, seed) { startMatch(lineup, it, seed) }

    /**
     * 從存檔讀回的 [game] 接著打完整場。規則設定必須與 [config] 相同，玩家必須都由 AI 操控。
     *
     * @param game 讀回的對局。
     * @param recorder 累計決策時間與最近決策的紀錄。
     * @param seed 決定隨機出牌選擇的數字。牌局由存檔中的種子決定。
     * @return 對局結果。局的摘要從讀回的那一局開始。
     */
    suspend fun resume(game: Game, recorder: DecisionRecorder = DecisionRecorder(), seed: Int): MatchResult = finish(recorder, seed) { restoreMatch(game, it, seed) }

    /**
     * 推進 [begin] 準備好的對局直到結束，整理結果。
     *
     * @param recorder 決策紀錄器。
     * @param seed 決定隨機選擇的數字。
     * @param begin 以指定的紀錄器準備對局。偵測到問題時會再呼叫一次，重打同一場。
     * @return 對局結果。
     */
    private suspend fun finish(recorder: DecisionRecorder, seed: Int, begin: suspend (DecisionRecorder) -> StartedMatch): MatchResult {
        val match = begin(recorder)
        val runtime = match.runtime
        val gameId = match.gameId
        val strategyKeysByPlayer = match.strategyKeysByPlayer
        val problem = drive(runtime, gameId, recorder)
        val recordedRounds = runtime.gameRepository.rounds(gameId)
        val failure = problem?.let { (reason, cause) ->
            SimulationFailure(
                reason = reason,
                round = recordedRounds.firstOrNull { !isConserved(it.start) || !isConserved(it.final) } ?: recordedRounds.lastOrNull(),
                cause = cause,
                trace = recorder.recent,
                seed = seed,
                reproducedOnReplay = replayFails(reason, begin),
            )
        }
        val finalState = recordedRounds.last().final
        return MatchResult(
            strategyKeysByPlayer = strategyKeysByPlayer,
            rounds = recordedRounds.map { roundResults(it, strategyKeysByPlayer) },
            placementsByPlayer = if (failure == null) placements(runtime, finalState) else emptyMap(),
            failure = failure,
            matchEndReasonId = runtime.gameRepository.getGame(gameId)?.matchEndReasonId,
            finalScoresByPlayer = finalState.players.associate { it.id to it.score },
        )
    }

    /**
     * 建立新的對局環境，以 [seed] 開出第一局並寫入 AI 玩家。
     *
     * @param lineup 每位玩家使用的策略 key。
     * @param recorder 決策紀錄器。
     * @param seed 決定牌局與隨機出牌選擇的數字。
     * @return 已開局、尚未推進的對局。
     */
    private suspend fun startMatch(lineup: List<String>, recorder: DecisionRecorder, seed: Int): StartedMatch {
        val runtime = runtime(recorder, seed)
        val gameId = Uuid.random()
        val playerIds = lineup.map { Uuid.random() }
        val strategyKeysByPlayer = playerIds.zip(lineup).toMap()
        val matchSeed = testMatchSeed(seed)
        val randomness = matchSeed.roundRandomness(roundOrdinal = 0)
        val module = runtime.moduleRegistry.getModule(config)
        val initial = GameInitializer.initialize(
            id = gameId,
            playerIds = playerIds,
            module = module,
            randomness = randomness,
        ).initializeRuleComponents(module.id, bundledCoreExtensionRegistries().componentRegistry, random = randomness.components).tableState
        runtime.start(initial, strategyKeysByPlayer, matchSeed)
        return StartedMatch(runtime, gameId, strategyKeysByPlayer)
    }

    /**
     * 建立新的對局環境，放入從存檔讀回的對局。
     *
     * @param game 讀回的對局。
     * @param recorder 決策紀錄器。
     * @param seed 決定隨機出牌選擇的數字。
     * @return 已放入、尚未推進的對局。
     */
    private suspend fun restoreMatch(game: Game, recorder: DecisionRecorder, seed: Int): StartedMatch {
        require(game.tableState.config == config) { "The restored game uses another rule configuration" }
        val runtime = runtime(recorder, seed)
        runtime.gameRepository.restore(game)
        return StartedMatch(runtime, game.id, game.aiPlayerStrategyKeys)
    }

    /**
     * 重新準備同一場對局並再打一次，回傳是否再次以同樣原因停止。
     *
     * @param reason 原對局的問題說明。
     * @param begin 準備對局的方式。
     * @return 重打時是否以相同原因停止。
     */
    private suspend fun replayFails(reason: String, begin: suspend (DecisionRecorder) -> StartedMatch): Boolean {
        val recorder = DecisionRecorder()
        val match = begin(recorder)
        return drive(match.runtime, match.gameId, recorder)?.first == reason
    }

    /**
     * 推進對局直到停止，回傳問題的說明與例外。正常結束時為 null。
     *
     * 以伺服器的推進方式推進（見 [SimulationRuntime.driveLikeServer]）。流程停在整場結束之前時，把最後一次 AI 決策的
     * 命令重新送出一次，附上流程拒絕它的原因。
     *
     * @param runtime 此次模擬使用的流程與倉庫。
     * @param gameId 對局識別碼。
     * @param recorder 決策紀錄器。
     * @return 停止原因與例外。對局正常結束且點數守恆時為 null。
     */
    private suspend fun drive(
        runtime: SimulationRuntime,
        gameId: Uuid,
        recorder: DecisionRecorder,
    ): Pair<String, Throwable?>? {
        val cause = runCatching { runtime.driveLikeServer(gameId) }.exceptionOrNull()
        if (cause != null) return "flow stopped with an exception" to cause
        recorder.illegalCommand?.let { return "AI submitted an illegal command" to it }
        val rounds = runtime.gameRepository.rounds(gameId)
        rounds.firstOrNull { !isConserved(it.start) || !isConserved(it.final) }?.let {
            return "points are not conserved in round ${it.start.roundPosition}" to null
        }
        if (runtime.gameRepository.getGame(gameId)?.pendingTransition != PendingGameTransition.ReturnToRoom) {
            val rejection = recorder.recent.lastOrNull()?.let { last ->
                (runtime.coordinator.dispatchThenDrive(gameId, last.playerId, last.command) as? Outcome.Error)?.error
            }
            return "the match stopped before it ended; last command rejected with: $rejection; abort: ${runtime.abortDiagnostic}" to null
        }
        return null
    }

    /**
     * 所有玩家的分數加上場上供託（日麻的立直棒）的點數是否等於開局總分。
     *
     * @param state 要檢查的桌況。
     * @return 總分守恆時為 true。
     */
    private fun isConserved(state: TableState): Boolean {
        val pot = if (config is RiichiFamilyRuleConfig) state.riichiPotPoints() / RIICHI_STICK_POINTS * RIICHI_STICK_POINTS else 0
        return state.players.sumOf { it.score } + pot == state.players.size * config.scoreConfig.initialScore
    }

    /**
     * 一局中每位玩家的分數變化、和牌與放銃，以及局結束時是否有其他玩家已經立直。
     *
     * @param round 已記錄的一局。
     * @param strategyKeysByPlayer 玩家與策略 key 的對應。
     * @return 每位玩家各一筆的局內結果。
     */
    private fun roundResults(round: RecordedRound, strategyKeysByPlayer: Map<Uuid, String>): List<SeatRoundResult> {
        val final = round.final
        val riichiIds = final.players
            .filter { it.riichiDeclaration != null }
            .mapTo(mutableSetOf()) { it.id }
        val winnerIds = final.players
            .filter { player -> player.actionHistory.any { it is GameAction.Ron || it == GameAction.Tsumo } }
            .mapTo(mutableSetOf()) { it.id }
        val ronTileIds = final.players.flatMap { player -> player.actionHistory.filterIsInstance<GameAction.Ron>().map { it.tileId } }.toSet()
        // 一局可以有好幾次和牌的規則（例如四川麻將）中，和過牌的玩家也可能放炮，所以只排除自己和下的那張牌。
        val dealtInIds = final.players
            .filter { player ->
                val othersRonTileIds = ronTileIds - player.actionHistory.filterIsInstance<GameAction.Ron>().mapTo(mutableSetOf()) { it.tileId }
                player.discardPile.entries.any { it.tile.id in othersRonTileIds } || player.hand.allTiles.any { it.id in othersRonTileIds }
            }
            .mapTo(mutableSetOf()) { it.id }
        return final.players.map { player ->
            SeatRoundResult(
                playerId = player.id,
                strategyKey = strategyKeysByPlayer.getValue(player.id),
                scoreDelta = player.score - round.start.players.first { it.id == player.id }.score,
                won = player.id in winnerIds,
                dealtIn = player.id in dealtInIds,
                wonByRon = player.actionHistory.any { it is GameAction.Ron },
                opponentRiichi = (riichiIds - player.id).isNotEmpty(),
            )
        }
    }

    /**
     * 依規則的整場排名決定名次。
     *
     * @param runtime 此次模擬使用的流程與規則模組。
     * @param finalState 終局桌況。
     * @return 玩家識別碼與名次的對應，第一名為 1。
     */
    private fun placements(runtime: SimulationRuntime, finalState: TableState): Map<Uuid, Int> = finalState.players
        .sortedWith(runtime.moduleRegistry.getModule(config).compareForMatchRanking())
        .mapIndexed { index, player -> player.id to index + 1 }
        .toMap()

    /**
     * 建立一個新的對局環境，AI 策略包裝成記錄決策並檢查合法性的版本。隨機出牌策略改用由 [seed] 決定選擇的版本。
     *
     * @param recorder 決策紀錄器。
     * @param seed 決定隨機出牌選擇的數字。
     * @return 註冊好儀器化 AI 策略的新對局環境。
     */
    private fun runtime(recorder: DecisionRecorder, seed: Int): SimulationRuntime = SimulationRuntime(
        defaultStrategyKey = BuiltInAiStrategyKeys.BEGINNER,
        onGameWritten = onGameWritten,
        aiDecisionTimeout = SIMULATED_DECISION_TIMEOUT.takeIf { stalledDecisionRate > 0.0 },
    ).also { runtime ->
        val source = MahjongAiStrategyRegistryImpl(defaultKey = BuiltInAiStrategyKeys.BEGINNER, services = runtime.aiStrategyServices)
        registerStrategies(source, runtime)
        val seededRandom = RandomAiStrategy(runtime.aiStrategyServices, Random(seed))
        val seededSource = object : MahjongAiStrategyRegistry by source {
            override fun resolve(key: String?, ruleModuleId: String): MahjongAiStrategy = if (key == RandomAiStrategy.KEY) seededRandom else source.resolve(key, ruleModuleId)
        }
        val stallRandom = Random(seed * STALL_SEED_FACTOR + 1)
        val stallingSource = if (stalledDecisionRate <= 0.0) {
            seededSource
        } else {
            object : MahjongAiStrategyRegistry by seededSource {
                override fun resolve(key: String?, ruleModuleId: String): MahjongAiStrategy = SlowDecisionStrategy(
                    delegate = seededSource.resolve(key, ruleModuleId),
                    random = stallRandom,
                    rate = stalledDecisionRate,
                )
            }
        }
        runtime.aiStrategyRegistry.registerInstrumented(
            source = stallingSource,
            ruleModuleId = runtime.moduleRegistry.getModule(config).id,
            extensionActionRegistry = runtime.extensionActionRegistry,
            recorder = recorder,
        )
    }
}

/**
 * 已開局、尚未推進的模擬對局。
 *
 * @property runtime 對局使用的流程與倉庫。
 * @property gameId 對局識別碼。
 * @property strategyKeysByPlayer 玩家與策略 key 的對應。
 */
private class StartedMatch(
    val runtime: SimulationRuntime,
    val gameId: Uuid,
    val strategyKeysByPlayer: Map<Uuid, String>,
)

/** 模擬伺服器忙碌時，等待一次 AI 決策的上限。 */
private val SIMULATED_DECISION_TIMEOUT: Duration = 5.milliseconds

/** 拖延亂數的種子與對局數字的換算倍數，讓兩者不使用同一串亂數。 */
private const val STALL_SEED_FACTOR = 31
