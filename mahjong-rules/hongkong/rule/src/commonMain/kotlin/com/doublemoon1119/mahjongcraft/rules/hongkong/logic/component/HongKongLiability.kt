package com.doublemoon1119.mahjongcraft.rules.hongkong.logic.component

import com.doublemoon1119.mahjongcraft.logic.base.RelativeDirection

/**
 * 一位玩家之後自摸時的包牌責任。
 *
 * @property kind 包牌成立的原因。同一張牌讓兩種原因同時成立時記為大三元包，付法相同。
 * @property direction 包牌者相對於食糊者的方位。
 */
data class HongKongLiability(
    val kind: HongKongLiabilityKind,
    val direction: RelativeDirection,
)
