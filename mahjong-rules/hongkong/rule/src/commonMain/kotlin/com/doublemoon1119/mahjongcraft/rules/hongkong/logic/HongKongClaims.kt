package com.doublemoon1119.mahjongcraft.rules.hongkong.logic

import com.doublemoon1119.mahjongcraft.logic.base.GameAction
import com.doublemoon1119.mahjongcraft.logic.base.IdentifiedTile
import com.doublemoon1119.mahjongcraft.logic.base.RelativeDirection
import com.doublemoon1119.mahjongcraft.logic.base.Tile
import com.doublemoon1119.mahjongcraft.logic.judgment.SwapCallRestriction

/**
 * 香港麻將以手牌上、碰、明槓一張別人打出的牌的組合。只看牌面，不看牌牆與包牌的限制。
 *
 * 上牌後只剩食換的牌可打時，那種上法不成立。例如手上只有二、三、四、四萬時，不能用二、三萬上一萬。
 */
internal object HongKongClaims {
    /**
     * 列出可以上、碰或明槓的組合。
     *
     * @param standing 不含來源牌的立牌。
     * @param discard 別人打出的牌。
     * @param sourceDirection 打牌者的相對方位。只能上上家的牌。
     * @return 鳴牌動作。
     */
    fun actions(standing: List<IdentifiedTile>, discard: IdentifiedTile, sourceDirection: RelativeDirection): List<GameAction> = buildList {
        val matching = standing.filter { it.tile == discard.tile }
        if (matching.size >= 2) add(GameAction.Pon(discard.id, matching.take(2).map { it.id }))
        if (matching.size == 3) add(GameAction.Kan(GameAction.KanType.OPEN_KAN, discard.id, matching.map { it.id }))
        val number = discard.tile as? Tile.Numeric
        if (number != null && sourceDirection == RelativeDirection.Left) {
            (number.value - 2..number.value).filter { it in 1..7 }.forEach { first ->
                val needed = (first..first + 2).filter { it != number.value }.map { Tile.Numeric(number.suit, it) }
                val partners = needed.mapNotNull { face -> standing.firstOrNull { it.tile == face }?.id }
                val forbidden = SwapCallRestriction.forbiddenTiles(calledTile = number, meldTiles = needed + number, isPon = false)
                val leavesDiscard = standing.any { it.id !in partners && it.tile !in forbidden }
                if (partners.size == needed.size && leavesDiscard) add(GameAction.Chi(discard.id, partners))
            }
        }
    }
}
