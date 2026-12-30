package com.doublemoon1119.mahjongcraft.format.protocol.message

import com.doublemoon1119.mahjongcraft.flow.common.game.history.query.HistoryRoundEventsRequest
import com.doublemoon1119.mahjongcraft.flow.common.game.history.query.HistoryRoundStateRequest
import com.doublemoon1119.mahjongcraft.flow.common.game.history.replay.HistoryReplayFact
import com.doublemoon1119.mahjongcraft.flow.common.game.history.replay.HistoryReplayIdentity
import com.doublemoon1119.mahjongcraft.flow.common.game.history.replay.HistoryReplayMeld
import com.doublemoon1119.mahjongcraft.flow.common.game.history.replay.HistoryReplayPlayerState
import com.doublemoon1119.mahjongcraft.flow.common.game.history.replay.HistoryReplayTransaction
import com.doublemoon1119.mahjongcraft.flow.common.game.history.replay.HistoryReplayWinningHand
import com.doublemoon1119.mahjongcraft.flow.common.game.history.replay.HistoryRoundEvents
import com.doublemoon1119.mahjongcraft.flow.common.game.history.replay.HistoryRoundOutcome
import com.doublemoon1119.mahjongcraft.flow.common.game.history.replay.HistoryRoundPosition
import com.doublemoon1119.mahjongcraft.flow.common.game.history.replay.HistoryRoundState
import com.doublemoon1119.mahjongcraft.flow.common.game.history.replay.HistoryTransitionDirective
import com.doublemoon1119.mahjongcraft.flow.common.game.history.replay.HistoryWinDetailField
import com.doublemoon1119.mahjongcraft.flow.common.game.history.replay.HistoryWinDetailValue
import com.doublemoon1119.mahjongcraft.flow.common.game.history.replay.HistoryWinnerDetails
import com.doublemoon1119.mahjongcraft.flow.common.game.model.WinSettlementQuantity
import com.doublemoon1119.mahjongcraft.format.protocol.api.extension.v0.NetworkDtoConverter
import com.doublemoon1119.mahjongcraft.format.protocol.conversion.platform.NetworkJson
import com.doublemoon1119.mahjongcraft.format.protocol.conversion.toDto
import com.doublemoon1119.mahjongcraft.format.protocol.model.RuleDecisionTimingDto
import com.doublemoon1119.mahjongcraft.format.protocol.model.toDto
import com.doublemoon1119.mahjongcraft.format.protocol.snapshot.toDto

/**
 * 將單局事件請求 DTO 映射為 Flow 要求。
 *
 * @return 可交給 Flow use case 驗證的查詢要求。
 */
fun HistoryRoundEventsRequestDto.toDomain(): HistoryRoundEventsRequest = HistoryRoundEventsRequest(
    matchId = matchId.toHistoryUuid(),
    scope = scope.toDomain(),
    roundNumber = roundNumber,
    startTransactionIndex = startTransactionIndex,
    limit = limit,
)

/**
 * 將單局桌況請求 DTO 映射為 Flow 要求。
 *
 * @return 可交給 Flow use case 驗證的查詢要求。
 */
fun HistoryRoundStateRequestDto.toDomain(): HistoryRoundStateRequest = HistoryRoundStateRequest(
    matchId = matchId.toHistoryUuid(),
    scope = scope.toDomain(),
    roundNumber = roundNumber,
    position = position.toDomain(),
    count = count,
    includeStepFrames = includeStepFrames,
)

/**
 * 將網路局內位置映射為 Flow 位置。
 *
 * @return 轉換後的資料。
 */
fun HistoryRoundPositionDto.toDomain(): HistoryRoundPosition = when (this) {
    HistoryRoundPositionDto.Initial -> HistoryRoundPosition.Initial
    is HistoryRoundPositionDto.AfterTransaction -> HistoryRoundPosition.AfterTransaction(index)
}

/**
 * 將 Flow 局內位置映射為網路位置。
 *
 * @return 轉換後的資料。
 */
fun HistoryRoundPosition.toDto(): HistoryRoundPositionDto = when (this) {
    HistoryRoundPosition.Initial -> HistoryRoundPositionDto.Initial
    is HistoryRoundPosition.AfterTransaction -> HistoryRoundPositionDto.AfterTransaction(index)
}

/**
 * 將 Flow 單局事件映射為網路 DTO。
 *
 * @param registries 已登記的公開特徵轉換。
 * @return 可公開傳輸的事件 DTO。
 */
