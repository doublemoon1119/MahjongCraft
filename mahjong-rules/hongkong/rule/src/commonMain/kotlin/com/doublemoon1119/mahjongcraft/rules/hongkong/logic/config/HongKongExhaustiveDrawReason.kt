package com.doublemoon1119.mahjongcraft.rules.hongkong.logic.config

import com.doublemoon1119.mahjongcraft.logic.base.ExhaustiveDrawReason
import com.doublemoon1119.mahjongcraft.metadata.MahjongCraftMetadata

/** 香港麻將的流局原因。流局不付分。 */
sealed interface HongKongExhaustiveDrawReason : ExhaustiveDrawReason {
    /** 牌牆摸完，沒有人食糊。 */
    data object Normal : HongKongExhaustiveDrawReason {
        override val id: String = MahjongCraftMetadata.id("hongkong/exhaustive_draw/normal")
    }

    /** 亮出花牌後，牌牆已經沒有牌可以補。 */
    data object NoReplacementTile : HongKongExhaustiveDrawReason {
        override val id: String = MahjongCraftMetadata.id("hongkong/exhaustive_draw/no_replacement_tile")
    }
}
