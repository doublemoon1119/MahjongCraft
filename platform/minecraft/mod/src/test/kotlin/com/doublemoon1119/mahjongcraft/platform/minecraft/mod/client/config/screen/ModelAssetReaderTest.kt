package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.screen

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.resourceId
import net.minecraft.resources.ResourceLocation
import kotlin.test.Test
import kotlin.test.assertEquals

/** 驗證從方塊狀態與模型檔案找出用到的檔案。 */
class ModelAssetReaderTest {
    /** 從方塊狀態一路找到上層模型，圖片與材質變數分得清楚。 */
    @Test
    fun `follows models and their parents`() {
        val assets = read(
            "blockstates/table.json" to """{"variants":{"a":{"model":"mahjongcraft:block/top"},"b":[{"model":"mahjongcraft:block/leg","y":90}]}}""",
            "models/block/top.json" to """{"parent":"mahjongcraft:block/base","textures":{"surface":"mahjongcraft:block/felt","side":"#frame"}}""",
            "models/block/leg.json" to """{"textures":{"frame":"minecraft:block/log"}}""",
            "models/block/base.json" to """{"parent":"mahjongcraft:block/missing"}""",
        )

        assertEquals(setOf("blockstates/table.json", "models/block/top.json", "models/block/leg.json", "models/block/base.json"), assets.definitions.keys.map { it.path }.toSet())
        assertEquals(setOf(resourceId("mahjongcraft", "textures/block/felt.png"), resourceId("minecraft", "textures/block/log.png")), assets.textures)
    }

    /** 物品依狀態改用的模型也算在內。 */
    @Test
    fun `includes item model overrides`() {
        val assets = read(
            "blockstates/table.json" to """{"overrides":[{"predicate":{"mahjongcraft:value":1},"model":"mahjongcraft:item/stick"}]}""",
            "models/item/stick.json" to """{"textures":{"layer0":"mahjongcraft:item/stick"}}""",
        )
        assertEquals(setOf(resourceId("mahjongcraft", "textures/item/stick.png")), assets.textures)
    }

    /** 互相指向的模型只讀一次。無法解析的檔案保留內容，供比較是否改變。 */
    @Test
    fun `stops at loops and broken files`() {
        val assets = read(
            "blockstates/table.json" to """{"model":"mahjongcraft:a"}""",
            "models/a.json" to """{"parent":"mahjongcraft:b"}""",
            "models/b.json" to """{"parent":"mahjongcraft:a","model":"mahjongcraft:broken"}""",
            "models/broken.json" to "{",
        )
        assertEquals("{", assets.definitions[resourceId("mahjongcraft", "models/broken.json")])
        assertEquals(4, assets.definitions.size)
    }

    /**
     * 從 table 的方塊狀態開始讀取。
     *
     * @param files 檔案路徑與內容。
     * @return 用到的檔案。
     */
    private fun read(vararg files: Pair<String, String>): ModelAssets {
        val resources = files.associate { (path, content) -> id(path) to ("test" to content) }
        return ModelAssetReader(fakeResources(resources)).read(setOf(id("blockstates/table.json")))
    }

    /**
     * 測試檔案的位置。
     *
     * @param path 檔案路徑。
     * @return 檔案位置。
     */
    private fun id(path: String): ResourceLocation = resourceId("mahjongcraft", path)
}