fun HistoryRoundEvents.toDto(registries: NetworkDtoConverter): HistoryRoundEventsDto = HistoryRoundEventsDto(
    identity = identity.toDto(),
    roundNumber = roundNumber,
    transactions = transactions.map { it.toDto(registries) },
    nextTransactionIndex = nextTransactionIndex,
    transactionCount = transactionCount,
    tileCatalog = tileCatalog.tiles.map { it.toDto(registries) },
)

/**
 * 將 Replay 對局識別資料映射為網路 DTO。
 *
 * @return 不含私有狀態的對局識別 DTO。
 */
private fun HistoryReplayIdentity.toDto(): HistoryReplayIdentityDto = HistoryReplayIdentityDto(
    matchId = matchId.toString(),
    venueId = venueId.toString(),
    players = players.map { HistoryReplayPlayerIdentityDto(it.initialSeatIndex, it.playerId.toString(), it.aiStrategyKey) },
)

/**
 * 將 Replay 交易映射為網路 DTO。
 *
 * @param registries 已登記的公開特徵轉換。
 * @return 可序列化的交易 DTO。
 */
private fun HistoryReplayTransaction.toDto(registries: NetworkDtoConverter): HistoryReplayTransactionDto = HistoryReplayTransactionDto(
    index = index,
    occurredAtEpochMillis = occurredAtEpochMillis,
    isOpening = isOpening,
    declaredTileCountAfter = declaredTileCountAfter,
    facts = facts.map { it.toDto(registries) },
)

/**
 * 將 Replay 語意事實映射為不含原始 payload 的網路 DTO。
 *
 * @param registries 已登記的公開特徵轉換。
 * @return 可公開傳輸的事實 DTO。
 */
private fun HistoryReplayFact.toDto(registries: NetworkDtoConverter): HistoryReplayFactDto = when (this) {
    is HistoryReplayFact.KnownAction -> HistoryReplayFactDto.KnownAction(typeKey, actorSeat, actionType, directTiles.map { it.tileIndex }, revealedTiles.map { it.tileIndex }, extensionTypeId)
    is HistoryReplayFact.ActionScored -> HistoryReplayFactDto.ActionScored(
        typeKey = typeKey,
        actorSeat = actorSeat,
        actionType = actionType,
        extensionTypeId = extensionTypeId,
        reasonId = reasonId,
        scoreDeltasBySeat = scoreDeltasBySeat,
        potDeposit = potDeposit,
    )
    is HistoryReplayFact.Reaction -> HistoryReplayFactDto.Reaction(typeKey, actionType, resolvedActorSeat)
    is HistoryReplayFact.RuleDecision -> HistoryReplayFactDto.RuleDecision(
        typeKey = typeKey,
        timing = RuleDecisionTimingDto.valueOf(timing.name),
        stepId = stepId,
        stepIndex = stepIndex,
        nextStepId = nextStepId,
        actorSeat = actorSeat,
        optionId = optionId,
        passed = passed,
    )
    is HistoryReplayFact.TileReplacementRound -> HistoryReplayFactDto.TileReplacementRound(
        typeKey = typeKey,
        timing = RuleDecisionTimingDto.valueOf(timing.name),
        round = round,
        removals = removals.map { removal -> HistoryReplayFactDto.TileReplacementRound.Removal(removal.seat, removal.tiles.map { it.tileIndex }) },
    )
    is HistoryReplayFact.DiceRolled -> HistoryReplayFactDto.DiceRolled(typeKey, rollIndex, actorSeat, dice)
    is HistoryReplayFact.Completion -> HistoryReplayFactDto.Completion(typeKey, outcome?.toDto(registries))
    is HistoryReplayFact.WinContinuation -> HistoryReplayFactDto.WinContinuation(typeKey, roundContinues, revealsWinnerHands)
    is HistoryReplayFact.RuleEffect -> HistoryReplayFactDto.RuleEffect(typeKey, reasonId, outcome?.toDto(registries))
    is HistoryReplayFact.Opaque -> HistoryReplayFactDto.Opaque(typeKey, actorSeat, directTiles.map { it.tileIndex }, revealedTiles.map { it.tileIndex })
}

/**
 * 將局結算結果映射為網路 DTO。
 *
 * @param registries 已登記的公開特徵轉換。
 * @return 可公開傳輸的結算 DTO。
 */
