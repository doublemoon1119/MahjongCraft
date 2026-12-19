package com.doublemoon1119.mahjongcraft.format.persistence.history

import com.doublemoon1119.mahjongcraft.flow.api.extension.v0.parseCanonicalUuid
import com.doublemoon1119.mahjongcraft.flow.common.game.history.HistoryActionResult
import com.doublemoon1119.mahjongcraft.flow.common.game.history.HistoryFact
import com.doublemoon1119.mahjongcraft.flow.common.game.history.HistoryStepFrame
import com.doublemoon1119.mahjongcraft.flow.common.game.history.HistoryWinDetails
import com.doublemoon1119.mahjongcraft.flow.common.game.history.HistoryWinningHand
import com.doublemoon1119.mahjongcraft.flow.common.game.history.platform.HistoryOutboxEvent
import com.doublemoon1119.mahjongcraft.flow.common.game.history.platform.HistoryRecordingDecision
import com.doublemoon1119.mahjongcraft.flow.common.game.history.platform.HistoryRecordingState
import com.doublemoon1119.mahjongcraft.flow.common.game.history.platform.HistoryRecordingTerminal
import com.doublemoon1119.mahjongcraft.flow.common.game.history.platform.HistoryRecordingTransfer
import com.doublemoon1119.mahjongcraft.flow.common.game.model.ContinuingWinSettlementDetail
import com.doublemoon1119.mahjongcraft.flow.common.game.model.TileReplacementRemoval
import com.doublemoon1119.mahjongcraft.flow.common.game.model.TileReplacementRound
import com.doublemoon1119.mahjongcraft.flow.common.game.model.WinRoundDirective
import com.doublemoon1119.mahjongcraft.flow.common.game.model.WinSettlementDetailEntry
import com.doublemoon1119.mahjongcraft.flow.common.game.model.WinSettlementDetailField
import com.doublemoon1119.mahjongcraft.flow.common.game.model.WinSettlementDetailValue
import com.doublemoon1119.mahjongcraft.flow.common.game.model.WinSettlementQuantity
import com.doublemoon1119.mahjongcraft.format.persistence.api.extension.v0.toDomain
import com.doublemoon1119.mahjongcraft.format.persistence.api.extension.v0.toPersistenceDto
import com.doublemoon1119.mahjongcraft.format.persistence.component.platform.ComponentViewPersistenceRegistry
import com.doublemoon1119.mahjongcraft.format.persistence.config.toDomain
import com.doublemoon1119.mahjongcraft.format.persistence.config.toPersistenceDto
import com.doublemoon1119.mahjongcraft.format.persistence.core.persistenceJson
import com.doublemoon1119.mahjongcraft.format.persistence.game.TableStatePersistenceDto
import com.doublemoon1119.mahjongcraft.format.persistence.game.toDomain
import com.doublemoon1119.mahjongcraft.format.persistence.game.toPersistenceDto
import com.doublemoon1119.mahjongcraft.format.persistence.registry.PersistenceRegistries
import com.doublemoon1119.mahjongcraft.logic.table.TableState
import com.doublemoon1119.mahjongcraft.logic.table.WinnerHand
import com.doublemoon1119.mahjongcraft.logic.table.WinnerHandAudience
import com.doublemoon1119.mahjongcraft.logic.table.WinnerHandPose
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlin.uuid.Uuid

/**
 * 使用已凍結 registry 在 domain 事件與持久化 DTO 間轉換完整 outbox。
 *
 * @property registries 解碼規則、動作與桌況所需的持久化 registry。
 */
