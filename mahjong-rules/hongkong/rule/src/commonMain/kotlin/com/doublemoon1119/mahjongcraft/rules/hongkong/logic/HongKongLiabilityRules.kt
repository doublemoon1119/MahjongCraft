package com.doublemoon1119.mahjongcraft.rules.hongkong.logic

import com.doublemoon1119.mahjongcraft.logic.base.Hand
import com.doublemoon1119.mahjongcraft.logic.base.MeldType
import com.doublemoon1119.mahjongcraft.logic.base.Tile
import com.doublemoon1119.mahjongcraft.logic.judgment.HonorSet
import com.doublemoon1119.mahjongcraft.logic.judgment.HonorSetCompletionDetector
import com.doublemoon1119.mahjongcraft.logic.table.MahjongPlayer
import com.doublemoon1119.mahjongcraft.logic.table.TableState
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.component.HongKongLiabilityKind
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.component.HongKongPlayerComponents
import kotlin.uuid.Uuid

/** 香港麻將十二章包與大三元包的成立條件。 */
internal object HongKongLiabilityRules {
    /**
     * 判斷取走別人打出的牌會不會讓打牌者包牌。
     *
     * 暗槓也算一組明章，所以副露數與三元牌都包含暗槓。
     *
     * @param hand 上、碰、槓之前的手牌。
     * @param calledTile 要取走的牌。
     * @param meldType 完成的副露種類。
     * @return 包牌成立的原因。不會包牌時為 null。
     */
    fun causedBy(hand: Hand, calledTile: Tile, meldType: MeldType): HongKongLiabilityKind? = when {
        meldType != MeldType.Chi && HonorSetCompletionDetector.completedBy(hand, calledTile) == HonorSet.DRAGONS -> HongKongLiabilityKind.BIG_THREE_DRAGONS
        hand.melds.size == GROUP_COUNT - 1 -> HongKongLiabilityKind.TWELVE_TILES
        else -> null
    }

    /**
     * 找出自摸或花糊時的包牌者。開槓後直接補進的牌食糊時沒有人包牌。
     *
     * @param tableState 食糊前的桌況。
     * @param player 食糊的玩家。
     * @param consecutiveKongs 食糊的牌是連續第幾次開槓後補進的牌。不是時為 0。
     * @return 包牌者。沒有時為 null。
     */
    fun liablePlayerId(tableState: TableState, player: MahjongPlayer, consecutiveKongs: Int): Uuid? {
        val liability = player.components[HongKongPlayerComponents.LIABILITY]?.takeIf { consecutiveKongs == 0 } ?: return null
        return tableState.players.first { tableState.relativeDirectionOf(player.id, it.id) == liability.direction }.id
    }

    /** 一副牌的組合數，不含眼。 */
    private const val GROUP_COUNT: Int = 4
}
