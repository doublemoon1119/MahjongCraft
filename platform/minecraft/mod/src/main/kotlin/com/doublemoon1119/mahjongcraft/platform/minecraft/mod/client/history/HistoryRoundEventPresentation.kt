package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.history

import com.doublemoon1119.mahjongcraft.flow.common.game.history.platform.HistoryFactTypeKeys
import com.doublemoon1119.mahjongcraft.flow.common.game.history.replay.HistoryActionTypeKeys
import com.doublemoon1119.mahjongcraft.flow.common.game.model.WinSettlementDetailEntry
import com.doublemoon1119.mahjongcraft.flow.common.game.model.WinSettlementQuantity
import com.doublemoon1119.mahjongcraft.flow.common.game.model.platform.BuiltInRoundOutcomeIds
import com.doublemoon1119.mahjongcraft.flow.common.game.model.platform.BuiltInRuleEffectIds
import com.doublemoon1119.mahjongcraft.flow.common.game.model.platform.GameAbortReasonIds
import com.doublemoon1119.mahjongcraft.format.protocol.message.HistoryPaymentReasonDto
import com.doublemoon1119.mahjongcraft.format.protocol.message.HistoryReplayFactDto
import com.doublemoon1119.mahjongcraft.format.protocol.message.HistoryReplayTransactionDto
import com.doublemoon1119.mahjongcraft.format.protocol.message.HistoryRoundEventsDto
import com.doublemoon1119.mahjongcraft.format.protocol.message.HistoryRoundOutcomeDto
import com.doublemoon1119.mahjongcraft.format.protocol.message.HistoryWinDetailFieldDto
import com.doublemoon1119.mahjongcraft.format.protocol.message.HistoryWinDetailQuantityDto
import com.doublemoon1119.mahjongcraft.format.protocol.message.HistoryWinDetailValueDto
import com.doublemoon1119.mahjongcraft.format.protocol.model.RuleDecisionTimingDto
import com.doublemoon1119.mahjongcraft.format.protocol.model.TileFaceViewDto
import com.doublemoon1119.mahjongcraft.logic.module.PublicPlayerIndicator
import com.doublemoon1119.mahjongcraft.logic.table.BuiltInMatchEndReasonIds
import com.doublemoon1119.mahjongcraft.logic.table.RoundCompletionClassification
import com.doublemoon1119.mahjongcraft.logic.table.RoundConclusion
import com.doublemoon1119.mahjongcraft.platform.minecraft.action.GameActionVocabularyRegistry
import com.doublemoon1119.mahjongcraft.platform.minecraft.action.MinecraftKanActionTokenKeys
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.action.v0.GameActionReplayMarker
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.event.v0.MinecraftMatchAbortReasonIds
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.settlement.v0.EntryEmphasis
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.settlement.v0.PresentationFieldId
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.settlement.v0.StandardWinSettlementLayout
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.text.v0.BuiltInRuleWordingIds
import com.doublemoon1119.mahjongcraft.platform.minecraft.decision.RuleDecisionDisplayNameRegistry
import com.doublemoon1119.mahjongcraft.platform.minecraft.history.HistoryReplayMarkerClassifier
import com.doublemoon1119.mahjongcraft.platform.minecraft.history.HistoryTileSetAsideDisplayRegistry
import com.doublemoon1119.mahjongcraft.platform.minecraft.history.MinecraftHistoryScreenKeys
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.panel.PublicPlayerIndicatorTextResolver
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.settlement.SettlementPaymentBreakdown
import com.doublemoon1119.mahjongcraft.platform.minecraft.settlement.ExhaustiveDrawReasonDisplayNameRegistry
import com.doublemoon1119.mahjongcraft.platform.minecraft.settlement.RoundOutcomeDisplayNameRegistry
import com.doublemoon1119.mahjongcraft.platform.minecraft.settlement.WinSettlementPresentationTemplateRegistry
import com.doublemoon1119.mahjongcraft.platform.minecraft.settlement.detailTextFormatter
import com.doublemoon1119.mahjongcraft.platform.minecraft.text.MinecraftMessageKeys
import com.doublemoon1119.mahjongcraft.platform.minecraft.text.RuleWordingRegistry
import com.doublemoon1119.mahjongcraft.platform.minecraft.text.minecraftAbortReasonTranslationKey
import net.minecraft.ChatFormatting
import net.minecraft.network.chat.Component
import kotlin.math.sign
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.action.v0.BuiltInGameActionIds as MinecraftBuiltInGameActionIds

/**
 * 將已驗證的單局歷史 DTO 轉成畫面可直接使用的事件呈現模型。
 *
 * 這個 presenter 只負責把安全 DTO 映射成文字、玩家座位與牌面參照。不重新判定規則，也不改變事件順序。
 *
 * @property actionVocabulary 動作 ID 的規則專屬顯示名稱來源。
 * @property exhaustiveDrawReasons 流局原因 ID 的顯示名稱與玩家結算身分用語來源。
 * @property roundOutcomes 規則特殊本局結果的顯示名稱來源。
 * @property ruleDecisionNames 規則選擇選項的顯示名稱來源。
 * @property setAsideDisplays 移出牌區標題與換牌用語來源。
 * @property ruleWordings 依規則選擇共用文字說法的來源。
 * @property indicatorTexts 規則自訂的玩家結算狀態與收付原因的文字來源。
 */
