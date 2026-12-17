package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.api.character.v0

import com.doublemoon1119.mahjongcraft.platform.minecraft.api.character.v0.AiCharacterActionIds

/**
 * 交給 [AiCharacterHandle.animate] 的一次已成立操作。
 *
 * - 每種操作是自己的類別，欄位依該操作需要的資訊而定，例如 [AiCharacterDiscardAction]。adapter 以型別判斷讀取欄位。
 * - 之後會加入新的操作類別；不認識的操作可忽略，或只依 [id] 做通用反應。
 * - 欄位只含公開資訊，不透露玩家看不到的牌。
 */
interface AiCharacterAction {
    /** 完整 namespaced 視覺動作識別碼，例如 [AiCharacterActionIds.DISCARD]。 */
    val id: String
}
