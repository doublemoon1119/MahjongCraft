package com.doublemoon1119.mahjongcraft.rules.guobiao.logic.config

import com.doublemoon1119.mahjongcraft.logic.base.ExhaustiveDrawReason
import com.doublemoon1119.mahjongcraft.metadata.MahjongCraftMetadata

/** 國標麻將的荒莊原因。 */
sealed interface GuobiaoExhaustiveDrawReason : ExhaustiveDrawReason {
    /** 牌牆摸完，沒有人和牌。 */
    data object Normal : GuobiaoExhaustiveDrawReason {
        override val id: String = MahjongCraftMetadata.id("guobiao/exhaustive_draw/normal")
    }

    /** 補出花牌後，牌牆已經沒有牌可以補。 */
    data object NoReplacementTile : GuobiaoExhaustiveDrawReason {
        override val id: String = MahjongCraftMetadata.id("guobiao/exhaustive_draw/no_replacement_tile")
    }
}