class HistoryRecordingPersistenceMapper(
    private val registries: PersistenceRegistries,
) {
    /**
     * 將單筆待寫事件編碼。失敗時交由呼叫端保留並重試，絕不略過後確認。
     *
     * @param event 欲寫入持久化儲存端的單筆權威事件。
     * @return 可持久化的單筆歷史事件 DTO。
     */
    fun encodePendingEvent(event: HistoryOutboxEvent): HistoryOutboxEventPersistenceDto = encodeEvent(event)

    /**
     * 將單筆資料庫事件解回權威事實。失敗時交由呼叫端標記缺口，絕不略過後封存。
     *
     * @param event 從持久化儲存端讀取的單筆歷史事件 DTO。
     * @return 還原的權威歷史事件。
     */
    fun decodePendingEvent(event: HistoryOutboxEventPersistenceDto): HistoryOutboxEvent = decodeEvent(event)

    /**
     * 將歷史記錄狀態編成權威存檔 DTO。
     *
     * - 待寫事件編碼失敗時，記錄序號缺口並略過該事件。
     * - 隔離轉移中已接受的事件不會略過，它們的編碼錯誤會向呼叫端傳遞。
     *
     * @param state 待保存的歷史記錄狀態。
     * @param skippedEventReporter 接收編碼失敗而略過的事件與原因。
     * @return 編碼後的歷史記錄狀態，包含事件編碼失敗的序號缺口。
     */
    fun encode(state: HistoryRecordingState, skippedEventReporter: SkippedHistoryEventReporter): HistoryRecordingPersistenceDto {
        val missing = state.firstMissingSequenceByMatchId.toMutableMap()
        val encoded = state.pendingEvents.mapNotNull { event ->
            runCatching { encodeEvent(event) }.getOrElse { failure ->
                skippedEventReporter.onSkipped(event.matchId, event.sequence, failure)
                missing[event.matchId] = minOf(missing[event.matchId] ?: event.sequence, event.sequence)
                null
            }
        }
        return HistoryRecordingPersistenceDto(
            formatVersion = HistoryRecordingPersistenceDto.FORMAT_VERSION,
            nextSequenceByMatchId = state.nextSequenceByMatchId.mapKeys { it.key.toString() },
            pendingEvents = encoded,
            firstMissingSequenceByMatchId = missing.mapKeys { it.key.toString() },
            decisionsByMatchId = state.decisionsByMatchId.mapKeys { it.key.toString() }.mapValues { it.value.name },
            terminalByMatchId = state.terminalByMatchId.mapKeys { it.key.toString() }.mapValues { (_, terminal) ->
                HistoryRecordingTerminalPersistenceDto(
                    endedAtEpochMillis = terminal.endedAtEpochMillis,
                    completed = terminal.completed,
                    venueId = terminal.venueId.toString(),
                )
            },
            transfersByMatchId = state.transfersByMatchId.mapKeys { it.key.toString() }.mapValues { (_, transfer) ->
                HistoryRecordingTransferPersistenceDto(
                    venueId = transfer.venueId.toString(),
                    lastAcceptedBatch = transfer.lastAcceptedBatch.map { event ->
                        persistenceJson.encodeToJsonElement(HistoryOutboxEventPersistenceDto.serializer(), encodeEvent(event))
                    },
                    matchCompleted = transfer.matchCompleted,
                )
            },
        )
    }

    /**
     * 還原歷史記錄狀態。
     *
     * - 待寫事件內容解碼失敗時，記錄序號缺口並略過該事件。事件的場次識別碼不是標準寫法時也一樣，缺口記在它代表的場次。
     * - 轉移中最近接收的批次只是重試確認用的快取。任一事件的內容或欄位格式無法解碼時回報並改為空批次，
     *   轉移的場地與完成旗標照常還原。
     * - 讀不出所屬場次的待寫事件、無效的場次索引或其他狀態欄位不會略過，它們的解碼錯誤會向呼叫端傳遞。
     *
     * @param dto 待還原的歷史記錄狀態 DTO。
     * @param skippedEventReporter 接收解碼失敗而略過的事件與原因。
     * @return 還原的歷史記錄狀態，包含無法解碼事件的序號缺口。
     */
    fun decode(dto: HistoryRecordingPersistenceDto, skippedEventReporter: SkippedHistoryEventReporter): HistoryRecordingState {
        val missing = dto.firstMissingSequenceByMatchId.mapKeys { parseCanonicalUuid(it.key) }.toMutableMap()
        val decoded = dto.pendingEvents.mapNotNull { event ->
            // 缺口要記在事件所屬的場次，這裡接受任何寫法；標準寫法由 decodeEvent 檢查，不符時整筆略過。
            val matchId = Uuid.parse(event.matchId)
            runCatching { decodeEvent(event) }.getOrElse { failure ->
                skippedEventReporter.onSkipped(matchId, event.sequence, failure)
                missing[matchId] = minOf(missing[matchId] ?: event.sequence, event.sequence)
                null
            }
        }
        return HistoryRecordingState(
            nextSequenceByMatchId = dto.nextSequenceByMatchId.mapKeys { parseCanonicalUuid(it.key) },
            pendingEvents = decoded,
            firstMissingSequenceByMatchId = missing,
            decisionsByMatchId = dto.decisionsByMatchId.mapKeys { parseCanonicalUuid(it.key) }
                .mapValues { HistoryRecordingDecision.valueOf(it.value) },
            terminalByMatchId = dto.terminalByMatchId.mapKeys { parseCanonicalUuid(it.key) }.mapValues { (_, terminal) ->
                HistoryRecordingTerminal(
                    endedAtEpochMillis = terminal.endedAtEpochMillis,
                    completed = terminal.completed,
                    venueId = parseCanonicalUuid(terminal.venueId),
                )
            },
            transfersByMatchId = dto.transfersByMatchId.mapKeys { parseCanonicalUuid(it.key) }.mapValues { (matchId, transfer) ->
                HistoryRecordingTransfer(
                    venueId = parseCanonicalUuid(transfer.venueId),
                    lastAcceptedBatch = decodeTransferBatch(matchId, transfer.lastAcceptedBatch, skippedEventReporter),
                    matchCompleted = transfer.matchCompleted,
                )
            },
        )
    }

    /**
     * 還原轉移中最近接收的批次。任一事件無法解碼時回報並回傳空批次，讓載入不受批次內容影響。
     *
     * 事件從尚未解碼的 JSON 開始逐筆解碼，欄位格式錯誤與內容轉換失敗都在這裡處理。
     *
     * @param matchId 轉移所屬的場次。
     * @param batch 已保存、尚未解碼的批次事件。
     * @param skippedEventReporter 接收無法解碼的事件與原因。
     * @return 還原的批次。有事件無法解碼時為空清單。
     */
    private fun decodeTransferBatch(
        matchId: Uuid,
        batch: List<JsonElement>,
        skippedEventReporter: SkippedHistoryEventReporter,
    ): List<HistoryOutboxEvent> {
        val decoded = batch.map { element ->
            element to runCatching { decodeEvent(persistenceJson.decodeFromJsonElement(HistoryOutboxEventPersistenceDto.serializer(), element)) }
        }
        val failures = decoded.filter { (_, result) -> result.isFailure }
        if (failures.isEmpty()) return decoded.map { (_, result) -> result.getOrThrow() }
        failures.forEach { (element, result) ->
            val sequence = ((element as? JsonObject)?.get("sequence") as? JsonPrimitive)?.longOrNull
            skippedEventReporter.onSkipped(matchId, sequence, checkNotNull(result.exceptionOrNull()))
        }
        return emptyList()
    }

    /**
     * 將單筆 domain 事件轉成持久化 DTO。
     *
     * @param event 要保存的權威歷史事件。
     * @return 保存事件封套與事實的 DTO。
     */
    private fun encodeEvent(event: HistoryOutboxEvent) = HistoryOutboxEventPersistenceDto(
        matchId = event.matchId.toString(),
        venueId = event.venueId.toString(),
        roundNumber = event.roundNumber,
        sequence = event.sequence,
        transactionFirstSequence = event.transactionFirstSequence,
        occurredAtEpochMillis = event.occurredAtEpochMillis,
        actorPlayerId = event.actorPlayerId?.toString(),
        fact = encodeFact(event.fact),
    )

    /**
     * 將單筆持久化事件還原成 domain 事件。
     *
     * @param dto 已保存的事件封套與事實。
     * @return 還原後的權威歷史事件。
     */
    private fun decodeEvent(dto: HistoryOutboxEventPersistenceDto) = HistoryOutboxEvent(
        matchId = parseCanonicalUuid(dto.matchId),
        venueId = parseCanonicalUuid(dto.venueId),
        roundNumber = dto.roundNumber,
        sequence = dto.sequence,
        transactionFirstSequence = dto.transactionFirstSequence,
        occurredAtEpochMillis = dto.occurredAtEpochMillis,
        actorPlayerId = dto.actorPlayerId?.let(::parseCanonicalUuid),
        fact = decodeFact(dto.fact),
    )

    /**
     * 將 domain 歷史事實轉成帶明確種類的持久化 DTO。
     *
     * @param fact 要保存的歷史事實。
     * @return 具有明確事實種類的存檔 DTO。
     */
    private fun encodeFact(fact: HistoryFact): HistoryFactPersistenceDto = when (fact) {
        is HistoryFact.MatchStarted -> HistoryFactPersistenceDto.MatchStarted(
            state = encodeTable(fact.tableState),
            flowConfig = fact.flowConfig.toPersistenceDto(),
            aiPlayerStrategyKeys = fact.aiPlayerStrategyKeys.mapKeys { (playerId, _) -> playerId.toString() },
        )
        is HistoryFact.RoundStarted -> HistoryFactPersistenceDto.RoundStarted(encodeTable(fact.tableState))
        is HistoryFact.DiceRolled -> HistoryFactPersistenceDto.DiceRolled(fact.roll.toPersistenceDto())
        is HistoryFact.RuleDecisionStarted -> HistoryFactPersistenceDto.RuleDecisionStarted(fact.timing.toPersistenceDto(), fact.stepId, fact.stepIndex)
        is HistoryFact.RuleDecisionSubmitted -> HistoryFactPersistenceDto.RuleDecisionSubmitted(
            timing = fact.timing.toPersistenceDto(),
            stepId = fact.stepId,
            stepIndex = fact.stepIndex,
            submission = fact.submission.toPersistenceDto(),
            nextStepId = fact.nextStepId,
            passed = fact.passed,
        )
        is HistoryFact.RuleDecisionAutomaticallyResolved -> HistoryFactPersistenceDto.RuleDecisionAutomaticallyResolved(
            timing = fact.timing.toPersistenceDto(),
            stepId = fact.stepId,
            stepIndex = fact.stepIndex,
            nextStepId = fact.nextStepId,
        )
        is HistoryFact.TileReplacementRoundResolved -> HistoryFactPersistenceDto.TileReplacementRoundResolved(
            timing = fact.timing.toPersistenceDto(),
            round = fact.round.round,
            removals = fact.round.removals.map { removal ->
                HistoryFactPersistenceDto.TileReplacementRoundResolved.Removal(removal.playerId.toString(), removal.tileIds.map(Uuid::toString))
            },
        )
        is HistoryFact.ActionAccepted -> HistoryFactPersistenceDto.ActionAccepted(
            action = fact.action.toPersistenceDto(registries.exhaustiveDrawReasons, registries.extensionGameActions),
            result = fact.result.toPersistenceDto(),
        )
        is HistoryFact.ActionScored -> HistoryFactPersistenceDto.ActionScored(
            action = fact.action.toPersistenceDto(registries.exhaustiveDrawReasons, registries.extensionGameActions),
            scoreDeltasByPlayerId = fact.scoreDeltas.mapKeys { it.key.toString() },
            potDeposit = fact.potDeposit,
        )
        is HistoryFact.ReactionResolved -> HistoryFactPersistenceDto.ReactionResolved(
            resolvedAction = fact.resolvedAction?.toPersistenceDto(registries.exhaustiveDrawReasons, registries.extensionGameActions),
            actorPlayerId = fact.actorPlayerId?.toString(),
        )
        is HistoryFact.RoundCompleted -> HistoryFactPersistenceDto.RoundCompleted(
            summary = fact.summary.toPersistenceDto(),
        )
        is HistoryFact.WinSettled -> HistoryFactPersistenceDto.WinSettled(
            outcomeId = fact.outcomeId,
            winDetails = fact.winDetails.map { it.toPersistenceDto(registries.componentViews) },
            responsiblePlayerIds = fact.responsiblePlayerIds.map(Uuid::toString),
            winningTileId = fact.winningTileId?.toString(),
        )
        is HistoryFact.MatchCompleted -> HistoryFactPersistenceDto.MatchCompleted(
            reasonId = fact.reasonId,
            finalScoresByPlayerId = fact.finalScoresByPlayerId.mapKeys { it.key.toString() },
            finalRanksByPlayerId = fact.finalRanksByPlayerId.mapKeys { it.key.toString() },
        )
        is HistoryFact.MatchAborted -> HistoryFactPersistenceDto.MatchAborted(fact.reasonId)
        is HistoryFact.WinContinuationResolved -> HistoryFactPersistenceDto.WinContinuationResolved(
            directive = fact.directive.toPersistenceDto(),
        )
        is HistoryFact.RuleEffectResolved -> HistoryFactPersistenceDto.RuleEffectResolved(
            reasonId = fact.reasonId,
            roundCompletion = fact.roundCompletion?.toPersistenceDto(),
            winDetails = fact.winDetails.map { it.toPersistenceDto(registries.componentViews) },
        )
        HistoryFact.ReturnedToRoom -> HistoryFactPersistenceDto.ReturnedToRoom
        is HistoryFact.TableChanged -> HistoryFactPersistenceDto.TableChanged(
            result = HistoryTableChangeMapper(registries).encode(fact.result),
        )
        is HistoryFact.TilePresentationChanged -> HistoryFactPersistenceDto.TilePresentationChanged(
            presentations = fact.presentations.entries.sortedBy { it.key.toString() }.associate { (tileId, presentation) ->
                tileId.toString() to presentation.toPersistenceDto(registries.componentViews)
            },
        )
        is HistoryFact.TableStepsPresented -> HistoryFactPersistenceDto.TableStepsPresented(
            frames = fact.frames.map { frame ->
                HistoryStepFramePersistenceDto(
                    result = HistoryTableChangeMapper(registries).encode(frame.result),
                    presentations = frame.presentations.entries.sortedBy { it.key.toString() }.associate { (tileId, presentation) ->
                        tileId.toString() to presentation.toPersistenceDto(registries.componentViews)
                    },
                    sortedPlayerIds = frame.sortedPlayerIds.map(Uuid::toString).sorted(),
                )
            },
        )
    }

    /**
     * 將持久化歷史事實還原成 domain 事實。
     *
     * @param dto 已保存的歷史事實。
     * @return 還原後的歷史事實。
     */
    private fun decodeFact(dto: HistoryFactPersistenceDto): HistoryFact = when (dto) {
        is HistoryFactPersistenceDto.MatchStarted -> HistoryFact.MatchStarted(
            tableState = decodeTable(dto.state),
            flowConfig = dto.flowConfig.toDomain(),
            aiPlayerStrategyKeys = dto.aiPlayerStrategyKeys.mapKeys { (playerId, _) -> parseCanonicalUuid(playerId) },
        )
        is HistoryFactPersistenceDto.RoundStarted -> HistoryFact.RoundStarted(decodeTable(dto.state))
        is HistoryFactPersistenceDto.DiceRolled -> HistoryFact.DiceRolled(dto.roll.toDomain())
        is HistoryFactPersistenceDto.RuleDecisionStarted -> HistoryFact.RuleDecisionStarted(dto.timing.toDomain(), dto.stepId, dto.stepIndex)
        is HistoryFactPersistenceDto.RuleDecisionSubmitted -> HistoryFact.RuleDecisionSubmitted(
            timing = dto.timing.toDomain(),
            stepId = dto.stepId,
            stepIndex = dto.stepIndex,
            submission = dto.submission.toDomain(),
            nextStepId = dto.nextStepId,
            passed = dto.passed,
        )
        is HistoryFactPersistenceDto.RuleDecisionAutomaticallyResolved -> HistoryFact.RuleDecisionAutomaticallyResolved(
            timing = dto.timing.toDomain(),
            stepId = dto.stepId,
            stepIndex = dto.stepIndex,
            nextStepId = dto.nextStepId,
        )
        is HistoryFactPersistenceDto.TileReplacementRoundResolved -> HistoryFact.TileReplacementRoundResolved(
            timing = dto.timing.toDomain(),
            round = TileReplacementRound(
                round = dto.round,
                removals = dto.removals.map { removal -> TileReplacementRemoval(parseCanonicalUuid(removal.playerId), removal.tileIds.map(::parseCanonicalUuid)) },
            ),
        )
        is HistoryFactPersistenceDto.ActionAccepted -> HistoryFact.ActionAccepted(
            action = dto.action.toDomain(registries.exhaustiveDrawReasons, registries.extensionGameActions),
            result = dto.result.toDomain(),
        )
        is HistoryFactPersistenceDto.ActionScored -> HistoryFact.ActionScored(
            action = dto.action.toDomain(registries.exhaustiveDrawReasons, registries.extensionGameActions),
            scoreDeltas = dto.scoreDeltasByPlayerId.mapKeys { parseCanonicalUuid(it.key) },
            potDeposit = dto.potDeposit,
        )
        is HistoryFactPersistenceDto.ReactionResolved -> HistoryFact.ReactionResolved(
            resolvedAction = dto.resolvedAction?.toDomain(registries.exhaustiveDrawReasons, registries.extensionGameActions),
            actorPlayerId = dto.actorPlayerId?.let(::parseCanonicalUuid),
        )
        is HistoryFactPersistenceDto.RoundCompleted -> HistoryFact.RoundCompleted(
            summary = dto.summary.toDomain(),
        )
        is HistoryFactPersistenceDto.WinSettled -> HistoryFact.WinSettled(
            outcomeId = dto.outcomeId,
            winDetails = dto.winDetails.map { it.toDomain(registries.componentViews) },
            responsiblePlayerIds = dto.responsiblePlayerIds.map(::parseCanonicalUuid),
            winningTileId = dto.winningTileId?.let(::parseCanonicalUuid),
        )
        is HistoryFactPersistenceDto.MatchCompleted -> HistoryFact.MatchCompleted(
            reasonId = dto.reasonId,
            finalScoresByPlayerId = dto.finalScoresByPlayerId.mapKeys { parseCanonicalUuid(it.key) },
            finalRanksByPlayerId = dto.finalRanksByPlayerId.mapKeys { parseCanonicalUuid(it.key) },
        )
        is HistoryFactPersistenceDto.MatchAborted -> HistoryFact.MatchAborted(dto.reasonId)
        is HistoryFactPersistenceDto.WinContinuationResolved -> HistoryFact.WinContinuationResolved(
            directive = dto.directive.toDomain(),
        )
        is HistoryFactPersistenceDto.RuleEffectResolved -> HistoryFact.RuleEffectResolved(
            reasonId = dto.reasonId,
            roundCompletion = dto.roundCompletion?.toDomain(),
            winDetails = dto.winDetails.map { it.toDomain(registries.componentViews) },
        )
        HistoryFactPersistenceDto.ReturnedToRoom -> HistoryFact.ReturnedToRoom
        is HistoryFactPersistenceDto.TableChanged -> HistoryFact.TableChanged(
            result = HistoryTableChangeMapper(registries).decode(dto.result),
        )
        is HistoryFactPersistenceDto.TilePresentationChanged -> HistoryFact.TilePresentationChanged(
            presentations = dto.presentations.entries.associate { (tileId, presentation) -> parseCanonicalUuid(tileId) to presentation.toDomain(registries.componentViews) },
        )
        is HistoryFactPersistenceDto.TableStepsPresented -> HistoryFact.TableStepsPresented(
            frames = dto.frames.map { frame ->
                HistoryStepFrame(
                    result = HistoryTableChangeMapper(registries).decode(frame.result),
                    presentations = frame.presentations.entries.associate { (tileId, presentation) ->
                        parseCanonicalUuid(tileId) to presentation.toDomain(registries.componentViews)
                    },
                    sortedPlayerIds = frame.sortedPlayerIds.mapTo(mutableSetOf(), ::parseCanonicalUuid),
                )
            },
        )
    }

    /**
     * 使用 registry 將桌況編成持久化 DTO。
     *
     * @param state 要保存的完整桌況。
     * @return 編碼後的完整桌況 DTO。
     */
    private fun encodeTable(state: TableState) = state.toPersistenceDto(
        ruleConfigRegistry = registries.ruleConfigs,
        discardPileRegistry = registries.discardPiles,
        exhaustiveDrawReasonRegistry = registries.exhaustiveDrawReasons,
        extensionGameActionRegistry = registries.extensionGameActions,
        componentRegistry = registries.components,
    )

    /**
     * 使用 registry 將桌況 DTO 還原成 domain 桌況。
     *
     * @param dto 已保存的完整桌況。
     * @return 還原後的完整桌況。
     */
    private fun decodeTable(dto: TableStatePersistenceDto) = dto.toDomain(
        ruleConfigRegistry = registries.ruleConfigs,
        discardPileRegistry = registries.discardPiles,
        exhaustiveDrawReasonRegistry = registries.exhaustiveDrawReasons,
        extensionGameActionRegistry = registries.extensionGameActions,
        componentRegistry = registries.components,
    )
}

