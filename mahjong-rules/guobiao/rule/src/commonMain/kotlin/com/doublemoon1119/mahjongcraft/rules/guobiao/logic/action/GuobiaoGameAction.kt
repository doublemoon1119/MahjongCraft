package com.doublemoon1119.mahjongcraft.rules.guobiao.logic.action

import com.doublemoon1119.mahjongcraft.logic.base.ExtensionGameAction
import com.doublemoon1119.mahjongcraft.logic.base.GameAction
import com.doublemoon1119.mahjongcraft.metadata.MahjongCraftMetadata

/** 國標麻將規則專屬的擴充動作。 */
sealed interface GuobiaoGameAction : ExtensionGameAction {
    /** 補花：亮出花牌並從牌牆尾端補牌。 */
    data object RevealFlower : GuobiaoGameAction {
        override val id: String = MahjongCraftMetadata.id("guobiao/reveal_flower")
    }
}

/** 國標麻將的補花動作。 */
val GUOBIAO_REVEAL_FLOWER_ACTION: GameAction.Extension = GameAction.Extension(GuobiaoGameAction.RevealFlower)
