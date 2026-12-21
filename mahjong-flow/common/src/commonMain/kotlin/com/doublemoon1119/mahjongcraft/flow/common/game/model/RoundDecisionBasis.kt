package com.doublemoon1119.mahjongcraft.flow.common.game.model

import com.doublemoon1119.mahjongcraft.logic.MahjongCraftPlatformApi
import kotlin.uuid.Uuid

/**
 * 某一筆交易讀到的局與決策修訂，用來確認之後的處理仍針對同一個局面。只給 MahjongCraft 與平台使用。
 *
 * @property gameId 場地。
 * @property matchId 場次。
 * @property roundSerial 局序。
 * @property openingGeneration 開局世代。
 * @property decisionRevision 決策修訂。
 */
@MahjongCraftPlatformApi
data class RoundDecisionBasis(
    val gameId: Uuid,
    val matchId: Uuid,
    val roundSerial: Int,
    val openingGeneration: Long,
    val decisionRevision: Long,
) {
    /**
     * [game] 是否與這份依據屬於同一場地、同一場次、同一局與同一開局世代。不比較決策修訂。
     *
     * @param game 要比對的對局。
     * @return 同一局時為 true。
     */
    fun isSameRound(game: Game): Boolean = game.id == gameId &&
        game.matchId == matchId &&
        game.tableState.roundSerial == roundSerial &&
        game.openingGeneration == openingGeneration

    /**
     * [game] 是否仍是這份依據讀到的局面：同一局且決策修訂相同。
     *
     * @param game 要比對的對局。
     * @return 局面仍相同時為 true。
     */
    fun matches(game: Game): Boolean = isSameRound(game) && game.decisionRevision == decisionRevision

    /** 從對局取得依據的建立方式。 */
    @MahjongCraftPlatformApi
    companion object {
        /**
         * 取 [game] 目前的局與決策修訂。
         *
         * @param game 交易讀到的對局。
         * @return 這份對局的依據。
         */
        fun of(game: Game): RoundDecisionBasis = RoundDecisionBasis(
            gameId = game.id,
            matchId = game.matchId,
            roundSerial = game.tableState.roundSerial,
            openingGeneration = game.openingGeneration,
            decisionRevision = game.decisionRevision,
        )
    }
}
