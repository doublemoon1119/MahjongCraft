package com.doublemoon1119.mahjongcraft.flow.server.game.ruledecision

import com.doublemoon1119.mahjongcraft.flow.api.extension.v0.TableStep
import com.doublemoon1119.mahjongcraft.flow.api.extension.v0.TableStepEvent
import com.doublemoon1119.mahjongcraft.flow.common.game.history.HistoryEventDraft
import com.doublemoon1119.mahjongcraft.flow.common.game.history.HistoryFact
import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.flow.common.game.model.PendingGameTransition
import com.doublemoon1119.mahjongcraft.flow.common.game.model.PendingRuleDecision
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RuleDecisionStep
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RuleDecisionTimeSource
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RuleDecisionTiming
import com.doublemoon1119.mahjongcraft.flow.common.game.model.platform.GameAbortReasonIds
import com.doublemoon1119.mahjongcraft.flow.server.api.extension.v0.RuleContractViolationException
import com.doublemoon1119.mahjongcraft.flow.server.api.extension.v0.RuleDecisionResolution
import com.doublemoon1119.mahjongcraft.flow.server.api.extension.v0.RuleDecisionWin
import com.doublemoon1119.mahjongcraft.flow.server.id.IdSource
import com.doublemoon1119.mahjongcraft.logic.base.GameAction
import com.doublemoon1119.mahjongcraft.logic.base.Hand
import com.doublemoon1119.mahjongcraft.logic.module.MahjongRuleModule
import com.doublemoon1119.mahjongcraft.logic.table.RoundConclusion
import com.doublemoon1119.mahjongcraft.logic.table.TableState
import com.doublemoon1119.mahjongcraft.logic.table.TurnPhase
import kotlin.uuid.Uuid

/**
 * 在權威交易內開啟、推進與關閉規則選擇視窗的共用步驟。
 *
 * 只計算新的 [Game]，不寫入、不發布。呼叫端把桌況、視窗與待完成流程和牌譜事實在同一筆寫入中保存。
 */
internal object RuleDecisionWindows {
    /**
     * 開窗或推進後的對局與要記錄的歷史事實。
     *
     * @property game 更新後的對局。
     * @property historyDrafts 這次要記錄的歷史事實。沒有開啟視窗時為空。
     */
    data class Update(val game: Game, val historyDrafts: List<HistoryEventDraft>)

    /**
     * 在 [timing] 詢問規則要不要開啟選擇視窗。規則不需要時原樣回傳。
     *
     * @param game 目前沒有開著視窗的對局。
     * @param timing 目前的時間點。
     * @param module 對局採用的規則模組。
     * @param resolverRegistry 規則提供的選擇流程。
     * @param ids 新視窗識別碼的來源。
     * @return 開窗後的對局，或原本的對局。
     * @throws RuleContractViolationException 需要玩家選擇卻沒有時間設定時。
     */
    fun open(
        game: Game,
        timing: RuleDecisionTiming,
        module: MahjongRuleModule<*>,
        resolverRegistry: RuleDecisionResolverRegistry,
        ids: IdSource,
    ): Update {
        check(game.pendingRuleDecision == null) { "A rule decision window is already open" }
        val resolver = resolverRegistry.find(module.id) ?: return Update(game, emptyList())
        val step = resolver.begin(timing, game.tableState, module) ?: return Update(game, emptyList())
        requireTimeConfiguration(game, step, module, resolverRegistry)
        return Update(
            game = game.copy(pendingRuleDecision = PendingRuleDecision.open(step, timing, ids.next())),
            historyDrafts = listOf(HistoryEventDraft(actorPlayerId = null, fact = HistoryFact.RuleDecisionStarted(timing, step.stepId, step.stepIndex))),
        )
    }

