package com.doublemoon1119.mahjongcraft.rules.hongkong.logic.component

import com.doublemoon1119.mahjongcraft.logic.component.ComponentType
import com.doublemoon1119.mahjongcraft.logic.table.BuiltInComponentOwners

/** 香港麻將玩家攜帶的規則資料。 */
object HongKongPlayerComponents {
    /** 尚未解除的過水。沒有此項表示沒有限制。 */
    val PASSED_WINS: ComponentType<HongKongPassedWins> = ComponentType(
        id = "mahjongcraft:hongkong/player/passed_wins",
        valueClass = HongKongPassedWins::class,
        copyValue = { it.copy() },
        target = BuiltInComponentOwners.PLAYER,
    )

    /** 自上次摸牌後打過與放過的牌。沒有此項表示都沒有。 */
    val PASSED_CLAIMS: ComponentType<HongKongPassedClaims> = ComponentType(
        id = "mahjongcraft:hongkong/player/passed_claims",
        valueClass = HongKongPassedClaims::class,
        copyValue = { it.copy() },
        target = BuiltInComponentOwners.PLAYER,
    )

    /** 閒家已放棄開局的花糊。沒有此項表示還沒詢問，或不能花糊。 */
    val PASSED_OPENING_FLOWER_WIN: ComponentType<HongKongPassedOpeningFlowerWin> = ComponentType(
        id = "mahjongcraft:hongkong/player/passed_opening_flower_win",
        valueClass = HongKongPassedOpeningFlowerWin::class,
        copyValue = { it },
        target = BuiltInComponentOwners.PLAYER,
    )

    /** 最後一次成立的包牌責任。沒有此項表示沒有人包牌。 */
    val LIABILITY: ComponentType<HongKongLiability> = ComponentType(
        id = "mahjongcraft:hongkong/player/liability",
        valueClass = HongKongLiability::class,
        copyValue = { it.copy() },
        target = BuiltInComponentOwners.PLAYER,
    )
}
