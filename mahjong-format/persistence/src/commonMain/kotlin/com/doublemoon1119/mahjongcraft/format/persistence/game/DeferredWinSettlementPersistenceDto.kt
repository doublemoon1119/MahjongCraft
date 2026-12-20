package com.doublemoon1119.mahjongcraft.format.persistence.game

import com.doublemoon1119.mahjongcraft.flow.common.game.model.WinSettlementPresentationRequest
import com.doublemoon1119.mahjongcraft.format.persistence.api.extension.v0.RelativeDirectionPersistenceDto
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * 留到本局結束才列出的一次胡牌結算（[WinSettlementPresentationRequest]）的 persistence DTO。
 *
 * @property outcomeId 和牌結果 ID。
 * @property ruleModuleId 規則模組 ID。
 * @property isTsumo 是否為自摸。
 * @property winners 贏家詳情。
 * @property ranking 結算前後的分數與名次。
 * @property includesWinnerDetails 是否列出贏家詳情。
 * @property paymentReasonsByPlayerId 以玩家 UUID 字串索引、依原因逐筆列出的收付。
 * @property detailsUnavailable 至少一位贏家的規則詳情解析失敗。
 */
@Serializable
@SerialName("deferred_win_settlement")
data class DeferredWinSettlementPersistenceDto(
    val outcomeId: String,
    val ruleModuleId: String,
    val isTsumo: Boolean,
    val winners: List<Winner>,
    val ranking: List<RankingPlayer>,
    val includesWinnerDetails: Boolean,
    val paymentReasonsByPlayerId: Map<String, List<SettlementPaymentReasonPersistenceDto>>,
    val detailsUnavailable: Boolean,
) {
    /**
     * 一位贏家的結算詳情。
     *
     * @property playerId 贏家 UUID 字串。
     * @property seatIndex 座位索引。
     * @property responsiblePlayerId 責任玩家 UUID 字串。沒有時為 null。
     * @property totalScore 這次胡牌的總分。
     * @property standingTileIds 立牌的牌張 UUID 字串。
     * @property melds 副露。
     * @property winningTileId 和牌張 UUID 字串。沒有時為 null。
     * @property detailFields 規則提供的詳情欄位。
     */
    @Serializable
    @SerialName("deferred_win_settlement_winner")
    data class Winner(
        val playerId: String,
        val seatIndex: Int,
        val responsiblePlayerId: String?,
        val totalScore: Int,
        val standingTileIds: List<String>,
        val melds: List<Meld>,
        val winningTileId: String?,
        val detailFields: List<HistoryWinDetailFieldPersistenceDto>,
    )

    /**
     * 結算列出的一組副露。
     *
     * @property type 副露種類。
     * @property tileIds 牌張 UUID 字串。
     * @property calledTileId 鳴入的牌 UUID 字串。沒有時為 null。
     * @property sourceDirection 鳴牌來源的相對方向。
     * @property allTilesFaceDown 是否整組蓋著。
     * @property faceDownTileIds 蓋著的牌張 UUID 字串。
     */
    @Serializable
    @SerialName("deferred_win_settlement_meld")
    data class Meld(
        val type: MeldTypePersistenceDto,
        val tileIds: List<String>,
        val calledTileId: String?,
        val sourceDirection: RelativeDirectionPersistenceDto,
        val allTilesFaceDown: Boolean,
        val faceDownTileIds: Set<String>,
    )

    /**
     * 一位玩家結算前後的分數與名次。
     *
     * @property playerId 玩家 UUID 字串。
     * @property seatIndex 座位索引。
     * @property isAi 是否由 AI 操控。
     * @property previousScore 結算前分數。
     * @property currentScore 結算後分數。
     * @property previousRank 結算前名次。
     * @property currentRank 結算後名次。
     */
    @Serializable
    @SerialName("deferred_win_settlement_ranking_player")
    data class RankingPlayer(
        val playerId: String,
        val seatIndex: Int,
        val isAi: Boolean,
        val previousScore: Int,
        val currentScore: Int,
        val previousRank: Int,
        val currentRank: Int,
    )
}
