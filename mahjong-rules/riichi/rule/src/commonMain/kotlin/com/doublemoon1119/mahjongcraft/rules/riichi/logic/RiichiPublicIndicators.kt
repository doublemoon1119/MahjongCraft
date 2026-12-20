package com.doublemoon1119.mahjongcraft.rules.riichi.logic

import com.doublemoon1119.mahjongcraft.logic.module.PublicPlayerIndicator
import com.doublemoon1119.mahjongcraft.logic.module.PublicPlayerIndicatorValue
import com.doublemoon1119.mahjongcraft.logic.table.MahjongPlayer
import com.doublemoon1119.mahjongcraft.logic.table.TableState
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.component.carriedOverRiichiSticks
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiPublicIndicatorIds
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.declaration.riichiDeclaration

/**
 * 日麻（含三人）的公開標記，都是桌上看得到的點棒：
 * - 立直中的玩家：立直；
 * - 莊家：本場數與延續的供託支數，沒有時不標。
 *
 * @param tableState 目前的權威桌況。
 * @param player 要標記的玩家。
 * @return 這位玩家的公開標記。
 */
internal fun riichiPublicIndicators(tableState: TableState, player: MahjongPlayer): List<PublicPlayerIndicator> = buildList {
    if (player.riichiDeclaration != null) add(PublicPlayerIndicator(RiichiPublicIndicatorIds.RIICHI))
    if (tableState.dealerPlayerId != player.id) return@buildList
    if (tableState.comboCount > 0) add(PublicPlayerIndicator(RiichiPublicIndicatorIds.HONBA, PublicPlayerIndicatorValue.Count(tableState.comboCount)))
    val carried = tableState.carriedOverRiichiSticks()
    if (carried > 0) add(PublicPlayerIndicator(RiichiPublicIndicatorIds.CARRIED_DEPOSITS, PublicPlayerIndicatorValue.Count(carried)))
}
