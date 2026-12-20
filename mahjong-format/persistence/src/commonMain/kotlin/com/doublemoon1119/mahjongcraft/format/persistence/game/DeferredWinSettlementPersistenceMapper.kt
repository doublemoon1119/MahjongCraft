package com.doublemoon1119.mahjongcraft.format.persistence.game

import com.doublemoon1119.mahjongcraft.flow.api.extension.v0.parseCanonicalUuid
import com.doublemoon1119.mahjongcraft.flow.common.game.model.MeldPresentation
import com.doublemoon1119.mahjongcraft.flow.common.game.model.ScoreRankingPlayer
import com.doublemoon1119.mahjongcraft.flow.common.game.model.ScoreRankingPresentation
import com.doublemoon1119.mahjongcraft.flow.common.game.model.WinSettlementDetailField
import com.doublemoon1119.mahjongcraft.flow.common.game.model.WinSettlementPresentationRequest
import com.doublemoon1119.mahjongcraft.flow.common.game.model.WinSettlementWinnerPresentation
import com.doublemoon1119.mahjongcraft.format.persistence.api.extension.v0.toDomain
import com.doublemoon1119.mahjongcraft.format.persistence.api.extension.v0.toPersistenceDto
import com.doublemoon1119.mahjongcraft.format.persistence.component.platform.ComponentViewPersistenceRegistry
import com.doublemoon1119.mahjongcraft.logic.table.SettlementPaymentReason
import kotlin.uuid.Uuid

/**
 * 將留到本局結束才列出的胡牌結算轉換成 persistence DTO。
 *
 * @param componentViews 詳情欄位中牌面特徵的保存轉換。
 * @return 轉換後的結果。
 */
fun WinSettlementPresentationRequest.toDeferredPersistenceDto(componentViews: ComponentViewPersistenceRegistry): DeferredWinSettlementPersistenceDto = DeferredWinSettlementPersistenceDto(
    outcomeId = outcomeId,
    ruleModuleId = ruleModuleId,
    isTsumo = isTsumo,
    winners = winners.map { winner ->
        DeferredWinSettlementPersistenceDto.Winner(
            playerId = winner.playerId.toString(),
            seatIndex = winner.seatIndex,
            responsiblePlayerId = winner.responsiblePlayerId?.toString(),
            totalScore = winner.totalScore,
            standingTileIds = winner.standingTileIds.map(Uuid::toString),
            melds = winner.melds.map { meld ->
                DeferredWinSettlementPersistenceDto.Meld(
                    type = meld.type.toPersistenceDto(),
                    tileIds = meld.tileIds.map(Uuid::toString),
                    calledTileId = meld.calledTileId?.toString(),
                    sourceDirection = meld.sourceDirection.toPersistenceDto(),
                    allTilesFaceDown = meld.allTilesFaceDown,
                    faceDownTileIds = meld.faceDownTileIds.mapTo(mutableSetOf(), Uuid::toString),
                )
            },
            winningTileId = winner.winningTileId?.toString(),
            detailFields = winner.detailFields.map { field -> HistoryWinDetailFieldPersistenceDto(field.id, field.value.toPersistenceDto(componentViews)) },
        )
    },
    ranking = ranking.players.map { player ->
        DeferredWinSettlementPersistenceDto.RankingPlayer(
            playerId = player.playerId.toString(),
            seatIndex = player.seatIndex,
            isAi = player.isAi,
            previousScore = player.previousScore,
            currentScore = player.currentScore,
            previousRank = player.previousRank,
            currentRank = player.currentRank,
        )
    },
    includesWinnerDetails = includesWinnerDetails,
    paymentReasonsByPlayerId = paymentReasonsByPlayerId.entries.associate { (playerId, reasons) ->
        playerId.toString() to reasons.map { SettlementPaymentReasonPersistenceDto(it.reasonId, it.amount) }
    },
    detailsUnavailable = detailsUnavailable,
)

/**
 * 將 persistence DTO 還原成留到本局結束才列出的胡牌結算，不執行規則計算。
 *
 * @param componentViews 詳情欄位中牌面特徵的保存轉換。
 * @return 轉換後的結果。
 */
fun DeferredWinSettlementPersistenceDto.toDomain(componentViews: ComponentViewPersistenceRegistry): WinSettlementPresentationRequest = WinSettlementPresentationRequest(
    outcomeId = outcomeId,
    ruleModuleId = ruleModuleId,
    isTsumo = isTsumo,
    winners = winners.map { winner ->
        WinSettlementWinnerPresentation(
            playerId = parseCanonicalUuid(winner.playerId),
            seatIndex = winner.seatIndex,
            responsiblePlayerId = winner.responsiblePlayerId?.let(::parseCanonicalUuid),
            totalScore = winner.totalScore,
            standingTileIds = winner.standingTileIds.map(::parseCanonicalUuid),
            melds = winner.melds.map { meld ->
                MeldPresentation(
                    type = meld.type.toDomain(),
                    tileIds = meld.tileIds.map(::parseCanonicalUuid),
                    calledTileId = meld.calledTileId?.let(::parseCanonicalUuid),
                    sourceDirection = meld.sourceDirection.toDomain(),
                    allTilesFaceDown = meld.allTilesFaceDown,
                    faceDownTileIds = meld.faceDownTileIds.mapTo(mutableSetOf(), ::parseCanonicalUuid),
                )
            },
            winningTileId = winner.winningTileId?.let(::parseCanonicalUuid),
            detailFields = winner.detailFields.map { field -> WinSettlementDetailField(field.id, field.value.toDomain(componentViews)) },
        )
    },
    ranking = ScoreRankingPresentation(
        players = ranking.map { player ->
            ScoreRankingPlayer(
                playerId = parseCanonicalUuid(player.playerId),
                seatIndex = player.seatIndex,
                isAi = player.isAi,
                previousScore = player.previousScore,
                currentScore = player.currentScore,
                previousRank = player.previousRank,
                currentRank = player.currentRank,
            )
        },
    ),
    includesWinnerDetails = includesWinnerDetails,
    paymentReasonsByPlayerId = paymentReasonsByPlayerId.entries.associate { (playerId, reasons) ->
        parseCanonicalUuid(playerId) to reasons.map { SettlementPaymentReason(it.reasonId, it.amount) }
    },
    detailsUnavailable = detailsUnavailable,
)
