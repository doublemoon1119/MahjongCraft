package com.doublemoon1119.mahjongcraft.flow.common.game.model

import com.doublemoon1119.mahjongcraft.logic.base.NamespacedId

/**
 * 平台無關的終局結算呈現請求。
 *
 * @property ruleModuleId 本場使用的規則模組 ID。平台依此選擇呈現方式。
 * @property players 依固定座位順序保存的玩家終局快照。
 */
data class MatchSettlementPresentationRequest(
    val ruleModuleId: String,
    val players: List<MatchSettlementPlayerPresentation>,
) {
    init {
        require(players.isNotEmpty()) { "Match settlement must contain at least one player" }
        require(players.map(MatchSettlementPlayerPresentation::playerId).distinct().size == players.size) {
            "Match settlement player IDs must be unique"
        }
        require(players.map(MatchSettlementPlayerPresentation::finalRank).sorted() == (1..players.size).toList()) {
            "Final ranks must form a complete one-based sequence"
        }
        NamespacedId.requireValid(ruleModuleId) { "Rule module ID must be namespaced: $ruleModuleId" }
    }

    /** [of] 所在的伴生物件。 */
    companion object {
        /**
         * 由已結束的對局產生請求。玩家依桌況的座位順序，最終分數與名次取自 [Game.matchResult]。
         *
         * @param game 已結束的對局，必須有 [Game.matchResult]。
         * @param ruleModuleId 結算這一場的規則模組 ID。
         * @return 請求。
         * @throws IllegalArgumentException 對局沒有終局結果時。
         */
        fun of(game: Game, ruleModuleId: String): MatchSettlementPresentationRequest {
            val result = requireNotNull(game.matchResult) { "Match ${game.matchId} has no final result" }
            val finalById = result.players.associateBy(MatchResultPlayer::playerId)
            return MatchSettlementPresentationRequest(
                ruleModuleId = ruleModuleId,
                players = game.tableState.players.mapIndexed { seatIndex, player ->
                    val final = finalById.getValue(player.id)
                    MatchSettlementPlayerPresentation(
                        playerId = player.id,
                        seatIndex = seatIndex,
                        isAi = final.isAi,
                        initialSeatIndex = player.initialSeatIndex,
                        finalScore = final.finalScore,
                        finalRank = final.rank,
                    )
                },
            )
        }
    }
}
