package com.doublemoon1119.mahjongcraft.rules.sichuan.logic

import com.doublemoon1119.mahjongcraft.logic.base.Tile
import com.doublemoon1119.mahjongcraft.logic.table.MahjongPlayer
import com.doublemoon1119.mahjongcraft.logic.table.TableState
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.component.SichuanPlayerComponents
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.config.SichuanRuleConfig
import kotlin.uuid.Uuid

/**
 * 四川麻將本次一般捨牌可以打出的牌：
 *
 * - 手牌已鎖住時（見 [SichuanWinnerHandLock]）只能打剛摸的牌；
 * - 否則手上還有定缺花色的牌時，只能先打這些牌。
 */
internal object SichuanDiscardRestriction {
    /**
     * 計算可以打出的牌。
     *
     * @param config 規則設定。
     * @param tableState 目前桌況。
     * @param player 即將捨牌的玩家。
     * @return 可以打出的牌。手牌已鎖住而沒有剛摸的牌時為空集合。不限制時為 null。
     */
    fun discardableTileIds(config: SichuanRuleConfig, tableState: TableState, player: MahjongPlayer): Set<Uuid>? {
        if (SichuanWinnerHandLock.isLocked(config, tableState, player)) return setOfNotNull(player.hand.lastDrawn?.id)
        val voidSuit = player.components[SichuanPlayerComponents.VOID_SUIT] ?: return null
        return player.hand.standingTiles
            .filter { (it.tile as? Tile.Numeric)?.suit == voidSuit }
            .mapTo(mutableSetOf()) { it.id }
            .takeIf { it.isNotEmpty() }
    }
}