/**
 * 將已確定的和牌明細映射為保存格式。
 *
 * @param componentViews 牌面特徵的保存轉換。
 * @return 不含任意規則領域物件的明確 DTO。
 */
private fun HistoryWinDetails.toPersistenceDto(componentViews: ComponentViewPersistenceRegistry) = HistoryWinDetailsPersistenceDto(
    playerId = playerId.toString(),
    detailFields = detailFields.map { field ->
        HistoryWinDetailFieldPersistenceDto(field.id, field.value.toPersistenceDto(componentViews))
    },
    hand = hand?.let { HistoryWinningHandPersistenceDto(it.standingTileIds.map(Uuid::toString), it.winningTileId?.toString()) },
)

/**
 * 將保存的和牌明細還原為記錄契約。
 *
 * @param componentViews 牌面特徵的保存轉換。
 * @return 已解析玩家 UUID 與明細值的記錄。
 */
private fun HistoryWinDetailsPersistenceDto.toDomain(componentViews: ComponentViewPersistenceRegistry) = HistoryWinDetails(
    playerId = parseCanonicalUuid(playerId),
    detailFields = detailFields.map { field ->
        WinSettlementDetailField(field.id, field.value.toDomain(componentViews))
    },
    hand = hand?.let { HistoryWinningHand(it.standingTileIds.map(::parseCanonicalUuid), it.winningTileId?.let(::parseCanonicalUuid)) },
)