internal class HistoryRoundEventPresenter(
    private val actionVocabulary: GameActionVocabularyRegistry,
    private val exhaustiveDrawReasons: ExhaustiveDrawReasonDisplayNameRegistry,
    private val roundOutcomes: RoundOutcomeDisplayNameRegistry,
    private val ruleDecisionNames: RuleDecisionDisplayNameRegistry,
    private val setAsideDisplays: HistoryTileSetAsideDisplayRegistry,
    private val ruleWordings: RuleWordingRegistry,
    private val indicatorTexts: PublicPlayerIndicatorTextResolver,
) {
    /** 回放標記分類，與事件文字共用同一份動作用語。 */
    private val markerClassifier = HistoryReplayMarkerClassifier(actionVocabulary)

    /**
     * 依序取得各筆交易在回放時的標記種類，見 [HistoryReplayMarkerClassifier.markersOf]。
     *
     * @param ruleId 對局摘要中的規則模組 ID。
     * @param transactions 依發生順序排列的牌譜交易。
     * @return 與 [transactions] 一一對應的標記種類。不需要標記時為 null。
     */
    fun replayMarkers(ruleId: String?, transactions: List<HistoryReplayTransactionDto>): List<GameActionReplayMarker?> = markerClassifier.markersOf(ruleId, transactions)

    /**
     * 將單局事件轉換為保留原始順序的呈現模型。
     *
     * 規則選擇步驟的結果已由換牌紀錄說明時，步驟的開始改用換牌用語（例如「開始補花」），自動完成不再列出。
     * 已由玩家的選擇說明時，步驟的開始與自動完成都不再列出。省略後交易沒有任何內容時，保留原本的事實，
     * 讓每筆交易都有內容、交易編號維持連續。
     *
     * @param events 已通過客戶端驗證的單局事件資料。
     * @param ruleId 對局摘要中的規則模組 ID。未提供時使用中立預設用語。
     * @return 可交給單局畫面分頁與卡片 renderer 使用的呈現模型。
     */
    fun present(events: HistoryRoundEventsDto, ruleId: String?): HistoryRoundPresentation {
        val choiceSteps = ruleDecisionSteps(events) { _, decision -> choiceLabelKey(ruleId, decision) != null }
        val replacementSteps = ruleDecisionSteps(events) { transaction, _ -> transaction.facts.any { it is HistoryReplayFactDto.TileReplacementRound } } - choiceSteps
        val identitySeats = events.identity.players.map { it.initialSeatIndex }
        return HistoryRoundPresentation(
            ruleId = ruleId,
            roundNumber = events.roundNumber,
            nextTransactionIndex = events.nextTransactionIndex,
            transactions = events.transactions.map { transaction ->
                val shown = transaction.facts.filterNot { fact ->
                    fact is HistoryReplayFactDto.RuleDecision &&
                        fact.isStepBookkeeping() &&
                        (fact.stepKey() in choiceSteps || (fact.stepKey() in replacementSteps && fact.typeKey != HistoryFactTypeKeys.RULE_DECISION_STARTED))
                }.ifEmpty { transaction.facts }
                HistoryTransactionPresentation(
                    index = transaction.index,
                    occurredAtEpochMillis = transaction.occurredAtEpochMillis,
                    isOpening = transaction.isOpening,
                    facts = shown.map { fact -> fact.present(events.tileCatalog, identitySeats, ruleId, replacementSteps) },
                )
            },
        )
    }

    /**
     * 找出符合條件的規則選擇事實所屬的步驟。
     *
     * @param events 單局事件資料。
     * @param matches 依事實所在的交易與事實本身判斷。
     * @return 這些步驟的識別。
     */
    private fun ruleDecisionSteps(
        events: HistoryRoundEventsDto,
        matches: (HistoryReplayTransactionDto, HistoryReplayFactDto.RuleDecision) -> Boolean,
    ): Set<RuleDecisionStepKey> = events.transactions.flatMap { transaction ->
        transaction.facts.filterIsInstance<HistoryReplayFactDto.RuleDecision>().filter { matches(transaction, it) }.map { it.stepKey() }
    }.toSet()

    /** 開始或自動完成這類只標示流程位置的規則選擇事實。 */
    private fun HistoryReplayFactDto.RuleDecision.isStepBookkeeping(): Boolean = typeKey != HistoryFactTypeKeys.RULE_DECISION_SUBMITTED

    /** 同一局內識別一個規則選擇步驟。 */
    private fun HistoryReplayFactDto.RuleDecision.stepKey(): RuleDecisionStepKey = RuleDecisionStepKey(timing, stepId, stepIndex)

    /**
     * 玩家提交的選擇以動作或選項名稱顯示時使用的翻譯 key。
     *
     * 選了代表跳過的選項時使用規則的跳過用語。其他選項依序查動作用語與規則選擇選項名稱。
     *
     * @param ruleId 對局規則模組 ID。
     * @param fact 規則選擇事實。
     * @return 翻譯 key。不是玩家選擇或查無名稱時為 null。
     */
    private fun choiceLabelKey(ruleId: String?, fact: HistoryReplayFactDto.RuleDecision): String? {
        if (fact.typeKey != HistoryFactTypeKeys.RULE_DECISION_SUBMITTED || fact.actorSeat == null) return null
        if (fact.passed) return actionVocabulary.find(ruleId, MinecraftBuiltInGameActionIds.PASS)?.labelKey
        val optionId = fact.optionId ?: return null
        return actionVocabulary.find(ruleId, optionId)?.labelKey ?: ruleDecisionNames.find(optionId)
    }

    /**
     * 會產生換牌紀錄的規則選擇步驟開始時的文字。
     *
     * @param ruleId 對局規則模組 ID。
     * @return 例如「開始補花」。規則沒有登記用語時為「開始換牌」。
     */
    private fun replacementStartText(ruleId: String?): Component = Component.translatable(MinecraftHistoryScreenKeys.ROUND_REPLACEMENT_STARTED, replacementName(ruleId))

    /**
     * 規則登記的換牌用語。
     *
     * @param ruleId 對局規則模組 ID。
     * @return 例如「補花」。規則沒有登記時為中立的「換牌」。
     */
    private fun replacementName(ruleId: String?): Component = Component.translatable(setAsideDisplays.findReplacementName(ruleId) ?: MinecraftHistoryScreenKeys.ROUND_REPLACEMENT)

    /**
     * 換牌紀錄的標題。局首逐輪換牌帶輪次，牌局中的換牌只顯示用語。
     *
     * @param fact 一輪換牌結果。
     * @param ruleId 對局規則模組 ID。
     * @return 例如「第 1 輪補花」或「補花」。
     */
    private fun replacementText(fact: HistoryReplayFactDto.TileReplacementRound, ruleId: String?): Component {
        val name = replacementName(ruleId)
        return if (fact.timing == RuleDecisionTimingDto.ROUND_START) Component.translatable(MinecraftHistoryScreenKeys.ROUND_REPLACEMENT_ROUND, fact.round, name) else name
    }

    /**
     * 將單一語意事實映射成呈現模型。
     *
     * @param tileCatalog 目前回覆可解析的牌目錄。
     * @param identitySeats 對局身份中的所有座位索引。
     * @param ruleId 對局規則模組 ID。
     * @param replacementSteps 結果由換牌紀錄說明的規則選擇步驟。這些步驟的開始改用換牌用語。
     * @return 單一事實的呈現資料。
     */
    private fun HistoryReplayFactDto.present(
        tileCatalog: List<TileFaceViewDto>,
        identitySeats: List<Int>,
        ruleId: String?,
        replacementSteps: Set<RuleDecisionStepKey>,
    ): HistoryFactPresentation = (
        when (this) {
            is HistoryReplayFactDto.KnownAction -> HistoryFactPresentation(
                source = this,
                text = actionText(ruleId, actionType, extensionTypeId),
                actorSeat = actorSeat,
                directTiles = tiles(tileCatalog, directTiles),
                revealedTiles = tiles(tileCatalog, revealedTiles),
                outcome = null,
            )

            is HistoryReplayFactDto.ActionScored -> HistoryFactPresentation(
                source = this,
                text = when {
                    potDeposit > 0 -> Component.translatable(
                        MinecraftHistoryScreenKeys.ROUND_ACTION_SCORED_POT_DEPOSIT,
                        indicatorTexts.resolve(PublicPlayerIndicator(reasonId)).first,
                        actionText(ruleId, actionType, extensionTypeId),
                        potDeposit,
                    )
                    potDeposit < 0 -> Component.translatable(
                        MinecraftHistoryScreenKeys.ROUND_ACTION_SCORED_POT_WITHDRAWAL,
                        indicatorTexts.resolve(PublicPlayerIndicator(reasonId)).first,
                        actionText(ruleId, actionType, extensionTypeId),
                        -potDeposit.toLong(),
                    )
                    else -> Component.translatable(
                        MinecraftHistoryScreenKeys.ROUND_ACTION_SCORED,
                        indicatorTexts.resolve(PublicPlayerIndicator(reasonId)).first,
                        actionText(ruleId, actionType, extensionTypeId),
                    )
                },
                actorSeat = actorSeat,
                directTiles = emptyList(),
                revealedTiles = emptyList(),
                outcome = null,
                scoreChanges = scoreDeltasBySeat.toSortedMap(),
            )

            is HistoryReplayFactDto.Reaction -> HistoryFactPresentation(
                source = this,
                text = Component.translatable(
                    MinecraftHistoryScreenKeys.ROUND_REACTION,
                    actionType?.let { actionText(ruleId, it, null) } ?: Component.translatable(MinecraftHistoryScreenKeys.ROUND_REACTION_NONE),
                ),
                actorSeat = resolvedActorSeat,
                directTiles = emptyList(),
                revealedTiles = emptyList(),
                outcome = null,
            )

            is HistoryReplayFactDto.RuleDecision -> HistoryFactPresentation(
                source = this,
                text = choiceLabelKey(ruleId, this)?.let(Component::translatable)
                    ?: replacementStartText(ruleId).takeIf { typeKey == HistoryFactTypeKeys.RULE_DECISION_STARTED && stepKey() in replacementSteps }
                    ?: namedStepText(this)
                    ?: Component.translatable(
                        MinecraftHistoryScreenKeys.RULE_DECISION,
                        Component.translatable(MinecraftHistoryScreenKeys.RULE_DECISION_STEP, stepIndex + 1),
                        ruleDecisionText(typeKey, nextStepId),
                    ),
                actorSeat = actorSeat,
                directTiles = emptyList(),
                revealedTiles = emptyList(),
                outcome = null,
            )

            is HistoryReplayFactDto.TileReplacementRound -> HistoryFactPresentation(
                source = this,
                text = replacementText(this, ruleId),
                actorSeat = null,
                directTiles = emptyList(),
                revealedTiles = emptyList(),
                outcome = null,
                seatLines = removals.map { removal -> HistorySeatLinePresentation(removal.seat, tiles(tileCatalog, removal.tiles)) },
            )

            is HistoryReplayFactDto.DiceRolled -> HistoryFactPresentation(
                source = this,
                text = Component.translatable(
                    MinecraftHistoryScreenKeys.ROUND_EVENT_DICE_ROLLED,
                    rollIndex + 1,
                    dice.joinToString(" + "),
                ),
                actorSeat = actorSeat,
                directTiles = emptyList(),
                revealedTiles = emptyList(),
                outcome = null,
            )

            is HistoryReplayFactDto.Completion -> HistoryFactPresentation(
                source = this,
                text = when (typeKey) {
                    HistoryFactTypeKeys.MATCH_COMPLETED -> Component.translatable(MinecraftHistoryScreenKeys.ROUND_MATCH_COMPLETION, outcome?.let { outcomeText(it.reasonId, ruleId) } ?: Component.translatable(MinecraftHistoryScreenKeys.ROUND_OUTCOME_OTHER))
                    HistoryFactTypeKeys.MATCH_ABORTED -> Component.translatable(MinecraftHistoryScreenKeys.ROUND_MATCH_ABORTED, outcome?.let { outcomeText(it.reasonId, ruleId) } ?: Component.translatable(MinecraftHistoryScreenKeys.ROUND_OUTCOME_OTHER))
                    HistoryFactTypeKeys.WIN_SETTLED -> Component.translatable(MinecraftHistoryScreenKeys.ROUND_WIN_SETTLEMENT, outcome?.let { outcomeText(it.reasonId, ruleId) } ?: Component.translatable(MinecraftHistoryScreenKeys.ROUND_OUTCOME_OTHER))
                    HistoryFactTypeKeys.ROUND_TOTAL_SETTLED -> Component.translatable(MinecraftHistoryScreenKeys.REPLAY_SETTLEMENT_ROUND_END)
                    else -> completionText(outcome, ruleId)
                },
                actorSeat = null,
                directTiles = emptyList(),
                revealedTiles = emptyList(),
                // 整局合計只在結算卡片的合計頁列出，不當成一筆結算。
                outcome = outcome
                    ?.takeUnless { typeKey == HistoryFactTypeKeys.MATCH_ABORTED || typeKey == HistoryFactTypeKeys.ROUND_TOTAL_SETTLED }
                    ?.let { result -> result.toPresentation(identitySeats, completionOutcomeText(result, ruleId)) },
            )
            is HistoryReplayFactDto.WinContinuation -> HistoryFactPresentation(
                source = this,
                text = eventText(typeKey),
                actorSeat = null,
                directTiles = emptyList(),
                revealedTiles = emptyList(),
                outcome = null,
            )
            is HistoryReplayFactDto.RuleEffect -> HistoryFactPresentation(
                source = this,
                text = Component.translatable(MinecraftHistoryScreenKeys.ROUND_RULE_EFFECT, outcomeText(reasonId, ruleId)),
                actorSeat = null,
                directTiles = emptyList(),
                revealedTiles = emptyList(),
                outcome = outcome?.let { it.toPresentation(identitySeats, outcomeText(it.reasonId, ruleId)) },
            )
            is HistoryReplayFactDto.Opaque -> HistoryFactPresentation(
                source = this,
                text = eventText(typeKey),
                actorSeat = actorSeat,
                directTiles = tiles(tileCatalog, directTiles),
                revealedTiles = tiles(tileCatalog, revealedTiles),
                outcome = null,
            )
        }
        ).copy(identifiers = identifiers())

    /**
     * 收集僅供 tooltip 查閱的格式識別碼，不放進玩家可見摘要。
     *
     * @return 保留順序且去除重複的識別碼。
     */
    private fun HistoryReplayFactDto.identifiers(): List<String> = (
        listOf(typeKey) + when (this) {
            is HistoryReplayFactDto.KnownAction -> listOfNotNull(actionType, extensionTypeId)
            is HistoryReplayFactDto.ActionScored -> listOfNotNull(actionType, extensionTypeId, reasonId)
            is HistoryReplayFactDto.Reaction -> listOfNotNull(actionType)
            is HistoryReplayFactDto.RuleDecision -> listOfNotNull(stepId, optionId, nextStepId)
            is HistoryReplayFactDto.TileReplacementRound -> emptyList()
            is HistoryReplayFactDto.DiceRolled -> emptyList()
            is HistoryReplayFactDto.Completion -> listOfNotNull(outcome?.reasonId, outcome?.classification)
            is HistoryReplayFactDto.WinContinuation -> emptyList()
            is HistoryReplayFactDto.RuleEffect -> listOfNotNull(reasonId, outcome?.reasonId, outcome?.classification)
            is HistoryReplayFactDto.Opaque -> emptyList()
        }
        ).distinct()

    /**
     * 內建流程事實的玩家用語。未知擴充只使用通用文字。
     *
     * @param typeKey 保存的事實種類。
     * @return 不包含格式 ID 的玩家用語。
     */
    private fun eventText(typeKey: String): Component = Component.translatable(
        when (typeKey) {
            HistoryFactTypeKeys.WIN_CONTINUATION_RESOLVED -> MinecraftHistoryScreenKeys.ROUND_EVENT_WIN_CONTINUATION
            HistoryFactTypeKeys.RETURNED_TO_ROOM -> MinecraftHistoryScreenKeys.ROUND_EVENT_RETURNED_TO_ROOM
            HistoryFactTypeKeys.MATCH_STARTED -> MinecraftHistoryScreenKeys.ROUND_EVENT_MATCH_STARTED
            HistoryFactTypeKeys.ROUND_STARTED -> MinecraftHistoryScreenKeys.ROUND_EVENT_ROUND_STARTED
            else -> MinecraftHistoryScreenKeys.ROUND_UNKNOWN_FACT
        },
    )

    /**
     * 以規則登記的步驟名稱描述規則選擇狀態，例如「開始換三張」「換三張完成，接著定缺」。
     *
     * - 自動完成後還有下一步、但下一步沒有登記名稱時，仍說明接續下一個步驟，例如「換三張完成，接續下一個選擇步驟」。
     * - 規則替步驟登記了完成文字時，沒有下一步的自動完成直接用該文字，例如「和牌後繼續本局」。
     *
     * @param fact 規則選擇事實。
     * @return 本地化文字。規則沒有登記這個步驟的名稱，或事實種類未知時為 null。
     */
    private fun namedStepText(fact: HistoryReplayFactDto.RuleDecision): Component? {
        val stepName = ruleDecisionNames.find(fact.stepId)?.let(Component::translatable) ?: return null
        return when (fact.typeKey) {
            HistoryFactTypeKeys.RULE_DECISION_STARTED -> Component.translatable(MinecraftHistoryScreenKeys.RULE_DECISION_NAMED_STARTED, stepName)
            HistoryFactTypeKeys.RULE_DECISION_SUBMITTED -> Component.translatable(MinecraftHistoryScreenKeys.RULE_DECISION_NAMED_SUBMITTED, stepName)
            HistoryFactTypeKeys.RULE_DECISION_AUTOMATIC_RESOLVED -> when (val nextStepId = fact.nextStepId) {
                null -> ruleDecisionNames.findHistoryCompleted(fact.stepId)?.let(Component::translatable)
                    ?: Component.translatable(MinecraftHistoryScreenKeys.RULE_DECISION_NAMED_COMPLETED, stepName)
                else -> ruleDecisionNames.find(nextStepId)
                    ?.let { next -> Component.translatable(MinecraftHistoryScreenKeys.RULE_DECISION_NAMED_NEXT, stepName, Component.translatable(next)) }
                    ?: Component.translatable(MinecraftHistoryScreenKeys.RULE_DECISION_NAMED_NEXT_UNNAMED, stepName)
            }
            else -> null
        }
    }

    /**
     * 依記錄種類描述規則選擇狀態，不將尚未開始推進的事件誤判為準備完成。
     *
     * @param typeKey 保存的規則選擇事實種類。
     * @param nextStepId 自動處理後的下一步識別碼。開始／提交事實不以此欄位推斷完成。
     * @return 本地化規則選擇狀態。
     */
    private fun ruleDecisionText(typeKey: String, nextStepId: String?): Component = Component.translatable(
        when (typeKey) {
            HistoryFactTypeKeys.RULE_DECISION_STARTED -> MinecraftHistoryScreenKeys.RULE_DECISION_STARTED
            HistoryFactTypeKeys.RULE_DECISION_SUBMITTED -> MinecraftHistoryScreenKeys.RULE_DECISION_SUBMITTED
            HistoryFactTypeKeys.RULE_DECISION_AUTOMATIC_RESOLVED -> if (nextStepId == null) MinecraftHistoryScreenKeys.RULE_DECISION_NONE else MinecraftHistoryScreenKeys.RULE_DECISION_NEXT
            else -> MinecraftHistoryScreenKeys.ROUND_UNKNOWN_FACT
        },
    )

    /**
     * 將保存的結算分類轉成玩家用語，未知分類的原值由事實 tooltip 保留。
     *
     * @param classification 保存的分類名稱。
     * @return 本地化分類。
     */
    fun classificationText(classification: String): Component = Component.translatable(
        when (classification) {
            RoundCompletionClassification.WIN.name -> MinecraftHistoryScreenKeys.ROUND_CLASSIFICATION_WIN
            RoundCompletionClassification.EXHAUSTIVE_DRAW.name -> MinecraftHistoryScreenKeys.ROUND_CLASSIFICATION_EXHAUSTIVE_DRAW
            RoundCompletionClassification.WALL_EXHAUSTED_AFTER_WINS.name -> MinecraftHistoryScreenKeys.ROUND_CLASSIFICATION_WALL_EXHAUSTED_AFTER_WINS
            RoundCompletionClassification.ABORTIVE_DRAW.name -> MinecraftHistoryScreenKeys.ROUND_CLASSIFICATION_ABORTIVE_DRAW
            RoundCompletionClassification.EXTENSION.name -> MinecraftHistoryScreenKeys.ROUND_CLASSIFICATION_EXTENSION
            RoundCompletionClassification.FORCED_END.name -> MinecraftHistoryScreenKeys.ROUND_CLASSIFICATION_FORCED_END
            else -> MinecraftHistoryScreenKeys.ROUND_CLASSIFICATION_OTHER
        },
    )

    /**
     * 將單次權威分數差轉成具正負號與柔和配色的文字，不由絕對分數推測差額。
     *
     * @param change 該次交易前後分數差。
     * @return 可附加於玩家分數列的差額文字。
     */
    fun scoreChangeText(change: Int): Component = scoreChangeText(change.toLong())

    /**
     * 將分數差轉成具正負號與柔和配色的文字，例如整局合計跨多筆結算的分數差。
     *
     * @param change 分數差。
     * @return 可附加於玩家分數列的差額文字。
     */
    fun scoreChangeText(change: Long): Component = Component.literal(
        when {
            change > 0 -> "+$change"
            change < 0 -> "−${-change}"
            else -> "±0"
        },
    ).withStyle { it.withColor(scoreChangeColor(change.sign)) }

    /**
     * 解析已保存的玩家結算身分。流局原因有登記結算身分用語時（例如日麻一般荒牌流局的聽牌與未聽）使用該用語，
     * 否則得分的玩家顯示通用的「受益」。
     *
     * @param outcome 本次結算呈現資料。
     * @param row 玩家結算列。
     * @return 可翻譯的身分文字。沒有身分時為 null。
     */
    fun settlementStatusText(outcome: HistoryOutcomePresentation, row: HistoryOutcomeRowPresentation): Component? {
        val labels = outcome.reasonId
            .takeIf { outcome.classification in WALL_EXHAUSTION_CLASSIFICATIONS }
            ?.let(exhaustiveDrawReasons::findSettlementStatusLabels)
        return when {
            row.statusId != null -> indicatorTexts.resolve(PublicPlayerIndicator(row.statusId)).let { (text, argb) ->
                text.copy().withStyle { it.withColor(argb and 0xFFFFFF) }
            }
            // 先前已和牌而離場的玩家（例如血流成河）不參與流局查驗，不標聽牌與否。
            labels != null && row.seatIndex in outcome.earlierWinnerSeats -> null
            labels != null -> Component.translatable(
                if (row.beneficiary) labels.beneficiaryTranslationKey else labels.othersTranslationKey,
            ).withStyle { it.withColor(0xFFE08A) }
            row.beneficiary -> Component.translatable(MinecraftHistoryScreenKeys.ROUND_BENEFICIARY)
            else -> null
        }
    }

    /**
     * 玩家這次因各原因收付的分數，每項一行，與結算面板的明細相同，例如「• 查大叫 −16」與「• 退槓錢 +4」。
     *
     * - 依規則的結算順序排列。
     * - 同一原因、同方向的多筆合成一行，原因名稱後標出筆數，例如整局合計時兩次和牌的收入。
     *
     * @param reasons 依結算順序排列的原因與金額。
     * @return 每項一行。沒有原因時為空。
     */
    fun paymentReasonLines(reasons: List<HistoryPaymentReasonDto>): List<Component> = SettlementPaymentBreakdown.mergedReasons(reasons.map { it.reasonId to it.amount }).map { merged ->
        val (label, argb) = indicatorTexts.resolve(PublicPlayerIndicator(merged.reasonId))
        val line = HistoryCardStyle.SEAT_LINE_BULLET.copy().append(label.copy().withStyle { it.withColor(argb and 0xFFFFFF) })
        if (merged.count > 1) line.append(" ×${merged.count}")
        line.append(" ").append(scoreChangeText(merged.amount))
    }

    /**
     * 取得分數變化的柔和文字色。
     *
     * @param change 該次交易前後分數差。
     * @return RGB 配色。
     */
    fun scoreChangeColor(change: Int): Int = when {
        change > 0 -> 0x91c998
        change < 0 -> 0xde9696
        else -> 0xaaaaaa
    }

    /**
     * 將規則提供的詳情語意值轉為文字列。顯示文字由該欄位登記的格式化器決定。
     *
     * @param fieldId 已驗證的明細欄位識別碼。
     * @param value 保存且已驗證的數值或條目資料。牌面詳情由牌面 renderer 處理。
     * @param templates 正式結算模板註冊表。
     * @return 依保存順序排列的文字列。
     */
    fun detailText(fieldId: String, value: HistoryWinDetailValueDto, templates: WinSettlementPresentationTemplateRegistry): List<Component> {
        val formatter = templates.detailTextFormatter(fieldId)
        return when (value) {
            is HistoryWinDetailValueDto.Quantities -> formatter.quantities(value.quantities.map { it.toQuantity() }).let { text ->
                listOf(Component.translatable(text.translationKey, *text.arguments.toTypedArray()))
            }
            is HistoryWinDetailValueDto.Entries -> formatter.entries(
                entries = value.entries.map {
                    WinSettlementDetailEntry(
                        id = it.id,
                        quantity = it.quantity?.toQuantity(),
                        nameQuantity = it.nameQuantity?.toQuantity(),
                        appliesToSomePayersOnly = it.appliesToSomePayersOnly,
                    )
                },
            ).entries.map { entry ->
                val name = entry.translationArgument?.let { Component.translatable(entry.translationKey, it) } ?: Component.translatable(entry.translationKey)
                // 只適用於部分付款者的條目沿用結算面板的顏色，讓紀錄與面板的意思一致。
                val text = if (entry.emphasis == EntryEmphasis.CONDITIONAL) {
                    name.withStyle { it.withColor(StandardWinSettlementLayout.CONDITIONAL_ARGB and 0xFFFFFF) }
                } else {
                    name
                }
                val trailing = entry.trailingTranslationKey?.let { key ->
                    entry.trailingTranslationArgument?.let { Component.translatable(key, it) } ?: Component.translatable(key)
                } ?: entry.trailingText.takeIf(String::isNotBlank)?.let(Component::literal)
                trailing?.let { text.append(" • ").append(it.copy().withStyle(ChatFormatting.GRAY)) } ?: text
            }
            is HistoryWinDetailValueDto.TileFaces -> emptyList()
        }
    }

    /**
     * 依對局規則使用的模板取得欄位標題，不推測未知規則的欄位語意。
     *
     * @param ruleId 對局規則模組 ID。未知時為 null。
     * @param fieldId 已驗證的明細欄位識別碼。
     * @param templates 正式結算模板註冊表。
     * @return 本地化標題。沒有對應模板或標題時為 null。
     */
    fun detailLabel(ruleId: String?, fieldId: String, templates: WinSettlementPresentationTemplateRegistry): Component? = ruleId
        ?.let(templates::findTemplateForRule)?.detailFieldLabelKeys?.get(PresentationFieldId(fieldId))?.let(Component::translatable)

    /**
     * 欄位是否只列出贏家自己桌前的公開牌。牌譜已在贏家牌組旁畫出這些牌時不再重複列出。
     *
     * @param ruleId 對局規則模組 ID。未知時為 null。
     * @param fieldId 已驗證的明細欄位識別碼。
     * @param templates 正式結算模板註冊表。
     * @return 對應模板宣告此欄位時為 true。沒有對應模板時為 false。
     */
    fun isWinnerTileDetailField(ruleId: String?, fieldId: String, templates: WinSettlementPresentationTemplateRegistry): Boolean = ruleId
        ?.let(templates::findTemplateForRule)?.winnerTileDetailFields?.contains(PresentationFieldId(fieldId)) == true

    /** 將網路 DTO 的有單位數值還原為語意值。 */
    private fun HistoryWinDetailQuantityDto.toQuantity(): WinSettlementQuantity = WinSettlementQuantity(unitId, amount)

    /**
     * 將動作 ID 解析成規則化顯示文字。未知 ID 使用通用玩家用語。
     *
     * @param ruleId 對局規則模組 ID。
     * @param actionType 保存格式中的動作種類。
     * @param extensionTypeId 擴充動作 ID。一般動作為 null。
     * @return 動作顯示文字。
     */
    private fun actionText(ruleId: String?, actionType: String, extensionTypeId: String?): Component {
        when (actionType) {
            HistoryActionTypeKeys.KAN -> return Component.translatable(requireNotNull(ruleWordings.find(ruleId, BuiltInRuleWordingIds.HISTORY_KAN)) { "Kan has a built-in wording" })
            HistoryActionTypeKeys.DRAW -> return Component.translatable(MinecraftHistoryScreenKeys.ROUND_ACTION_DRAW)
            HistoryActionTypeKeys.EXHAUSTIVE_DRAW -> return Component.translatable(MinecraftHistoryScreenKeys.ROUND_CLASSIFICATION_EXHAUSTIVE_DRAW)
            HistoryActionTypeKeys.GAME_STARTED -> return Component.translatable(MinecraftHistoryScreenKeys.ROUND_ACTION_GAME_STARTED)
            HistoryActionTypeKeys.ROUND_STARTED -> return Component.translatable(MinecraftHistoryScreenKeys.ROUND_ACTION_ROUND_STARTED)
            HistoryActionTypeKeys.MATCH_ENDED -> return Component.translatable(MinecraftHistoryScreenKeys.ROUND_ACTION_MATCH_ENDED)
            HistoryActionTypeKeys.DICE_ROLLED -> return Component.translatable(MinecraftHistoryScreenKeys.ROUND_ACTION_DICE_ROLLED)
        }
        val actionId = normalizeActionId(actionType, extensionTypeId)
        val translationKey = actionVocabulary.find(ruleId, actionId)?.labelKey
            ?: exhaustiveDrawReasons.find(actionId)
        return Component.translatable(translationKey ?: MinecraftHistoryScreenKeys.ROUND_ACTION_OTHER)
    }

    /**
     * 單局完成事件的文字。有人胡過後牌牆摸完只列原因，分類由結果卡片列出；其他結束方式同時列出原因與分類。
     *
     * @param outcome 單局結果。沒有時為 null。
     * @param ruleId 對局採用的規則 ID。
     * @return 事件文字。
     */
    private fun completionText(outcome: HistoryRoundOutcomeDto?, ruleId: String?): Component = when {
        outcome == null -> Component.translatable(
            MinecraftHistoryScreenKeys.ROUND_COMPLETION,
            Component.translatable(MinecraftHistoryScreenKeys.ROUND_OUTCOME_OTHER),
            "—",
        )
        outcome.classification == RoundCompletionClassification.WALL_EXHAUSTED_AFTER_WINS.name ->
            Component.translatable(MinecraftHistoryScreenKeys.ROUND_COMPLETION_REASON_ONLY, completionOutcomeText(outcome, ruleId))
        else -> Component.translatable(
            MinecraftHistoryScreenKeys.ROUND_COMPLETION,
            completionOutcomeText(outcome, ruleId),
            outcome.classification?.let(::classificationText) ?: "—",
        )
    }

    /**
     * 局完成的結果文字：胡牌後摸完牌牆時固定為「牌牆摸完」，其餘依結算原因，見 [outcomeText]。
     *
     * @param outcome 保存的結算結果。
     * @param ruleId 對局規則模組 ID。
     * @return 結果顯示文字。
     */
    private fun completionOutcomeText(outcome: HistoryRoundOutcomeDto, ruleId: String?): Component = if (outcome.classification == RoundCompletionClassification.WALL_EXHAUSTED_AFTER_WINS.name) {
        Component.translatable(MinecraftMessageKeys.ROUND_OUTCOME_WALL_EXHAUSTED)
    } else {
        outcomeText(outcome.reasonId, ruleId)
    }

    /**
     * 將結算原因解析成規則提供的文字，未知原因使用通用玩家用語。
     *
     * @param reasonId 結算原因 ID。
     * @param ruleId 對局規則模組 ID。
     * @return 結算原因顯示文字。
     */
    private fun outcomeText(reasonId: String, ruleId: String?): Component = when (reasonId) {
        BuiltInRoundOutcomeIds.TSUMO -> Component.translatable(requireNotNull(actionVocabulary.find(ruleId, MinecraftBuiltInGameActionIds.TSUMO)) { "Tsumo has a built-in label" }.labelKey)
        BuiltInRoundOutcomeIds.RON -> Component.translatable(requireNotNull(actionVocabulary.find(ruleId, MinecraftBuiltInGameActionIds.RON)) { "Ron has a built-in label" }.labelKey)
        RoundConclusion.ForcedEnd.OUTCOME_ID -> Component.translatable(MinecraftHistoryScreenKeys.ROUND_CLASSIFICATION_FORCED_END)
        BuiltInRuleEffectIds.WON_TILE_SET_ASIDE -> Component.translatable(MinecraftHistoryScreenKeys.ROUND_EFFECT_WON_TILE_SET_ASIDE)
        BuiltInMatchEndReasonIds.SCHEDULE_COMPLETED -> Component.translatable(MinecraftHistoryScreenKeys.ROUND_OUTCOME_SCHEDULE_COMPLETED)
        BuiltInMatchEndReasonIds.TARGET_SCORE_REACHED -> Component.translatable(MinecraftHistoryScreenKeys.ROUND_OUTCOME_TARGET_SCORE_REACHED)
        BuiltInMatchEndReasonIds.EXTRA_ROUND_LIMIT_REACHED -> Component.translatable(MinecraftHistoryScreenKeys.ROUND_OUTCOME_EXTRA_ROUND_LIMIT_REACHED)
        BuiltInMatchEndReasonIds.PLAYER_BUSTED -> Component.translatable(MinecraftHistoryScreenKeys.ROUND_OUTCOME_PLAYER_BUSTED)
        BuiltInMatchEndReasonIds.PLAYERS_INACTIVE -> Component.translatable(MinecraftHistoryScreenKeys.ROUND_OUTCOME_PLAYERS_INACTIVE)
        MinecraftMatchAbortReasonIds.TABLE_MISSING -> Component.translatable(MinecraftHistoryScreenKeys.ROUND_ABORT_REASON_TABLE_MISSING)
        MinecraftMatchAbortReasonIds.TABLE_BROKEN_BY_PLAYER -> Component.translatable(MinecraftHistoryScreenKeys.ROUND_ABORT_REASON_TABLE_BROKEN_BY_PLAYER)
        GameAbortReasonIds.MISSING_WIN_SETTLEMENT,
        GameAbortReasonIds.MISSING_DRAW_SETTLEMENT,
        GameAbortReasonIds.INVALID_PROGRESSION,
        GameAbortReasonIds.AUTOMATIC_DECISION_FAILED,
        GameAbortReasonIds.RULE_EXECUTION_FAILED,
        GameAbortReasonIds.PLAYERS_OFFLINE,
        MinecraftMatchAbortReasonIds.ABORTED_BY_ADMINISTRATOR,
        -> Component.translatable(minecraftAbortReasonTranslationKey(reasonId))
        else -> Component.translatable(roundOutcomes.find(reasonId) ?: exhaustiveDrawReasons.find(reasonId) ?: MinecraftHistoryScreenKeys.ROUND_OUTCOME_OTHER)
    }

    /**
     * 依 DTO 的索引取得牌種。驗證外的索引不會讓呈現流程崩潰。
     *
     * @param tileCatalog 目前回覆可解析的牌目錄。
     * @param indexes 牌目錄索引，保留原始順序與重複。
     * @return 可解析的牌種清單。
     */
    private fun tiles(tileCatalog: List<TileFaceViewDto>, indexes: List<Int>): List<TileFaceViewDto> = indexes.mapNotNull(tileCatalog::getOrNull)

    /**
     * 將保存格式的短動作名稱映射為呈現 registry 使用的穩定內建 ID。
     *
     * @param actionType 保存格式中的動作種類。
     * @param extensionTypeId 擴充動作 ID。一般動作為 null。
     * @return registry 使用的動作 ID。
     */
    private fun normalizeActionId(actionType: String, extensionTypeId: String?): String = when (actionType) {
        HistoryActionTypeKeys.CHI, MinecraftBuiltInGameActionIds.CHI -> MinecraftBuiltInGameActionIds.CHI
        HistoryActionTypeKeys.PON, MinecraftBuiltInGameActionIds.PON -> MinecraftBuiltInGameActionIds.PON
        MinecraftKanActionTokenKeys.OPEN, MinecraftBuiltInGameActionIds.KAN_OPEN -> MinecraftBuiltInGameActionIds.KAN_OPEN
        MinecraftKanActionTokenKeys.CLOSED, MinecraftBuiltInGameActionIds.KAN_CLOSED -> MinecraftBuiltInGameActionIds.KAN_CLOSED
        MinecraftKanActionTokenKeys.ADDED, MinecraftBuiltInGameActionIds.KAN_ADDED -> MinecraftBuiltInGameActionIds.KAN_ADDED
        HistoryActionTypeKeys.RON, MinecraftBuiltInGameActionIds.RON -> MinecraftBuiltInGameActionIds.RON
        HistoryActionTypeKeys.TSUMO, MinecraftBuiltInGameActionIds.TSUMO -> MinecraftBuiltInGameActionIds.TSUMO
        HistoryActionTypeKeys.PASS, MinecraftBuiltInGameActionIds.PASS -> MinecraftBuiltInGameActionIds.PASS
        HistoryActionTypeKeys.DISCARD, MinecraftBuiltInGameActionIds.DISCARD -> MinecraftBuiltInGameActionIds.DISCARD
        HistoryActionTypeKeys.EXTENSION -> extensionTypeId ?: actionType
        else -> actionType
    }
}

