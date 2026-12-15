package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.history

import com.doublemoon1119.mahjongcraft.platform.minecraft.character.AiCharacterSnapshotCodec
import com.doublemoon1119.mahjongcraft.storage.history.sqlite.MAX_CHARACTER_APPEARANCE_BYTES
import kotlin.test.Test
import kotlin.test.assertEquals

/** 牌譜儲存的角色外觀讀取上限與 Minecraft 角色快照長度上限的對應。 */
class CharacterAppearanceLimitTest {
    /** 儲存端的位元組上限正好容納最長的角色快照（每個字元以 UTF-8 計最多 3 位元組）。 */
    @Test
    fun `storage appearance byte limit fits the longest character snapshot`() {
        assertEquals(AiCharacterSnapshotCodec.MAX_CHARACTERS * 3, MAX_CHARACTER_APPEARANCE_BYTES)
    }
}