    /**
     * 套用規則對收齊視窗的處理：寫入效果，再以新的視窗身分開啟下一步。沒有下一步時關閉視窗。
     *
     * - 視窗關閉後的接續已由開窗前的流程排定（例如 [RuleDecisionTiming.BEFORE_EXHAUSTIVE_DRAW] 開窗時已掛上一般流局結算），
     *   或直接回到一般摸打。
     * - 處理結果讓本局以其他方式結束時，同一筆寫入移除排定的一般流局結算，由結束本局的流程接手。
     * - 處理結果讓本局結束時不能再要求下一步，本局結束與新的視窗不在同一筆寫入。
     * - [RuleDecisionTiming.ROUND_END] 時本局已結算，規則的處理結果不能改變任何玩家的分數。
     * - [RuleDecisionTiming.ROUND_END]，或本局已掛上收尾、換局或回房的待完成流程時，處理結果必須保留同一局與本局的階段：
     *   已結束的本局保持同一個結束方式，尚未進入「本局已結束」的本局不會因此結束。
     * - 處理結果直接成立和牌時，和牌結果寫入 [Game.ruleDecisionWin]，由結束本局的流程取用。
     * - 處理過程中有玩家整理手牌（[TableStepEvent.HandsSorted]）時，啟用自動理牌的玩家依規則牌序整理權威手牌。
     *
     * @param game 開著 [decision] 的對局。
     * @param decision 剛收齊或沒有參與者的視窗。
     * @param resolution 規則的處理結果。
     * @param module 對局採用的規則模組。
     * @param resolverRegistry 規則提供的選擇流程。
     * @param sortsHand 玩家是否啟用自動理牌。
     * @param ids 下一步新視窗識別碼的來源。
     * @return 推進或關閉視窗後的對局。
     * @throws RuleContractViolationException 下一步需要玩家選擇卻沒有時間設定時、本局結算後的選擇改變了分數或本局的階段時、
     * 處理結果結束了本局卻仍要求下一步時，或直接成立的和牌不符合 [RuleDecisionResolution.win] 的條件時。
     */
    fun advance(
        game: Game,
        decision: PendingRuleDecision,
        resolution: RuleDecisionResolution,
        module: MahjongRuleModule<*>,
        resolverRegistry: RuleDecisionResolverRegistry,
        sortsHand: (Uuid) -> Boolean,
        ids: IdSource,
    ): Game {
        if (decision.timing == RuleDecisionTiming.ROUND_END && scoresOf(resolution.tableState) != scoresOf(game.tableState)) {
            throw RuleContractViolationException(
                reasonId = GameAbortReasonIds.RULE_EXECUTION_FAILED,
                diagnostic = "Rule decisions after the round is settled cannot change scores",
            )
        }
        resolution.win?.let { win -> requireValidWin(game, decision, resolution, win) }
        val endsRound = game.tableState.turnPhase !is TurnPhase.RoundOver && resolution.tableState.turnPhase is TurnPhase.RoundOver
        if (endsRound && resolution.nextStep != null) {
            throw RuleContractViolationException(
                reasonId = GameAbortReasonIds.RULE_EXECUTION_FAILED,
                diagnostic = "A rule decision that ends the round cannot ask for another step",
            )
        }
        val pending = game.pendingTransition
        if (decision.timing == RuleDecisionTiming.ROUND_END || (pending != null && pending != PendingGameTransition.SettleExhaustiveDraw)) {
            requireRoundKept(game.tableState, resolution.tableState)
        }
        val replacesDrawSettlement = pending == PendingGameTransition.SettleExhaustiveDraw && endsRound
        val next = resolution.nextStep?.let { step ->
            requireTimeConfiguration(game, step, module, resolverRegistry)
            PendingRuleDecision.open(step, decision.timing, ids.next())
        }
        val sortedPlayerIds = resolution.steps.flatMap { step -> step.events.filterIsInstance<TableStepEvent.HandsSorted>() }
            .flatMapTo(mutableSetOf()) { it.playerIds }
            .filterTo(mutableSetOf(), sortsHand)
        val tableState = resolution.tableState.withOrganizedHands(sortedPlayerIds, module)
        return game.copy(
            tableState = tableState,
            pendingRuleDecision = next,
            pendingTransition = if (replacesDrawSettlement) null else game.pendingTransition,
            ruleDecisionWin = resolution.win?.outcome ?: game.ruleDecisionWin,
        )
    }

    /**
     * 規則的處理步驟套用自動理牌之後的樣子，供呈現使用：步驟帶有 [TableStepEvent.HandsSorted] 時，其中啟用自動理牌的玩家
     * 從這一步起依規則牌序整理手牌，之後的步驟也維持整理過的手牌，與 [advance] 寫入的最終桌況一致。
     *
     * @param resolution 規則的處理結果。
     * @param module 對局採用的規則模組。
     * @param sortsHand 玩家是否啟用自動理牌。
     * @return 依序呈現的步驟。
     */
    fun presentedSteps(resolution: RuleDecisionResolution, module: MahjongRuleModule<*>, sortsHand: (Uuid) -> Boolean): List<TableStep> {
        val sortedPlayerIds = mutableSetOf<Uuid>()
        return resolution.steps.map { step ->
            step.events.filterIsInstance<TableStepEvent.HandsSorted>().flatMap { it.playerIds }.filterTo(sortedPlayerIds, sortsHand)
            if (sortedPlayerIds.isEmpty()) step else step.copy(tableState = step.tableState.withOrganizedHands(sortedPlayerIds, module))
        }
    }

