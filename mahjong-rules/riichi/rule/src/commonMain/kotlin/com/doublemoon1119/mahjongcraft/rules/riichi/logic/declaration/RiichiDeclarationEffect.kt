package com.doublemoon1119.mahjongcraft.rules.riichi.logic.declaration

import com.doublemoon1119.mahjongcraft.logic.base.Hand
import com.doublemoon1119.mahjongcraft.logic.component.ComponentPatch
import com.doublemoon1119.mahjongcraft.logic.component.ComponentSet
import com.doublemoon1119.mahjongcraft.logic.module.DeclarationDiscardEffect
import com.doublemoon1119.mahjongcraft.logic.table.MahjongPlayer
import com.doublemoon1119.mahjongcraft.logic.table.TableState
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.component.RIICHI_MAX_POT_POINTS
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.component.RIICHI_STICK_POINTS
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.component.RiichiDeclaration
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.component.RiichiDeclarationKind
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.component.RiichiDiscardComponents
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.component.RiichiPlayerComponents
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.component.RiichiTableComponents
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.component.riichiPotPoints
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiPaymentReasonIds

/**
 * 建立立直宣告的規則效果：記錄立直與一發資格、標記宣告牌、增加一根立直棒的供託並支付一根立直棒。
 *
 * 不負責判定立直是否合法，也不改動手牌、牌河或分數。
 *
 * @param tableState 立直宣告前的權威桌況。
 * @param player 宣告立直的玩家。
 * @param discardResult 立直宣告打出的牌與打牌後手牌。
 * @return 立直宣告的資料變更與費用。
 */
fun riichiDeclarationEffect(
    tableState: TableState,
    player: MahjongPlayer,
    discardResult: Hand.DiscardResult,
): DeclarationDiscardEffect {
    require(tableState.riichiPotHasRoomForStick()) { "Riichi pot points cannot exceed $RIICHI_MAX_POT_POINTS" }
    val potPoints = tableState.riichiPotPoints()
    val declaration = RiichiDeclaration(
        kind = if (tableState.isRiichiFirstGoAround(player)) RiichiDeclarationKind.DOUBLE_RIICHI else RiichiDeclarationKind.RIICHI,
        discardTileId = discardResult.tile.id,
        isIppatsu = true,
    )
    return DeclarationDiscardEffect(
        playerComponents = ComponentPatch.basedOn(player.components, values = ComponentSet.EMPTY.with(RiichiPlayerComponents.DECLARATION, declaration)),
        discardComponents = RiichiDiscardComponents.declaration(),
        tableComponents = ComponentPatch.basedOn(tableState.components, values = ComponentSet.EMPTY.with(RiichiTableComponents.POT_POINTS, potPoints + RIICHI_STICK_POINTS)),
        cost = RIICHI_STICK_POINTS,
        costReasonId = RiichiPaymentReasonIds.RIICHI_STICK,
    )
}

/**
 * 場上供託是否還放得下一支立直棒。提供立直選項與接受立直宣告都用這個判斷，讓兩者一致。
 *
 * 桌況沒有供託組件時不由這裡判斷，宣告本身會因缺少供託而失敗。
 *
 * @return 再加一支立直棒仍不超過 [RIICHI_MAX_POT_POINTS]，或桌況沒有供託組件時為 true。
 */
internal fun TableState.riichiPotHasRoomForStick(): Boolean = components[RiichiTableComponents.POT_POINTS]?.let { it <= RIICHI_MAX_POT_POINTS - RIICHI_STICK_POINTS } ?: true
