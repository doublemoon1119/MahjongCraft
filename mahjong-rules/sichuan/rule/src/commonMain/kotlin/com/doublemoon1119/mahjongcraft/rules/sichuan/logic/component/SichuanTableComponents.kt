package com.doublemoon1119.mahjongcraft.rules.sichuan.logic.component

import com.doublemoon1119.mahjongcraft.logic.component.ComponentType
import com.doublemoon1119.mahjongcraft.logic.table.BuiltInComponentOwners
import kotlin.uuid.Uuid

/** 四川麻將桌況的規則資料。 */
object SichuanTableComponents {
    /** 這一局依序收付的槓錢。這局還沒有人收槓錢時沒有此項。 */
    val KAN_PAYMENTS: ComponentType<SichuanKanPayments> = ComponentType(
        id = "mahjongcraft:sichuan/table/kan_payments",
        valueClass = SichuanKanPayments::class,
        copyValue = { it.copy() },
        target = BuiltInComponentOwners.TABLE,
    )

    /** 下一局的莊家：這局第一次和牌的玩家；第一次和牌是一炮多響時為點炮者。這局還沒有人和牌時沒有此項。 */
    val NEXT_DEALER: ComponentType<Uuid> = ComponentType(
        id = "mahjongcraft:sichuan/table/next_dealer",
        valueClass = Uuid::class,
        copyValue = { it },
        target = BuiltInComponentOwners.TABLE,
    )
}
