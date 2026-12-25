package com.doublemoon1119.mahjongcraft.format.persistence.state

import com.doublemoon1119.mahjongcraft.flow.api.extension.v0.parseCanonicalUuid
import com.doublemoon1119.mahjongcraft.flow.common.game.history.platform.HistoryRecordingState
import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.flow.common.game.model.PendingGameTransition
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RuleDecisionTiming
import com.doublemoon1119.mahjongcraft.flow.common.game.model.requireConsistentForcedEnd
import com.doublemoon1119.mahjongcraft.flow.common.room.model.platform.Room
import com.doublemoon1119.mahjongcraft.format.persistence.api.extension.v0.toDomain
import com.doublemoon1119.mahjongcraft.format.persistence.api.extension.v0.toPersistenceDto
import com.doublemoon1119.mahjongcraft.format.persistence.component.platform.ComponentPersistenceRegistry
import com.doublemoon1119.mahjongcraft.format.persistence.component.platform.ComponentViewPersistenceRegistry
import com.doublemoon1119.mahjongcraft.format.persistence.config.toDomain
import com.doublemoon1119.mahjongcraft.format.persistence.config.toPersistenceDto
import com.doublemoon1119.mahjongcraft.format.persistence.core.PersistenceDtoRegistry
import com.doublemoon1119.mahjongcraft.format.persistence.core.PersistenceEnvelopeDto
import com.doublemoon1119.mahjongcraft.format.persistence.core.PersistenceSchema
import com.doublemoon1119.mahjongcraft.format.persistence.core.persistenceJson
import com.doublemoon1119.mahjongcraft.format.persistence.game.toAiPlayerStrategyKeys
import com.doublemoon1119.mahjongcraft.format.persistence.game.toDomain
import com.doublemoon1119.mahjongcraft.format.persistence.game.toEnabledAutomaticControlIdsByPlayerId
import com.doublemoon1119.mahjongcraft.format.persistence.game.toForcedAutoPlayPlayerIds
import com.doublemoon1119.mahjongcraft.format.persistence.game.toInterruptedBaseByPlayerId
import com.doublemoon1119.mahjongcraft.format.persistence.game.toMatchResult
import com.doublemoon1119.mahjongcraft.format.persistence.game.toMatchSeed
import com.doublemoon1119.mahjongcraft.format.persistence.game.toPersistenceDto
import com.doublemoon1119.mahjongcraft.format.persistence.game.toRemainingReserveByPlayerId
import com.doublemoon1119.mahjongcraft.format.persistence.game.toRoundActivity
import com.doublemoon1119.mahjongcraft.format.persistence.game.toRuntimeStatePersistenceDto
import com.doublemoon1119.mahjongcraft.format.persistence.history.HistoryRecordingPersistenceMapper
import com.doublemoon1119.mahjongcraft.format.persistence.history.SkippedHistoryEventReporter
import com.doublemoon1119.mahjongcraft.format.persistence.registry.PersistenceRegistries
import com.doublemoon1119.mahjongcraft.format.persistence.room.toDomain
import com.doublemoon1119.mahjongcraft.format.persistence.room.toPersistenceDto
import com.doublemoon1119.mahjongcraft.logic.base.ExhaustiveDrawReason
import com.doublemoon1119.mahjongcraft.logic.base.ExtensionGameAction
import com.doublemoon1119.mahjongcraft.logic.config.MahjongRuleConfig
import com.doublemoon1119.mahjongcraft.logic.table.DiscardPile
import com.doublemoon1119.mahjongcraft.logic.table.RoundConclusion
import com.doublemoon1119.mahjongcraft.logic.table.TurnPhase
import kotlinx.serialization.json.jsonObject
import kotlin.uuid.Uuid

/**
 * 將 [Room] 與 [Game] 集合轉換成同批保存的權威狀態 DTO。
 *
 * @param rooms 欲保存的房間集合。房間識別碼不得重複。
 * @param games 欲保存的遊戲集合。遊戲識別碼不得重複。
 * @param registries 可擴充領域型別與組件的持久化註冊表集合。
 * @param historyRecordingState 與房間及遊戲一併保存的歷史記錄狀態。
 * @param skippedHistoryEventReporter 接收無法編碼而略過的待寫歷史事件。
 * @return 包含房間、桌況、流程設定、執行狀態及歷史待寫資料的權威狀態 DTO。
 */