private fun HistoryRoundOutcome.toDto(registries: NetworkDtoConverter): HistoryRoundOutcomeDto = HistoryRoundOutcomeDto(
    reasonId = reasonId,
    beneficiarySeats = beneficiarySeats,
    scoresBySeat = scoresBySeat,
    classification = classification?.name,
    responsibleSeats = responsibleSeats,
    transitionDirective = transitionDirective?.typeId,
    nextDealerSeat = (transitionDirective as? HistoryTransitionDirective.PassTo)?.nextDealerSeat,
    scoreChangesBySeat = scoreChangesBySeat,
    winnerDetails = winnerDetails.map { it.toDto(registries) },
    earlierWinnerSeats = earlierWinnerSeats,
    winningTile = winningTile?.tileIndex,
    settlementStatusIdsBySeat = settlementStatusIdsBySeat,
    paymentReasonsBySeat = paymentReasonsBySeat.mapValues { (_, reasons) -> reasons.map { HistoryPaymentReasonDto(it.reasonId, it.amount) } },
    roundTotal = roundTotal.map { row ->
        HistoryRoundTotalRowDto(
            seat = row.seatIndex,
            previousScore = row.previousScore,
            currentScore = row.currentScore,
            lines = row.lines.map { HistoryPaymentReasonDto(it.reasonId, it.amount) },
        )
    },
)

/**
 * 將歷史贏家詳情映射為網路 DTO。
 *
 * @param registries 已登記的公開特徵轉換。
 * @return 可公開傳輸的贏家詳情。
 */
private fun HistoryWinnerDetails.toDto(registries: NetworkDtoConverter): HistoryWinnerDetailsDto = HistoryWinnerDetailsDto(
    seatIndex = seatIndex,
    detailFields = detailFields.map { it.toDto(registries) },
    hand = hand?.toDto(),
)

/**
 * 將歷史胡牌手牌映射為網路 DTO。
 *
 * @return 轉換後的資料。
 */
private fun HistoryReplayWinningHand.toDto(): HistoryReplayWinningHandDto = HistoryReplayWinningHandDto(
    standingTiles = standingTiles.map { it.tileIndex },
    winningTile = winningTile?.tileIndex,
)

/**
 * 將歷史胡牌詳情欄位映射為網路 DTO。
 *
 * @param registries 已登記的公開特徵轉換。
 * @return 可公開傳輸的詳情欄位。
 */
private fun HistoryWinDetailField.toDto(registries: NetworkDtoConverter): HistoryWinDetailFieldDto = HistoryWinDetailFieldDto(id, value.toDto(registries))

/**
 * 將歷史胡牌詳情值映射為網路 DTO。
 *
 * @param registries 已登記的公開特徵轉換。
 * @return 可公開傳輸的詳情值。
 */
private fun HistoryWinDetailValue.toDto(registries: NetworkDtoConverter): HistoryWinDetailValueDto = when (this) {
    is HistoryWinDetailValue.Quantities -> HistoryWinDetailValueDto.Quantities(quantities.map { it.toDto() })
    is HistoryWinDetailValue.Entries -> HistoryWinDetailValueDto.Entries(
        entries = entries.map { entry ->
            HistoryWinDetailValueDto.Entries.EntryDto(
                id = entry.id,
                quantity = entry.quantity?.toDto(),
                nameQuantity = entry.nameQuantity?.toDto(),
                appliesToSomePayersOnly = entry.appliesToSomePayersOnly,
            )
        },
    )
    is HistoryWinDetailValue.TileFaces -> HistoryWinDetailValueDto.TileFaces(faces.map { it.toDto(registries) })
}

/**
 * 將有單位數值映射為網路 DTO。
 *
 * @return 轉換後的資料。
 */
internal fun WinSettlementQuantity.toDto(): HistoryWinDetailQuantityDto = HistoryWinDetailQuantityDto(unitId, amount)

/**
 * 將 Flow 單局桌況映射為網路 DTO。
 *
 * @param registries 已登記的公開特徵轉換。
 * @return 可公開傳輸的桌況 DTO。
 */
