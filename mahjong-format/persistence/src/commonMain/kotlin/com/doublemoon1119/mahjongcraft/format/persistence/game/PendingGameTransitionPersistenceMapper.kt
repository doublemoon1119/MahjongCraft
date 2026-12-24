package com.doublemoon1119.mahjongcraft.format.persistence.game

import com.doublemoon1119.mahjongcraft.flow.common.game.model.PendingGameTransition
import com.doublemoon1119.mahjongcraft.format.persistence.api.extension.v0.toDomain
import com.doublemoon1119.mahjongcraft.format.persistence.api.extension.v0.toPersistenceDto
import com.doublemoon1119.mahjongcraft.format.persistence.game.PendingGameTransitionPersistenceDto.Type
import com.doublemoon1119.mahjongcraft.logic.table.TableState

/**
 * 將領域層待完成流程轉換為 persistence DTO。
 *
 * @param encodeTableState 以權威桌況 codec 保存 [PendingGameTransition.ConcludeRound.previousTableState]。
 * @return 轉換後的結果。
 */
fun PendingGameTransition.toPersistenceDto(encodeTableState: (TableState) -> TableStatePersistenceDto): PendingGameTransitionPersistenceDto = when (this) {
    is PendingGameTransition.ResolveExhaustedWall -> instanceDto(Type.RESOLVE_EXHAUSTED_WALL, instance)

    PendingGameTransition.AdvanceRound -> simpleDto(Type.ADVANCE_ROUND)

    PendingGameTransition.SettleExhaustiveDraw -> simpleDto(Type.SETTLE_EXHAUSTIVE_DRAW)

    is PendingGameTransition.ConcludeRound -> PendingGameTransitionPersistenceDto(
        type = Type.CONCLUDE_ROUND,
        instance = instance,
        previousTableState = encodeTableState(previousTableState),
        winBasis = winBasis?.toPersistenceDto(),
    )

    is PendingGameTransition.BeginRoundEndDecision -> instanceDto(Type.BEGIN_ROUND_END_DECISION, instance)

    is PendingGameTransition.AwaitContinuationPresentation -> instanceDto(Type.AWAIT_CONTINUATION_PRESENTATION, instance).copy(wonTile = wonTile?.toPersistenceDto())

    PendingGameTransition.ReturnToRoom -> simpleDto(Type.RETURN_TO_ROOM)
}

/**
 * 將 persistence DTO 還原為領域層待完成流程。
 *
 * @param decodeTableState 以權威桌況 codec 還原 [PendingGameTransition.ConcludeRound.previousTableState]。
 * @return 轉換後的結果。
 * @throws IllegalArgumentException 欄位與種類不符時，例如缺少必填的實例編號，或不帶參數的種類帶了欄位。
 */
fun PendingGameTransitionPersistenceDto.toDomain(decodeTableState: (TableStatePersistenceDto) -> TableState): PendingGameTransition = when (type) {
    Type.RESOLVE_EXHAUSTED_WALL -> PendingGameTransition.ResolveExhaustedWall(instance = requireOnlyInstance())

    Type.ADVANCE_ROUND -> requireNoFields().let { PendingGameTransition.AdvanceRound }

    Type.SETTLE_EXHAUSTIVE_DRAW -> requireNoFields().let { PendingGameTransition.SettleExhaustiveDraw }

    Type.CONCLUDE_ROUND -> PendingGameTransition.ConcludeRound(
        instance = requireNotNull(instance) { "Pending transition $type must have an instance" },
        previousTableState = decodeTableState(requireNotNull(previousTableState) { "Pending transition $type must have a previous table state" }),
        winBasis = winBasis?.toDomain(),
    ).also { require(wonTile == null) { "Pending transition $type must not have a won tile" } }

    Type.BEGIN_ROUND_END_DECISION -> PendingGameTransition.BeginRoundEndDecision(instance = requireOnlyInstance())

    Type.AWAIT_CONTINUATION_PRESENTATION -> PendingGameTransition.AwaitContinuationPresentation(
        instance = copy(wonTile = null).requireOnlyInstance(),
        wonTile = wonTile?.toDomain(),
    )

    Type.RETURN_TO_ROOM -> requireNoFields().let { PendingGameTransition.ReturnToRoom }
}

/**
 * 建立不帶參數的待完成流程 DTO。
 *
 * @param type 待完成流程類型。
 * @return 其他欄位都是 null 的 DTO。
 */
private fun simpleDto(type: Type): PendingGameTransitionPersistenceDto = PendingGameTransitionPersistenceDto(
    type = type,
    instance = null,
    previousTableState = null,
    winBasis = null,
)

/**
 * 建立只帶實例編號的待完成流程 DTO。
 *
 * @param type 待完成流程類型。
 * @param instance 實例編號。
 * @return 其他欄位都是 null 的 DTO。
 */
private fun instanceDto(type: Type, instance: Long): PendingGameTransitionPersistenceDto = PendingGameTransitionPersistenceDto(
    type = type,
    instance = instance,
    previousTableState = null,
    winBasis = null,
)

/**
 * 確認只帶實例編號的種類沒有其他欄位。
 *
 * @return 實例編號。
 * @throws IllegalArgumentException 缺少實例編號或帶了其他欄位時。
 */
private fun PendingGameTransitionPersistenceDto.requireOnlyInstance(): Long {
    require(previousTableState == null && winBasis == null && wonTile == null) { "Pending transition $type must only have an instance" }
    return requireNotNull(instance) { "Pending transition $type must have an instance" }
}

/**
 * 確認不帶參數的種類沒有任何欄位。
 *
 * @throws IllegalArgumentException 有任何欄位時。
 */
private fun PendingGameTransitionPersistenceDto.requireNoFields() {
    require(instance == null && previousTableState == null && winBasis == null && wonTile == null) { "Pending transition $type must not have fields" }
}