/**
 * 單局歷史事件的完整呈現模型。
 *
 * @property ruleId 對局摘要中的規則模組 ID。
 * @property roundNumber 局序號。
 * @property transactions 保留交易順序的呈現資料。
 * @property nextTransactionIndex 下一頁交易索引。null 表示已到末端。
 */
internal data class HistoryRoundPresentation(
    val ruleId: String?,
    val roundNumber: Int,
    val transactions: List<HistoryTransactionPresentation>,
    val nextTransactionIndex: Int?,
)

/**
 * 單一歷史交易的呈現資料。
 *
 * @property index 交易索引。
 * @property occurredAtEpochMillis 發生時間。
 * @property isOpening 是否為開局交易。
 * @property facts 交易內依原始順序排列的語意事實。
 */
internal data class HistoryTransactionPresentation(
    val index: Int,
    val occurredAtEpochMillis: Long,
    val isOpening: Boolean,
    val facts: List<HistoryFactPresentation>,
)

/**
 * 單一歷史事實的呈現資料。
 *
 * @property text 事實的本地化玩家用語，不包含未知格式識別碼。
 * @property actorSeat 可取得時的發起玩家座位。
 * @property directTiles 直接涉及的牌種，保留重複項目與原始順序。
 * @property revealedTiles 新公開的牌種，保留重複項目與原始順序。
 * @property outcome 結算資料。沒有結算事實或保存結果為 null 時為 null。
 * @property identifiers 僅供 tooltip 顯示的原始識別碼。
 * @property scoreChanges 動作即時收付的各座位點數增減，依座位排序。不是收付事實時為空。
 * @property seatLines 依玩家列出的牌，例如一輪補花中各玩家移出的花牌。沒有時為空。
 * @property source 畫面需要更多保存資料（例如和牌者手牌）時查閱的原始事實。
 */
