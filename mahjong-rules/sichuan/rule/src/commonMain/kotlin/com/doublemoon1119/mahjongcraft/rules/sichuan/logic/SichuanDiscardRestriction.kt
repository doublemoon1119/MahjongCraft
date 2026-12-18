package com.doublemoon1119.mahjongcraft.rules.sichuan.logic

import com.doublemoon1119.mahjongcraft.logic.base.Tile
import com.doublemoon1119.mahjongcraft.logic.table.MahjongPlayer
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.component.SichuanPlayerComponents
import kotlin.uuid.Uuid

/** 四川麻將本次一般捨牌可以打出的牌：手上還有定缺花色的牌時，只能先打這些牌。 */
internal object SichuanDiscardRestriction {
    /**
     * 計算可以打出的牌。
     *
     * @param player 即將捨牌的玩家。
     * @return 可以打出的牌。不限制時為 null。
     */
    fun discardableTileIds(player: MahjongPlayer): Set<Uuid>? {
        val voidSuit = player.components[SichuanPlayerComponents.VOID_SUIT] ?: return null
        return player.hand.standingTiles
            .filter { (it.tile as? Tile.Numeric)?.suit == voidSuit }
            .mapTo(mutableSetOf()) { it.id }
            .takeIf { it.isNotEmpty() }
    }
}