fun createAuthoritativeStatePersistenceDto(
    rooms: Collection<Room>,
    games: Collection<Game>,
    registries: PersistenceRegistries,
    historyRecordingState: HistoryRecordingState,
    skippedHistoryEventReporter: SkippedHistoryEventReporter,
): AuthoritativeStatePersistenceDto {
    require(rooms.map(Room::id).distinct().size == rooms.size) { "Room IDs must be unique" }
    require(games.map(Game::id).distinct().size == games.size) { "Game IDs must be unique" }
    return AuthoritativeStatePersistenceDto(
        rooms = rooms.associate { room -> room.id.toString() to room.toPersistenceDto(registries.ruleConfigs) },
        games = games.associate { game ->
            game.id.toString() to game.tableState.toPersistenceDto(
                ruleConfigRegistry = registries.ruleConfigs,
                discardPileRegistry = registries.discardPiles,
                exhaustiveDrawReasonRegistry = registries.exhaustiveDrawReasons,
                extensionGameActionRegistry = registries.extensionGameActions,
                componentRegistry = registries.components,
            )
        },
        gameFlowConfigs = games.associate { game -> game.id.toString() to game.flowConfig.toPersistenceDto() },
        gameRuntimeStates = games.associate { game -> game.id.toString() to game.toRuntimeStatePersistenceDto(registries) },
        historyRecordingState = HistoryRecordingPersistenceMapper(registries).encode(historyRecordingState, skippedHistoryEventReporter),
    )
}

/**
 * 還原權威存檔中的歷史記錄狀態。
 *
 * @param registries 歷史事件所需的持久化轉換註冊表集合。
 * @param skippedHistoryEventReporter 接收無法解碼而略過的待寫歷史事件。
 * @return 還原的歷史記錄狀態。無法還原的事件依歷史映射規則標記缺口。
 */
fun AuthoritativeStatePersistenceDto.toHistoryRecordingState(
    registries: PersistenceRegistries,
    skippedHistoryEventReporter: SkippedHistoryEventReporter,
): HistoryRecordingState = HistoryRecordingPersistenceMapper(registries).decode(historyRecordingState, skippedHistoryEventReporter)

/**
 * 還原權威存檔中的房間集合。
 *
 * @param ruleConfigRegistry 規則設定的持久化轉換註冊表。
 * @return 以房間識別碼為鍵的房間集合。
 */
fun AuthoritativeStatePersistenceDto.toRooms(ruleConfigRegistry: PersistenceDtoRegistry<MahjongRuleConfig>): Map<Uuid, Room> = rooms.values.associate { room -> parseCanonicalUuid(room.id) to room.toDomain(ruleConfigRegistry) }

/**
 * 將保存的桌況、流程設定與執行狀態組合還原成完整 [Game]。
 *
 * @param ruleConfigRegistry 規則設定的持久化轉換註冊表。
 * @param discardPileRegistry 牌河的持久化轉換註冊表。
 * @param exhaustiveDrawReasonRegistry 流局原因的持久化轉換註冊表。
 * @param extensionGameActionRegistry 擴充遊戲動作的持久化轉換註冊表。
 * @param componentRegistry 牌張組件的保存轉換。
 * @param componentViewRegistry 保存的胡牌詳情中牌面特徵的轉換。
 * @return 以遊戲識別碼為鍵、包含流程執行狀態的遊戲集合。
 */
