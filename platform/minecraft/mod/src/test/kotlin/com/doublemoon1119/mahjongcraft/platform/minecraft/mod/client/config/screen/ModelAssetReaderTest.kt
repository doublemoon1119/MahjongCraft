package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.screen

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.Identifier
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.resourceId
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.testPackResources
import net.minecraft.server.packs.resources.Resource
import java.io.InputStream
import java.nio.file.Path
import java.util.Optional
import java.util.zip.ZipException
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

    /** 檔案損壞、讀不出內容時視為空白，不影響其他檔案。 */
    @Test
    fun `a damaged file counts as blank`() {
        val good = fakeResources(mapOf(id("blockstates/table.json") to ("test" to """{"model":"mahjongcraft:a","textures":{"0":"mahjongcraft:felt"}}""")))
        val damaged = Resource(testPackResources("test", Path.of(""))) {
            object : InputStream() {
                override fun read(): Int = throw ZipException("damaged")
            }
        }
        val assets = ModelAssetReader { file -> if (file == id("models/a.json")) Optional.of(damaged) else good.getResource(file) }.read(setOf(id("blockstates/table.json")))
        assertEquals("", assets.definitions[id("models/a.json")])
        assertEquals(setOf(id("textures/felt.png")), assets.textures)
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
    private fun id(path: String): Identifier = resourceId("mahjongcraft", path)
}
