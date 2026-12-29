package com.doublemoon1119.mahjongcraft.platform.minecraft.tile.asset

import com.doublemoon1119.mahjongcraft.logic.base.FlowerTiles
import com.doublemoon1119.mahjongcraft.logic.base.Tile
import com.doublemoon1119.mahjongcraft.platform.minecraft.extension.BuiltInMinecraftMahjongExtension
import kotlin.test.Test
import kotlin.test.assertEquals

/** 驗證共用花牌內建的圖片與牌名。 */
class FlowerTileRegistrationTest {
    /** 每張花牌使用同名的圖片與牌名。 */
    @Test
    fun `every flower has its own image and name`() {
        val assets = MinecraftTileAssetRegistryImpl().apply { BuiltInMinecraftMahjongExtension.registerTileAssets(this) }
        val names = TileDisplayNameRegistryImpl().apply { BuiltInMinecraftMahjongExtension.registerTileDisplayNames(this) }

        FlowerTiles.ALL.forEach { id ->
            val flower = id.toString().substringAfterLast('/')
            assertEquals("flower_$flower", Tile.Extension(id).toAssetKey(assets))
            assertEquals("mahjongcraft.tile.flower.$flower", names.find(id))
        }
    }
}