    /**
     * 依規則牌序整理指定玩家的手牌。摸牌位上的牌留在原處，輪到他行動時仍是剛摸到的牌。
     *
     * @param playerIds 要整理手牌的玩家。
     * @param module 對局採用的規則模組。
     * @return 整理過的桌況。沒有玩家時原樣回傳。
     */
    private fun TableState.withOrganizedHands(playerIds: Set<Uuid>, module: MahjongRuleModule<*>): TableState = if (playerIds.isEmpty()) {
        this
    } else {
        copy(players = players.map { player -> if (player.id in playerIds) player.copy(hand = player.hand.sortedKeepingDrawn(module)) else player })
    }

    /**
     * 依規則牌序整理立牌，不收進摸牌位上的牌。
     *
     * @param module 對局採用的規則模組。
     * @return 整理過的手牌。
     */
    private fun Hand.sortedKeepingDrawn(module: MahjongRuleModule<*>): Hand = copy(lastDrawn = null).organize(module.tileOrder).copy(lastDrawn = lastDrawn)

    /**
     * 直接成立的和牌必須結束選擇流程、發生在本局結算前、與分數變動一致、贏家已記錄和牌動作，且桌況的階段是
     * 以這些贏家胡牌結束本局，結束本局的流程才能據此收尾。
     *
     * @param game 開著 [decision] 的對局。
     * @param decision 剛收齊或沒有參與者的視窗。
     * @param resolution 規則的處理結果。
     * @param win 規則回報的和牌。
     * @throws RuleContractViolationException 任一條件不成立時。
     */
    private fun requireValidWin(
        game: Game,
        decision: PendingRuleDecision,
        resolution: RuleDecisionResolution,
        win: RuleDecisionWin,
    ) {
        val previousScores = scoresOf(game.tableState)
        val players = resolution.tableState.players
        val valid = game.ruleDecisionWin == null &&
            resolution.nextStep == null &&
            decision.timing != RuleDecisionTiming.ROUND_END &&
            win.scoreDeltas.mapValues { (_, delta) -> delta.toLong() } == players.associate { player -> player.id to (player.score.toLong() - previousScores.getValue(player.id)) } &&
            win.outcome.winnerPlayerIds.all { winnerId ->
                val lastAction = players.firstOrNull { it.id == winnerId }?.actionHistory?.lastOrNull()
                lastAction is GameAction.Tsumo || lastAction is GameAction.Ron
            } &&
            resolution.tableState.turnPhase == TurnPhase.RoundOver(RoundConclusion.Win(win.outcome.winnerPlayerIds))
        if (!valid) {
            throw RuleContractViolationException(
                reasonId = GameAbortReasonIds.RULE_EXECUTION_FAILED,
                diagnostic = "Rule decision win must close the decision before round end, match its score changes, record the winners' win action and conclude the round with that win",
            )
        }
    }

    /**
     * 本局已結算或已掛上收尾流程時，處理結果必須保留同一局與本局的階段。
     *
     * @param previous 處理前的桌況。
     * @param resolved 規則處理後的桌況。
     * @throws RuleContractViolationException 換了局、改變了已結束本局的結束方式，或讓尚未結束的本局結束時。
     */
    private fun requireRoundKept(previous: TableState, resolved: TableState) {
        val previousPhase = previous.turnPhase
        val kept = resolved.id == previous.id &&
            resolved.roundSerial == previous.roundSerial &&
            if (previousPhase is TurnPhase.RoundOver) resolved.turnPhase == previousPhase else resolved.turnPhase !is TurnPhase.RoundOver
        if (!kept) {
            throw RuleContractViolationException(
                reasonId = GameAbortReasonIds.RULE_EXECUTION_FAILED,
                diagnostic = "Rule decisions after the round is settled must keep the round and how it concluded",
            )
        }
    }

    /**
     * 取得每位玩家目前的分數。
     *
     * @param tableState 要讀取的桌況。
     * @return 以玩家識別碼索引的分數。
     */
    private fun scoresOf(tableState: TableState): Map<Uuid, Int> = tableState.players.associate { it.id to it.score }

    /**
     * 需要玩家輸入的步驟必須有時間設定，否則玩家沒有逾時的出路。
     *
     * @param game 目前的對局。
     * @param step 要開啟的步驟。
     * @param module 對局採用的規則模組。
     * @param resolverRegistry 規則提供的選擇流程。
     * @throws RuleContractViolationException 缺少時間設定時。
     */
    private fun requireTimeConfiguration(
        game: Game,
        step: RuleDecisionStep,
        module: MahjongRuleModule<*>,
        resolverRegistry: RuleDecisionResolverRegistry,
    ) {
        if (step.participantPlayerIds.isEmpty() || step.timeSource == RuleDecisionTimeSource.ACTION_TIME) return
        if (resolverRegistry.findDefaultConfig(module.id, game.tableState.config) == null || game.flowConfig.ruleDecision == null) {
            throw RuleContractViolationException(
                reasonId = GameAbortReasonIds.RULE_EXECUTION_FAILED,
                diagnostic = "Rule decision requires a time configuration for player input",
            )
        }
    }
}