fun AuthoritativeStatePersistenceDto.toGames(
    ruleConfigRegistry: PersistenceDtoRegistry<MahjongRuleConfig>,
    discardPileRegistry: PersistenceDtoRegistry<DiscardPile<*>>,
    exhaustiveDrawReasonRegistry: PersistenceDtoRegistry<ExhaustiveDrawReason>,
    extensionGameActionRegistry: PersistenceDtoRegistry<ExtensionGameAction>,
    componentRegistry: ComponentPersistenceRegistry,
    componentViewRegistry: ComponentViewPersistenceRegistry,
): Map<Uuid, Game> = games.values.associate { game ->
    val id = parseCanonicalUuid(game.id)
    val tableState = game.toDomain(
        ruleConfigRegistry = ruleConfigRegistry,
        discardPileRegistry = discardPileRegistry,
        exhaustiveDrawReasonRegistry = exhaustiveDrawReasonRegistry,
        extensionGameActionRegistry = extensionGameActionRegistry,
        componentRegistry = componentRegistry,
    )
    val runtimeState = gameRuntimeStates.getValue(id.toString())
    id to Game(
        tableState = tableState,
        flowConfig = gameFlowConfigs.getValue(id.toString()).toDomain(),
        remainingReserveByPlayerId = runtimeState.toRemainingReserveByPlayerId(),
        forcedAutoPlayPlayerIds = runtimeState.toForcedAutoPlayPlayerIds(),
        enabledAutomaticControlIdsByPlayerId = runtimeState.toEnabledAutomaticControlIdsByPlayerId(),
        automaticControlRevision = runtimeState.automaticControlRevision,
        isMatchOver = runtimeState.isMatchOver,
        pendingTransition = runtimeState.pendingTransition?.toDomain { state ->
            state.toDomain(
                ruleConfigRegistry = ruleConfigRegistry,
                discardPileRegistry = discardPileRegistry,
                exhaustiveDrawReasonRegistry = exhaustiveDrawReasonRegistry,
                extensionGameActionRegistry = extensionGameActionRegistry,
                componentRegistry = componentRegistry,
            )
        },
        roundCompletion = runtimeState.roundCompletion?.toDomain(),
        deferredWinSettlements = runtimeState.deferredWinSettlements.map { it.toDomain(componentViewRegistry) },
        roundAccounting = runtimeState.roundAccounting?.toDomain(),
        concludedWinSettlement = runtimeState.concludedWinSettlement?.toDomain(componentViewRegistry),
        matchEndReasonId = runtimeState.matchEndReasonId,
        pendingRuleDecision = runtimeState.pendingRuleDecision?.toDomain(),
        ruleDecisionWin = runtimeState.ruleDecisionWin?.toDomain(),
        hostId = parseCanonicalUuid(runtimeState.hostId), roomPlayerIds = runtimeState.roomPlayerIds.map(::parseCanonicalUuid),
        aiPlayerStrategyKeys = runtimeState.toAiPlayerStrategyKeys(),
        interruptedBaseByPlayerId = runtimeState.toInterruptedBaseByPlayerId(),
        matchId = parseCanonicalUuid(runtimeState.matchId),
        roomAdmission = runtimeState.roomAdmission.toDomain(),
        matchSeed = runtimeState.toMatchSeed(),
        matchResult = runtimeState.toMatchResult(),
        roundActivity = runtimeState.toRoundActivity(),
        inactiveRoundStreak = runtimeState.inactiveRoundStreak,
        offlinePauseElapsed = runtimeState.offlinePauseElapsed,
        openingGeneration = runtimeState.openingGeneration,
        decisionRevision = runtimeState.decisionRevision,
    ).also {
        it.requireRestorablePendingTransition()
        it.requireConsistentForcedEnd()
    }
}

/**
 * 確認還原的待完成流程與對局其他狀態一致，見 [PendingGameTransition] 各種類的成立前提。
 *
 * - 帶實例編號的種類：實例編號不大於對局的 [Game.decisionRevision]。
 * - [PendingGameTransition.ResolveExhaustedWall]：實例編號等於對局的 [Game.decisionRevision]（掛著時不接受改變決策依據的寫入）；
 *   場次未結束、本局進行中、沒有本局的結算摘要，也沒有開著的規則選擇。
 * - [PendingGameTransition.ConcludeRound]：前桌況與目前桌況同桌同局且本局尚未結束；目前本局已結束、沒有結算摘要也沒有
 *   開著的規則選擇；以和牌結束時才有和牌依據，且贏家與本局結束方式相同；同時保存規則選擇成立的和牌時，兩者的結果 ID、
 *   贏家、責任人與和牌張相同。
 * - [PendingGameTransition.BeginRoundEndDecision]：已有本局的結算摘要，沒有開著的規則選擇。
 * - [PendingGameTransition.AwaitContinuationPresentation]：本局進行中、沒有本局的結算摘要，開著的規則選擇只能是和牌後續打的時機。
 *   要移動的和牌張由本桌的玩家收下。
 *
 * @throws IllegalArgumentException 不一致時。
 */
