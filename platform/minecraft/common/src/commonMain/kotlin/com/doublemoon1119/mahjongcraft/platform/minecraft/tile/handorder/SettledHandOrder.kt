package com.doublemoon1119.mahjongcraft.platform.minecraft.tile.handorder

import com.doublemoon1119.mahjongcraft.logic.table.BuiltInPlayerComponents
import com.doublemoon1119.mahjongcraft.logic.table.MahjongPlayer
import com.doublemoon1119.mahjongcraft.logic.table.TableState
import com.doublemoon1119.mahjongcraft.logic.table.WinnerHandPose
import com.doublemoon1119.mahjongcraft.logic.tile.component.TileRegion
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.placement.ArrangedTile
import kotlin.uuid.Uuid

/**
 * 判斷胡牌後本局繼續時，哪些贏家的手牌沿用桌上已經擺出的順序。胡牌演出把手牌理好並攤開，之後蓋起來或維持攤開時，
 * 牌留在原來的格位。
 *
 * 照常立著的手牌不沿用。這樣的贏家還會看著手牌繼續打，共享布局維持與牌面無關的順序。
 */
object SettledHandOrder {
    /**
     * 贏家的手牌是否沿用已經擺出的順序。
     *
     * @param player 玩家。
     * @return 本局繼續後手牌蓋起來或維持攤開的贏家為 true。
     */
    fun appliesTo(player: MahjongPlayer): Boolean = player.components[BuiltInPlayerComponents.WINNER_HAND]?.let { it.pose != WinnerHandPose.STANDING } == true

    /**
     * 算出這一步沿用順序的牌。
     *
     * @param previous 這一步開始時的擺放。呈現端還沒有任何擺放時為 null。
     * @param state 這一步之後的桌況。
     * @return 沿用順序的立牌，每位玩家依已經擺出的順序排列。
     */
    fun after(previous: Map<Uuid, ArrangedTile>?, state: TableState): List<Uuid> {
        if (previous == null) return emptyList()
        return state.players.filter(::appliesTo).flatMap { player ->
            player.hand.tiles
                .mapNotNull { previous[it.id] }
                .filter { it.row.region == TileRegion.HAND && it.row.ownerId == player.id }
                .sortedBy { it.orderInRow }
                .map { it.tileId }
        }
    }
}
