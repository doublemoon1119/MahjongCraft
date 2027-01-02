package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.data

import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonPrimitive

/**
 * 配方中一種材料的文字。
 *
 * - 標籤以 `#` 開頭，例如 `#minecraft:planks`，單一物品是物品 ID。
 * - 有的 Minecraft 版本直接寫成這個文字，有的寫成含有 `item` 或 `tag` 的物件。
 *
 * @return 標籤或物品。
 */
internal fun JsonElement.ingredientText(): String = when (this) {
    is JsonPrimitive -> content
    is JsonObject -> this["tag"]?.let { "#" + it.jsonPrimitive.content } ?: getValue("item").jsonPrimitive.content
    else -> error("Not a single ingredient: $this")
}
