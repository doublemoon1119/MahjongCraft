package com.doublemoon1119.mahjongcraft.rules.taiwan.platform.minecraft

import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.asset.TileDisplayNameRegistryImpl
import com.doublemoon1119.mahjongcraft.rules.taiwan.logic.tile.TaiwanTileTypes
import kotlin.test.Test
import kotlin.test.assertEquals

/** 驗證台灣麻將的花牌以文字列出時有牌名。 */
class TaiwanMinecraftMahjongExtensionTileNameTest {
    /** 八張花牌各有不同的牌名翻譯 key。 */
    @Test
    @Suppress("DEPRECATION") // 台灣麻將在 0.5.0 改用 FlowerTiles 之前仍使用這些花牌。
    fun `every flower has its own display name`() {
        val registry = TileDisplayNameRegistryImpl().apply { TaiwanMinecraftMahjongExtension.registerTileDisplayNames(this) }

        val keys = TaiwanTileTypes.ALL.map { registry.find(it) }
        assertEquals(TaiwanTileTypes.ALL.size, keys.filterNotNull().distinct().size)
    }
}