internal data class HistoryFactPresentation(
    val text: Component,
    val actorSeat: Int?,
    val directTiles: List<TileFaceViewDto>,
    val revealedTiles: List<TileFaceViewDto>,
    val outcome: HistoryOutcomePresentation?,
    val identifiers: List<String> = emptyList(),
    val scoreChanges: Map<Int, Int> = emptyMap(),
    val seatLines: List<HistorySeatLinePresentation> = emptyList(),
    val source: HistoryReplayFactDto,
)

/**
 * 事實中屬於一位玩家的一列牌。
 *
 * @property seat 玩家座位。
 * @property tiles 這位玩家的牌，例如移出的花牌，保留原始順序。
 */
internal data class HistorySeatLinePresentation(
    val seat: Int,
    val tiles: List<TileFaceViewDto>,
)

/**
 * 同一局內識別一個規則選擇步驟。
 *
 * @property timing 選擇視窗開啟的時間點。
 * @property stepId 步驟識別碼。
 * @property stepIndex 局內步驟順序。
 */
private data class RuleDecisionStepKey(
    val timing: RuleDecisionTimingDto,
    val stepId: String,
    val stepIndex: Int,
)

/**
 * 單一結算事實的保存結果呈現資料。
 *
 * @property reasonId 原始結算原因 ID。
 * @property reasonText 結算原因顯示文字。
 * @property classification 保存的結算分類。缺少時為 null。
 * @property transitionDirective 保存的下一任莊家類型 ID。缺少時為 null。
 * @property nextDealerSeat 規則指定的下一任莊家座位。其他類型或缺少時為 null。
 * @property rows 身分與結算涉及的玩家列。缺少分數時仍保留玩家及角色資訊。
 * @property earlierWinnerSeats 同局先前獨立和牌結算的贏家座位。有贏家時不將後續摘要誤標為缺少明細。
 */
