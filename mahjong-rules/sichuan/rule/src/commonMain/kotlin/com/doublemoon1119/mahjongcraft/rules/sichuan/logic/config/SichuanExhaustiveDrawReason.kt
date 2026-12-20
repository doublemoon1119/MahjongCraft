package com.doublemoon1119.mahjongcraft.rules.sichuan.logic.config

import com.doublemoon1119.mahjongcraft.logic.base.ExhaustiveDrawReason
import com.doublemoon1119.mahjongcraft.metadata.MahjongCraftMetadata

/** 四川麻將的流局原因。 */
sealed interface SichuanExhaustiveDrawReason : ExhaustiveDrawReason {
    /** 牌牆摸完，還有兩人以上沒和牌。 */
    data object Normal : SichuanExhaustiveDrawReason {
        override val id: String = MahjongCraftMetadata.id("sichuan/exhaustive_draw/normal")
    }
}
