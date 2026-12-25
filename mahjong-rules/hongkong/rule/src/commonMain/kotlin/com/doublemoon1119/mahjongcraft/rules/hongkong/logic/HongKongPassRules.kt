package com.doublemoon1119.mahjongcraft.rules.hongkong.logic

import com.doublemoon1119.mahjongcraft.logic.base.GameAction
import com.doublemoon1119.mahjongcraft.logic.base.Tile
import com.doublemoon1119.mahjongcraft.logic.component.ComponentPatch
import com.doublemoon1119.mahjongcraft.logic.component.ComponentSet
import com.doublemoon1119.mahjongcraft.logic.table.MahjongPlayer
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.component.HongKongPassedClaims
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.component.HongKongPassedWins
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.component.HongKongPlayerComponents

/**
 * 香港麻將放過牌的限制，到自己下次摸牌前有效。
 *
 * - 過水：放過食糊後，不能食同一種牌，其他聽的牌不受限制。摸到能食糊的牌卻把它打出，也算放過。
 * - 上、碰、槓：打過或放過的牌，會造成包牌時不能再取走同一種。放過的牌最後由誰取走都一樣。
 */
internal object HongKongPassRules {
    /**
     * 判斷玩家目前能不能食別人的這種牌。
     *
     * @param player 玩家。
     * @param tile 別人打出或用來開槓的牌。
     * @return 沒有放過這種牌時為 true。
     */
    fun allowsWin(player: MahjongPlayer, tile: Tile): Boolean = tile !in passedWins(player)

    /**
     * 判斷玩家能不能為了讓別人包牌而取走這種牌。
     *
     * @param player 玩家。
     * @param tile 別人打出的牌。
     * @return 上次摸牌後沒有打過也沒有放過這種牌時為 true。
     */
    fun allowsLiableClaim(player: MahjongPlayer, tile: Tile): Boolean = tile !in passedClaims(player)

    /**
     * 記下剛放過食糊的牌。放過自摸時也先記下，打牌後再由 [afterDiscard] 決定是否保留。
     *
     * @param player 放過食糊的玩家。
     * @param tile 放過的牌。
     * @return 玩家資料的更動。
     */
    fun afterDeclinedWin(player: MahjongPlayer, tile: Tile): ComponentPatch = ComponentPatch.basedOn(
        current = player.components,
        values = ComponentSet.EMPTY.with(HongKongPlayerComponents.PASSED_WINS, HongKongPassedWins(passedWins(player) + tile)),
    )

    /**
     * 記下可以上、碰、槓卻放過的牌。
     *
     * @param player 放過的玩家。
     * @param tile 放過的牌。
     * @return 玩家資料的更動。
     */
    fun afterDeclinedClaim(player: MahjongPlayer, tile: Tile): ComponentPatch = ComponentPatch.basedOn(player.components, values = withPassedClaim(player, tile))

    /**
     * 打牌後記下打出的牌，並更新過水。摸牌的回合只有打出的正是放過的那種牌才算過水。上、碰後的回合沒有摸牌，過水不變。
     *
     * @param player 剛打牌的玩家，牌河與動作紀錄已包含這張牌。
     * @return 玩家資料的更動。
     */
    fun afterDiscard(player: MahjongPlayer): ComponentPatch {
        val discarded = player.discardPile.entries.last().tile.tile
        val previousAction = player.actionHistory.getOrNull(player.actionHistory.lastIndex - 1)
        val claimedThisTurn = previousAction is GameAction.Chi || previousAction is GameAction.Pon
        val passedWins = passedWins(player)
        val keepsPassedWins = passedWins.isEmpty() || claimedThisTurn || discarded in passedWins
        return ComponentPatch.basedOn(
            current = player.components,
            values = withPassedClaim(player, discarded),
            removals = if (keepsPassedWins) emptySet() else setOf(HongKongPlayerComponents.PASSED_WINS),
        )
    }

    /**
     * 解除所有限制，用於自己摸牌與開槓補牌之後。
     *
     * @param player 玩家。
     * @return 玩家資料的更動。
     */
    fun cleared(player: MahjongPlayer): ComponentPatch = ComponentPatch.basedOn(
        current = player.components,
        removals = setOf(HongKongPlayerComponents.PASSED_WINS, HongKongPlayerComponents.PASSED_CLAIMS).filterTo(mutableSetOf()) { player.components[it] != null },
    )

    /** 取得 [player] 尚未解除的過水。 */
    private fun passedWins(player: MahjongPlayer): Set<Tile> = player.components[HongKongPlayerComponents.PASSED_WINS]?.tiles.orEmpty()

    /** 取得 [player] 上次摸牌後打過與放過的牌。 */
    private fun passedClaims(player: MahjongPlayer): Set<Tile> = player.components[HongKongPlayerComponents.PASSED_CLAIMS]?.tiles.orEmpty()

    /** 建立把 [tile] 加入 [player] 打過與放過的牌之後的值。 */
    private fun withPassedClaim(player: MahjongPlayer, tile: Tile): ComponentSet = ComponentSet.EMPTY.with(HongKongPlayerComponents.PASSED_CLAIMS, HongKongPassedClaims(passedClaims(player) + tile))
}