internal data class HistoryOutcomePresentation(
    val reasonId: String,
    val reasonText: Component,
    val classification: String?,
    val transitionDirective: String?,
    val nextDealerSeat: Int?,
    val rows: List<HistoryOutcomeRowPresentation>,
    val earlierWinnerSeats: List<Int> = emptyList(),
)

/**
 * 單一玩家的結算呈現資料。
 *
 * @property seatIndex 玩家座位。
 * @property score 結算後的絕對分數。沒有保存該玩家分數時為 null。
 * @property beneficiary 是否屬於結算受益玩家。
 * @property responsible 是否屬於結算責任玩家。
 * @property scoreChange 該筆交易的權威分數差。缺少可信的前後資料時為 null。
 * @property detailFields 該玩家已保存的和牌明細。缺少時為空，不重新計分。
 * @property statusId 規則自訂的玩家結算狀態。沒有時為 null，改依受益與否顯示。
 * @property paymentReasons 玩家因各原因收付的分數，依規則的結算順序排列。
 */
internal data class HistoryOutcomeRowPresentation(
    val seatIndex: Int,
    val score: Int?,
    val beneficiary: Boolean,
    val responsible: Boolean,
    val scoreChange: Int? = null,
    val detailFields: List<HistoryWinDetailFieldDto> = emptyList(),
    val statusId: String? = null,
    val paymentReasons: List<HistoryPaymentReasonDto> = emptyList(),
)

