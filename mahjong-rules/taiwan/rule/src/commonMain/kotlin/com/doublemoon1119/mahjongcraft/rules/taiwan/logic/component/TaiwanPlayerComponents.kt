package com.doublemoon1119.mahjongcraft.rules.taiwan.logic.component

import com.doublemoon1119.mahjongcraft.logic.component.BuiltInComponentOwners
import com.doublemoon1119.mahjongcraft.logic.component.ComponentType
import com.doublemoon1119.mahjongcraft.rules.taiwan.logic.declaration.TaiwanReadyKind
import com.doublemoon1119.mahjongcraft.rules.taiwan.logic.scoring.TaiwanPaoLiability

/** 台灣麻將玩家攜帶的獨立規則資料。 */
object TaiwanPlayerComponents {
    /** 已成立的宣告聽牌。沒有此項表示未宣告。 */
    val READY_DECLARATION: ComponentType<TaiwanReadyKind> = ComponentType(
        id = "mahjongcraft:taiwan/player/ready_declaration",
        valueClass = TaiwanReadyKind::class,
        copyValue = { it },
        target = BuiltInComponentOwners.PLAYER,
    )

    /** 碰或明槓別人打出的牌完成大三元或大四喜副露時成立的包牌責任。沒有此項表示沒有包牌。 */
    val PAO_LIABILITY: ComponentType<TaiwanPaoLiability> = ComponentType(
        id = "mahjongcraft:taiwan/player/pao_liability",
        valueClass = TaiwanPaoLiability::class,
        copyValue = { it },
        target = BuiltInComponentOwners.PLAYER,
    )

    /** 放過胡牌後尚未解除的過水。沒有此項表示可以胡牌。 */
    val PASSED_WIN: ComponentType<Unit> = ComponentType(
        id = "mahjongcraft:taiwan/player/passed_win",
        valueClass = Unit::class,
        copyValue = {},
        target = BuiltInComponentOwners.PLAYER,
    )
}
