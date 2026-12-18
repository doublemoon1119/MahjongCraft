package com.doublemoon1119.mahjongcraft.logic.module

import com.doublemoon1119.mahjongcraft.logic.base.IdentifiedTile
import com.doublemoon1119.mahjongcraft.logic.table.MahjongPlayer
import com.doublemoon1119.mahjongcraft.logic.table.TableState
import kotlin.uuid.Uuid

/**
 * 玩家放過一次原本合法的和牌時的情境。
 *
 * @property tableState 放過當下、尚未套用這次放過的桌況。
 * @property player 放過和牌的玩家。自摸時手牌含剛摸入的牌。
 * @property winningTile 原本可以和的那張牌：別人打出或加槓的牌，或自己剛摸入的牌。
 * @property discarderId 打出或加槓這張牌的玩家。放過自摸時為 null。
 * @property isRobbingKan 這次放過的是否為搶槓。
 */
data class DeclinedWinContext(
    val tableState: TableState,
    val player: MahjongPlayer,
    val winningTile: IdentifiedTile,
    val discarderId: Uuid?,
    val isRobbingKan: Boolean,
) {
    /** 這次放過的是否為自摸。 */
    val isTsumo: Boolean get() = discarderId == null
}
