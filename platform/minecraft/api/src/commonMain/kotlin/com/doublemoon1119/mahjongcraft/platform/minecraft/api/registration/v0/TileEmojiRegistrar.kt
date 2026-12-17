package com.doublemoon1119.mahjongcraft.platform.minecraft.api.registration.v0

import com.doublemoon1119.mahjongcraft.platform.minecraft.api.tile.v0.TileEmojiDefinition

/** 擴充登記牌的表情符號時取得的登記介面。查詢與凍結由 MahjongCraft 進行。 */
interface TileEmojiRegistrar {
    /** 目前已登記 asset key 的快照。 */
    val registrationKeys: Set<String>

    /** registry 是否已禁止後續註冊。 */
    val isFrozen: Boolean

    /**
     * 登記完整描述。凍結後或身分重複時拒絕，不提前呼叫來源。
     *
     * @param definition 集中保存登記身分與內容的描述。
     */
    fun register(definition: TileEmojiDefinition)
}
