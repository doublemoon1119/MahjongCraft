package com.doublemoon1119.mahjongcraft.example.minecraft.mod

import com.doublemoon1119.mahjongcraft.example.minecraft.character.ExampleCharacterIds
import com.doublemoon1119.mahjongcraft.example.minecraft.furniture.ExampleFurnitureIds
import com.google.gson.JsonParser
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull

/** 這個版本的物品以 `items` 資料夾的定義決定外觀，少了定義的物品會顯示成缺少模型。 */
class ExampleItemDefinitionsTest {
    /** 每個物品都有定義，並指向存在的同名模型。 */
    @Test
    fun `every item has a definition that uses its model`() {
        ITEMS.map { it.substringAfter(':') }.forEach { name ->
            val definition = assertNotNull(javaClass.classLoader.getResource("assets/mahjongcraft_example/items/$name.json"), name)
            val model = JsonParser.parseString(definition.readText()).asJsonObject.getAsJsonObject("model")
            assertEquals("mahjongcraft_example:item/$name", model.get("model").asString)
            assertNotNull(javaClass.classLoader.getResource("assets/mahjongcraft_example/models/item/$name.json"), name)
        }
    }

    private companion object {
        /** 範例登記的物品。 */
        val ITEMS = listOf(
            ExampleCharacterIds.ACTOR,
            ExampleFurnitureIds.CHAIR,
            ExampleFurnitureIds.BENCH,
            ExampleFurnitureIds.CUSHION,
            ExampleFurnitureIds.ONE_BLOCK_TABLE,
            ExampleFurnitureIds.LOW_TABLE,
            ExampleFurnitureIds.ROUND_TABLE,
        )
    }
}