fun HistoryRoundState.toDto(registries: NetworkDtoConverter): HistoryRoundStateDto = HistoryRoundStateDto(
    identity = identity.toDto(),
    roundNumber = roundNumber,
    position = position.toDto(),
    tileCatalog = tileCatalog.tiles.map { it.toDto(registries) },
    players = players.map { it.toDto() },
    wallTiles = wallTiles.map { it.tileIndex },
    reservedTiles = reservedTiles.map { it.tileIndex },
    currentPlayerSeat = currentPlayerSeat,
    dealerSeat = dealerSeat,
    prevalentWind = prevalentWind.toDto(),
    roundPosition = roundPosition.toDto(),
    comboCount = comboCount,
    finishedPlayerSeats = finishedPlayerSeats,
    hasPendingReaction = hasPendingReaction,
    hasPendingRobbingReaction = hasPendingRobbingReaction,
    outcome = outcome?.toDto(registries),
    wallPlacements = wallPlacements?.entries?.associate { (tile, placement) -> tile.tileIndex to placement.toDto() },
    discardOrder = discardOrder.map { it.tileIndex },
    tilePoses = tilePoses.entries.associate { (tile, pose) -> tile.tileIndex to pose.toDto() },
    presentationNotes = presentationNotes,
    stepFrames = stepFrames.map { frame ->
        val state = frame.state
        HistoryReplayStepFrameDto(
            players = state.players.map { it.toDto() },
            wallTiles = state.wallTiles.map { it.tileIndex },
            reservedTiles = state.reservedTiles.map { it.tileIndex },
            currentPlayerSeat = state.currentPlayerSeat,
            wallPlacements = state.wallPlacements?.entries?.associate { (tile, placement) -> tile.tileIndex to placement.toDto() },
            discardOrder = state.discardOrder.map { it.tileIndex },
            tilePoses = state.tilePoses.entries.associate { (tile, pose) -> tile.tileIndex to pose.toDto() },
            presentationNotes = state.presentationNotes,
            sortedSeats = frame.sortedSeats,
            tileFaces = state.tileCatalog.tiles.withIndex()
                .filter { (index, face) -> face != tileCatalog.tiles.getOrNull(index) }
                .associate { (index, face) -> index to face.toDto(registries) },
        )
    },
)

/**
 * 將 Replay 玩家桌況映射為網路 DTO。
 *
 * @return 可公開傳輸的玩家桌況 DTO。
 */
private fun HistoryReplayPlayerState.toDto(): HistoryReplayPlayerStateDto = HistoryReplayPlayerStateDto(
    initialSeatIndex = initialSeatIndex,
    handTiles = handTiles.map { it.tileIndex },
    melds = melds.map { it.toDto() },
    lastDrawn = lastDrawn?.tileIndex,
    discards = discards.map { HistoryReplayDiscardDto(it.tile.tileIndex, it.isTaken, it.markers, it.isDiscardedFromDraw) },
    score = score,
    seatWind = seatWind.toDto(),
    tileAreas = tileAreas.map { area -> HistoryReplayTileAreaDto(area.areaId, area.tiles.map { it.tileIndex }) },
)

/**
 * 將 Replay 副露映射為網路 DTO。
 *
 * @return 可公開傳輸的副露 DTO。
 */
private fun HistoryReplayMeld.toDto(): HistoryReplayMeldDto = HistoryReplayMeldDto(
    type = type.toDto(),
    tiles = tiles.map { it.tileIndex },
    sourceTile = sourceTile?.tileIndex,
    sourceDirection = sourceDirection?.toDto(),
    faceDownTileIds = faceDownTileIds.map { it.tileIndex }.toSet(),
    publiclyRevealedTileIds = publiclyRevealedTileIds.map { it.tileIndex }.toSet(),
)

/**
 * 將事件查詢要求 DTO 編碼成傳輸字串。
 *
 * @param json 使用的 JSON codec。
 * @return 編碼後的要求字串。
 */
fun HistoryRoundEventsRequestDto.encode(json: NetworkJson): String = json.encodeToString(HistoryRoundEventsRequestDto.serializer(), this)

/**
 * 將傳輸字串解碼為單局事件請求 DTO。
 *
 * @param json 使用的 JSON codec。
 * @return 解碼後的請求 DTO。
 */
fun String.decodeHistoryRoundEventsRequest(json: NetworkJson): HistoryRoundEventsRequestDto = json.decodeFromString(HistoryRoundEventsRequestDto.serializer(), this)

/**
 * 將桌況查詢要求 DTO 編碼成傳輸字串。
 *
 * @param json 使用的 JSON codec。
 * @return 編碼後的要求字串。
 */
fun HistoryRoundStateRequestDto.encode(json: NetworkJson): String = json.encodeToString(HistoryRoundStateRequestDto.serializer(), this)

/**
 * 將傳輸字串解碼為單局桌況請求 DTO。
 *
 * @param json 使用的 JSON codec。
 * @return 解碼後的請求 DTO。
 */
fun String.decodeHistoryRoundStateRequest(json: NetworkJson): HistoryRoundStateRequestDto = json.decodeFromString(HistoryRoundStateRequestDto.serializer(), this)
