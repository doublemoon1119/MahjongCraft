package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.table

import com.doublemoon1119.mahjongcraft.platform.minecraft.ruler.MahjongRulerColor
import com.google.gson.JsonParser
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull

/** 這個版本的牌尺物品以資源檔指定顏色，與桌上牌尺的顏色一致。 */
class MahjongRulerItemTintTest {
    @Test
    fun `every ruler item uses the color of the ruler on the table`() {
        MahjongRulerColor.entries.forEach { color ->
            val file = assertNotNull(javaClass.classLoader.getResource("assets/mahjongcraft/items/${color.itemPath}.json"), color.name)
            val tint = JsonParser.parseString(file.readText()).asJsonObject.getAsJsonObject("model").getAsJsonArray("tints").single().asJsonObject
            assertEquals(MahjongRulerTint.rgb(color), tint.get("value").asInt and 0xFFFFFF, color.name)
        }
    }
}
