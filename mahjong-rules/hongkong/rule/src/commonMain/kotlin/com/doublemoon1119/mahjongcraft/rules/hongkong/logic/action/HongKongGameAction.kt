package com.doublemoon1119.mahjongcraft.rules.hongkong.logic.action

import com.doublemoon1119.mahjongcraft.logic.base.ExtensionGameAction
import com.doublemoon1119.mahjongcraft.logic.base.GameAction
import com.doublemoon1119.mahjongcraft.metadata.MahjongCraftMetadata

/** 香港麻將規則專屬的擴充動作。 */
sealed interface HongKongGameAction : ExtensionGameAction {
    /** 補花：亮出花牌並從牌牆尾端補牌。由規則自動執行。 */
    data object RevealFlower : HongKongGameAction {
        override val id: String = MahjongCraftMetadata.id("hongkong/reveal_flower")
    }
}

/** 香港麻將的補花動作。 */
val HONG_KONG_REVEAL_FLOWER_ACTION: GameAction.Extension = GameAction.Extension(HongKongGameAction.RevealFlower)
