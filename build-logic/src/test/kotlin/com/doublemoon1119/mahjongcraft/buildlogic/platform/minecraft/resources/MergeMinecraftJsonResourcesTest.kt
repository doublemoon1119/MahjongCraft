package com.doublemoon1119.mahjongcraft.buildlogic.platform.minecraft.resources

import kotlinx.serialization.json.JsonPrimitive
import org.gradle.api.GradleException
import java.io.File
import kotlin.io.path.createTempDirectory
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** [mergeJsonObjects] 與 [isMergedMinecraftJsonResource] 的單元測試。 */
class MergeMinecraftJsonResourcesTest {
    private val directory: File = createTempDirectory("merge-minecraft-json").toFile()

    @AfterTest
    fun deleteDirectory() {
        directory.deleteRecursively()
    }

    /** 不同模組的語系檔合併成一份，key 依字典序排列。 */
    @Test
    fun `language files from different modules are merged`() {
        val common = file("common.json", """{"mahjongcraft.b": "B", "mahjongcraft.a": "A"}""")
        val rule = file("rule.json", """{"mahjongcraft.riichi.c": "C"}""")

        val merged = mergeJsonObjects("assets/mahjongcraft/lang/en_us.json", listOf(common, rule))

        assertEquals(listOf("mahjongcraft.a", "mahjongcraft.b", "mahjongcraft.riichi.c"), merged.keys.toList())
        assertEquals(JsonPrimitive("C"), merged["mahjongcraft.riichi.c"])
    }

    /** 兩個模組有相同的 key 時失敗，訊息指出 key 與兩個檔案。 */
    @Test
    fun `a key defined twice fails`() {
        val common = file("common.json", """{"mahjongcraft.a": "A"}""")
        val rule = file("rule.json", """{"mahjongcraft.a": "Other"}""")

        val failure = assertFailsWith<GradleException> {
            mergeJsonObjects("assets/mahjongcraft/lang/en_us.json", listOf(common, rule))
        }

        val message = checkNotNull(failure.message)
        assertTrue("mahjongcraft.a" in message && common.path in message && rule.path in message, message)
    }

    /** 聲音清單的條目是物件，合併時原樣保留。 */
    @Test
    fun `sound entries keep their nested content`() {
        val common = file("common.json", """{"tile.land": {"sounds": ["mahjongcraft:tile/land"]}}""")
        val rule = file("rule.json", """{"voice.riichi.pon": {"subtitle": "x", "sounds": ["mahjongcraft:voice/riichi/pon"]}}""")

        val merged = mergeJsonObjects("assets/mahjongcraft/sounds.json", listOf(common, rule))

        assertEquals(setOf("tile.land", "voice.riichi.pon"), merged.keys)
        assertEquals("""{"subtitle":"x","sounds":["mahjongcraft:voice/riichi/pon"]}""", merged.getValue("voice.riichi.pon").toString())
    }

    /** 只有語系檔與聲音清單需要合併，其他 JSON 原樣打包。 */
    @Test
    fun `only language files and sound lists are merged`() {
        assertTrue(isMergedMinecraftJsonResource("assets/mahjongcraft/lang/zh_tw.json"))
        assertTrue(isMergedMinecraftJsonResource("assets/mahjongcraft/sounds.json"))
        assertFalse(isMergedMinecraftJsonResource("assets/mahjongcraft/models/item/tile.json"))
        assertFalse(isMergedMinecraftJsonResource("data/mahjongcraft/advancement/riichi/root.json"))
        assertFalse(isMergedMinecraftJsonResource("assets/mahjongcraft/lang/extra/en_us.json"))
    }

    private fun file(name: String, content: String): File = directory.resolve(name).apply { writeText(content) }
}