/**
 * 將結算 DTO 轉成保留結算存在性的呈現資料。
 *
 * @param identitySeats 對局身份中的所有座位索引。
 * @param reasonText 已解析的結算原因顯示文字。
 * @return 結算呈現資料。
 */
private fun HistoryRoundOutcomeDto.toPresentation(identitySeats: List<Int>, reasonText: Component): HistoryOutcomePresentation = HistoryOutcomePresentation(
    reasonId = reasonId,
    reasonText = reasonText,
    classification = classification,
    transitionDirective = transitionDirective,
    nextDealerSeat = nextDealerSeat,
    rows = buildList {
        addAll(identitySeats)
        addAll(beneficiarySeats)
        addAll(responsibleSeats)
        addAll(scoresBySeat.keys)
    }.distinct().sorted().map { seat ->
        HistoryOutcomeRowPresentation(
            seatIndex = seat,
            score = scoresBySeat[seat],
            beneficiary = seat in beneficiarySeats,
            responsible = seat in responsibleSeats,
            scoreChange = scoreChangesBySeat[seat],
            detailFields = winnerDetails.firstOrNull { it.seatIndex == seat }?.detailFields.orEmpty(),
            statusId = settlementStatusIdsBySeat[seat],
            paymentReasons = paymentReasonsBySeat[seat].orEmpty(),
        )
    },
    earlierWinnerSeats = earlierWinnerSeats,
)

/** 牌牆摸完時結束本局的保存分類名稱，兩者的玩家結算身分都照流局原因的用語顯示。 */
private val WALL_EXHAUSTION_CLASSIFICATIONS = setOf(
    RoundCompletionClassification.EXHAUSTIVE_DRAW.name,
    RoundCompletionClassification.WALL_EXHAUSTED_AFTER_WINS.name,
)
