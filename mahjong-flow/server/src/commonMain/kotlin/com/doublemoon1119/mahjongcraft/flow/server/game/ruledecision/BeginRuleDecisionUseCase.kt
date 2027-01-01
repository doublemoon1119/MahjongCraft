package com.doublemoon1119.mahjongcraft.flow.server.game.ruledecision

import com.doublemoon1119.mahjongcraft.flow.common.game.history.HistoryEventDraft
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameError
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RoundDecisionBasis
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RuleDecisionTiming
import com.doublemoon1119.mahjongcraft.flow.common.result.Outcome
import com.doublemoon1119.mahjongcraft.flow.server.api.extension.v0.RuleContractViolationException
import com.doublemoon1119.mahjongcraft.flow.server.game.abort.GameAbortHandler
import com.doublemoon1119.mahjongcraft.flow.server.game.abort.abortIfCurrent
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.GameRepository
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.RuleFailureLedger
import com.doublemoon1119.mahjongcraft.flow.server.id.IdSource
import com.doublemoon1119.mahjongcraft.logic.registry.MahjongModuleRegistry
import com.doublemoon1119.mahjongcraft.logic.table.TableState
import kotlin.uuid.Uuid

/**
 * 在指定時間點詢問規則要不要請玩家做選擇，需要時開啟規則選擇視窗。
 *
 * @property gameRepository 讀取與更新權威遊戲。
 * @property moduleRegistry 依桌況設定取得規則模組。
 * @property resolverRegistry 取得規則提供的選擇流程解析器。
 * @property abortGameHandler 規則契約無法安全繼續時，以失敗交易讀到的對局版本為條件中止它。
 * @property ids 規則選擇視窗識別碼的來源。
 */
class BeginRuleDecisionUseCase(
    private val gameRepository: GameRepository,
    private val moduleRegistry: MahjongModuleRegistry,
    private val resolverRegistry: RuleDecisionResolverRegistry,
    private val abortGameHandler: GameAbortHandler,
    private val ids: IdSource = IdSource.RANDOM,
) {
    /**
     * 在 [timing] 開啟規則選擇視窗。規則不需要選擇時不改變對局。
     *
     * - 帶 [expectedBasis] 時，交易讀到的對局已不是這個局面（見 [RoundDecisionBasis.matches]）就不開窗、不改變對局，也不詢問規則。
     * - 已經有視窗開著時不再開新的。
     * - 對局已掛著待完成流程時不開窗、不改變對局：本局正在收尾，例如已排定一般流局結算，或本局已結束，不能再插入其他選擇。
     *
     * @param gameId 對局識別碼。
     * @param timing 目前的時間點。
     * @param expectedBasis 開窗所依據的局面。null 時依交易讀到的局面判斷。
     * @return 是否開啟了視窗。
     *   - 對局已不是 [expectedBasis] 的局面時為 [GameError.Superseded]。
     *   - 對局不存在，或開窗違反契約而中止依據已過期時為 [GameError.GameNotFound]。
     *   - 開窗時規則違反契約（例如規則需要玩家選擇但沒有時間設定）時不寫入，只在權威對局的版本仍是交易讀到的版本時中止這一場，
     *     結果為 [GameError.MatchAborted]。
     */
    suspend operator fun invoke(
        gameId: Uuid,
        timing: RuleDecisionTiming,
        expectedBasis: RoundDecisionBasis? = null,
    ): Outcome<Boolean, GameError> = begin(gameId, expectedBasis) { timing }

    /**
     * 上一個動作套用之後、牌局接續之前，在 [RuleDecisionTiming.BEFORE_DRAW] 或 [RuleDecisionTiming.DRAW_FOLLOW_UP] 開啟規則選擇視窗。
     * 時間點依交易讀到的桌況決定，見 [continuationTiming]。其餘與指定時間點時相同。
     *
     * @param gameId 對局識別碼。
     * @param expectedBasis 開窗所依據的局面。null 時依交易讀到的局面判斷。
     * @return 是否開啟了視窗，失敗的情況與指定時間點時相同。
     */
    suspend fun beforeContinuing(gameId: Uuid, expectedBasis: RoundDecisionBasis? = null): Outcome<Boolean, GameError> = begin(gameId, expectedBasis, ::continuationTiming)

    /**
     * 開啟規則選擇視窗。
     *
     * @param gameId 對局識別碼。
     * @param expectedBasis 開窗所依據的局面。null 時依交易讀到的局面判斷。
     * @param timingOf 依交易讀到的桌況決定時間點。確定可以開窗後才呼叫。
     * @return 是否開啟了視窗。
     */
    private suspend fun begin(
        gameId: Uuid,
        expectedBasis: RoundDecisionBasis?,
        timingOf: (TableState) -> RuleDecisionTiming,
    ): Outcome<Boolean, GameError> {
        val ruleFailures = RuleFailureLedger.open()
        val result = try {
            ruleFailures.track {
                gameRepository.updateGame(
                    gameId = gameId,
                    history = { _, _, update -> update.historyDrafts },
                ) { game ->
                    if (game == null) {
                        return@updateGame null to BeginUpdate(Outcome.Error(GameError.GameNotFound(gameId)), emptyList())
                    }
                    if (expectedBasis != null && !expectedBasis.matches(game)) {
                        return@updateGame game to BeginUpdate(Outcome.Error(GameError.Superseded(gameId)), emptyList())
                    }
                    if (game.pendingTransition != null || game.pendingRuleDecision != null) {
                        return@updateGame game to BeginUpdate(Outcome.Success(false), emptyList())
                    }
                    val opened = RuleDecisionWindows.open(game, timingOf(game.tableState), moduleRegistry.getModule(game.tableState.config), resolverRegistry, ids)
                    opened.game to BeginUpdate(Outcome.Success(opened.game.pendingRuleDecision != null), opened.historyDrafts)
                }
            }
        } catch (violation: RuleContractViolationException) {
            val evidence = ruleFailures.claim(violation, gameId) ?: throw violation
            return if (abortGameHandler.abortIfCurrent(evidence, violation.reasonId, violation)) {
                Outcome.Error(GameError.MatchAborted(gameId, violation.reasonId))
            } else {
                Outcome.Error(GameError.GameNotFound(gameId))
            }
        }
        return result.outcome
    }

    /**
     * 原子更新後的開窗結果與歷史事實。
     *
     * @property outcome use case 對呼叫端回傳的結果。
     * @property historyDrafts 開啟視窗時要記錄的事實。沒有開窗時為空。
     */
    private data class BeginUpdate(
        val outcome: Outcome<Boolean, GameError>,
        val historyDrafts: List<HistoryEventDraft>,
    )
}