/**
 * 將規則中立明細值映射為明確保存種類。
 *
 * @param componentViews 牌面特徵的保存轉換。
 * @return 數值、已裁切牌面或條目 DTO。
 */
private fun WinSettlementDetailValue.toPersistenceDto(componentViews: ComponentViewPersistenceRegistry): HistoryWinDetailValuePersistenceDto = when (this) {
    is WinSettlementDetailValue.Quantities -> HistoryWinDetailValuePersistenceDto.Quantities(quantities.map { it.toPersistenceDto() })
    is WinSettlementDetailValue.TileFaces -> HistoryWinDetailValuePersistenceDto.TileFaces(faces.map { it.toPersistenceDto(componentViews) })
    is WinSettlementDetailValue.Entries -> HistoryWinDetailValuePersistenceDto.Entries(
        entries = entries.map { entry ->
            HistoryWinDetailValuePersistenceDto.Entries.Entry(
                id = entry.id,
                quantity = entry.quantity?.toPersistenceDto(),
                nameQuantity = entry.nameQuantity?.toPersistenceDto(),
                appliesToSomePayersOnly = entry.appliesToSomePayersOnly,
            )
        },
    )
}

/**
 * 將保存的明細值還原，不執行規則計算。
 *
 * @param componentViews 牌面特徵的保存轉換。
 * @return 原有順序的明細值。
 */