private fun Game.requireRestorablePendingTransition() {
    when (val transition = pendingTransition) {
        is PendingGameTransition.ResolveExhaustedWall -> {
            require(transition.instance == decisionRevision) { "An exhausted wall transition must carry the current decision revision" }
            require(!isMatchOver && tableState.turnPhase !is TurnPhase.RoundOver && roundCompletion == null && pendingRuleDecision == null) {
                "An exhausted wall transition must belong to a round in progress without a round completion or an open rule decision"
            }
        }

        is PendingGameTransition.ConcludeRound -> {
            require(transition.instance <= decisionRevision) { "Pending transition instance must not exceed the decision revision" }
            val previous = transition.previousTableState
            require(previous.id == tableState.id && previous.roundSerial == tableState.roundSerial) {
                "Concluded round previous table state must belong to the same round"
            }
            require(previous.turnPhase !is TurnPhase.RoundOver) { "Concluded round previous table state must still be in progress" }
            val conclusion = (tableState.turnPhase as? TurnPhase.RoundOver)?.conclusion
            require(conclusion != null) { "Concluded round must be over" }
            require(roundCompletion == null && pendingRuleDecision == null) {
                "Concluded round must not have a round completion or an open rule decision"
            }
            val winBasis = transition.winBasis
            require(
                if (conclusion is RoundConclusion.Win) winBasis?.winnerPlayerIds == conclusion.winnerPlayerIds else winBasis == null,
            ) { "Concluded round win basis must match the round conclusion" }
            val ruleDecisionWin = ruleDecisionWin
            require(
                ruleDecisionWin == null ||
                    (
                        winBasis != null &&
                            winBasis.outcomeId == ruleDecisionWin.outcomeId &&
                            winBasis.winnerPlayerIds == ruleDecisionWin.winnerPlayerIds &&
                            winBasis.responsiblePlayerIds == ruleDecisionWin.responsiblePlayerIds &&
                            winBasis.winningTileId == ruleDecisionWin.winningTileId
                        ),
            ) { "Concluded round win basis must match the rule decision win" }
        }

        is PendingGameTransition.BeginRoundEndDecision -> {
            require(transition.instance <= decisionRevision) { "Pending transition instance must not exceed the decision revision" }
            require(roundCompletion != null && pendingRuleDecision == null) {
                "Round end decision must have a round completion and no open rule decision"
            }
        }

        is PendingGameTransition.AwaitContinuationPresentation -> {
            require(transition.instance <= decisionRevision) { "Pending transition instance must not exceed the decision revision" }
            require(tableState.turnPhase !is TurnPhase.RoundOver && roundCompletion == null) {
                "Continuation presentation wait must belong to a round in progress without a round completion"
            }
            require(pendingRuleDecision.let { it == null || it.timing == RuleDecisionTiming.WIN_CONTINUES }) {
                "Continuation presentation wait may only keep the win continuation decision open"
            }
            require(transition.wonTile.let { move -> move == null || tableState.players.any { it.id == move.winnerPlayerId } }) {
                "Continuation presentation wait must give the won tile to a player of the table"
            }
        }

        PendingGameTransition.AdvanceRound,
        PendingGameTransition.SettleExhaustiveDraw,
        PendingGameTransition.ReturnToRoom,
        null,
        -> Unit
    }
}

/**
 * 以目前的 schema version 將權威狀態包裝成 [PersistenceEnvelopeDto]。
 *
 * @return 帶有目前 schema version 的權威狀態封套。
 */
fun AuthoritativeStatePersistenceDto.toEnvelope(): PersistenceEnvelopeDto = PersistenceEnvelopeDto(
    schemaVersion = PersistenceSchema.CURRENT_VERSION,
    state = persistenceJson.encodeToJsonElement(AuthoritativeStatePersistenceDto.serializer(), this).jsonObject,
)

/**
 * 解碼使用目前 schema version 的權威狀態封套。其他版本由遷移邊界處理。
 *
 * @return 解碼後的權威狀態 DTO。版本不符或內容無效時拋出例外。
 */
fun PersistenceEnvelopeDto.decodeCurrentAuthoritativeState(): AuthoritativeStatePersistenceDto {
    require(schemaVersion == PersistenceSchema.CURRENT_VERSION) {
        "Persistence envelope must use current schema version ${PersistenceSchema.CURRENT_VERSION}"
    }
    return persistenceJson.decodeFromJsonElement(AuthoritativeStatePersistenceDto.serializer(), state)
}
