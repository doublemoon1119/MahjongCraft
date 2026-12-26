package com.doublemoon1119.mahjongcraft.rules.hongkong.logic.component

import com.doublemoon1119.mahjongcraft.logic.component.ComponentType
import com.doublemoon1119.mahjongcraft.logic.table.BuiltInComponentOwners

/** 香港麻將桌況攜帶的規則資料。 */
object HongKongTableComponents {
    /** 已亮出、尚未補牌的花牌進度。 */
    val PENDING_FLOWER: ComponentType<HongKongPendingFlower> = ComponentType(
        id = "mahjongcraft:hongkong/table/pending_flower",
        valueClass = HongKongPendingFlower::class,
        copyValue = { it.copy() },
        target = BuiltInComponentOwners.TABLE,
    )
}