private fun HistoryWinDetailValuePersistenceDto.toDomain(componentViews: ComponentViewPersistenceRegistry): WinSettlementDetailValue = when (this) {
    is HistoryWinDetailValuePersistenceDto.Quantities -> WinSettlementDetailValue.Quantities(quantities.map { it.toDomain() })
    is HistoryWinDetailValuePersistenceDto.TileFaces -> WinSettlementDetailValue.TileFaces(faces.map { it.toDomain(componentViews) })
    is HistoryWinDetailValuePersistenceDto.Entries -> WinSettlementDetailValue.Entries(
        entries = entries.map { entry ->
            WinSettlementDetailEntry(
                id = entry.id,
                quantity = entry.quantity?.toDomain(),
                nameQuantity = entry.nameQuantity?.toDomain(),
                appliesToSomePayersOnly = entry.appliesToSomePayersOnly,
            )
        },
    )
}

/** 將有單位數值映射為保存格式。 */
private fun WinSettlementQuantity.toPersistenceDto() = HistoryWinDetailQuantityPersistenceDto(unitId, amount)

/** 將保存的有單位數值還原。 */
private fun HistoryWinDetailQuantityPersistenceDto.toDomain() = WinSettlementQuantity(unitId, amount)

/** 將胡牌後續決策轉成持久化 DTO。 */
private fun WinRoundDirective.toPersistenceDto(): WinRoundDirectivePersistenceDto = when (this) {
    WinRoundDirective.EndRound -> WinRoundDirectivePersistenceDto.EndRound
    is WinRoundDirective.ContinueRound -> WinRoundDirectivePersistenceDto.ContinueRound(
        newlyFinishedPlayerIds = newlyFinishedPlayerIds.map(Uuid::toString).toSet(),
        nextPlayerId = nextPlayerId.toString(),
        settlementDetail = settlementDetail.name,
        revealsWinnerHands = revealsWinnerHands,
        winnerHandPose = winnerHand.pose.name,
        winnerHandAudience = winnerHand.audience.name,
    )
}

/** 將胡牌後續決策 DTO 還原成 domain 決策。 */
private fun WinRoundDirectivePersistenceDto.toDomain(): WinRoundDirective = when (this) {
    WinRoundDirectivePersistenceDto.EndRound -> WinRoundDirective.EndRound
    is WinRoundDirectivePersistenceDto.ContinueRound -> WinRoundDirective.ContinueRound(
        newlyFinishedPlayerIds = newlyFinishedPlayerIds.map(::parseCanonicalUuid).toSet(),
        nextPlayerId = parseCanonicalUuid(nextPlayerId),
        settlementDetail = ContinuingWinSettlementDetail.valueOf(settlementDetail),
        revealsWinnerHands = revealsWinnerHands,
        winnerHand = WinnerHand(WinnerHandPose.valueOf(winnerHandPose), WinnerHandAudience.valueOf(winnerHandAudience)),
    )
}

/** 將動作結果轉成持久化 DTO。 */
private fun HistoryActionResult.toPersistenceDto() = HistoryActionResultPersistenceDto(
    affectedTileIds = affectedTileIds.map(Uuid::toString),
    newlyRevealedTileIds = newlyRevealedTileIds.map(Uuid::toString),
    remainingWallTileCount = remainingWallTileCount,
    reservedWallTileIds = reservedWallTileIds.map(Uuid::toString),
    scoresByPlayerId = scoresByPlayerId.mapKeys { it.key.toString() },
    nextPlayerId = nextPlayerId.toString(),
)

/** 將動作結果 DTO 還原成 domain 結果。 */
private fun HistoryActionResultPersistenceDto.toDomain() = HistoryActionResult(
    affectedTileIds = affectedTileIds.map(::parseCanonicalUuid),
    newlyRevealedTileIds = newlyRevealedTileIds.map(::parseCanonicalUuid),
    remainingWallTileCount = remainingWallTileCount,
    reservedWallTileIds = reservedWallTileIds.map(::parseCanonicalUuid),
    scoresByPlayerId = scoresByPlayerId.mapKeys { parseCanonicalUuid(it.key) },
    nextPlayerId = parseCanonicalUuid(nextPlayerId),
)
