package com.doublemoon1119.mahjongcraft.platform.minecraft.theme

import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * 讀取資源包 `pack.mcmeta` 中的主題標記。
 *
 * - 有標記的資源包會出現在主題選單，例如 `"mahjongcraft_theme": { "type": "interface" }`。
 * - 標記是資源包作者使用的公開格式，名稱與意思不能改變。不認得的欄位略過。
 */
object ThemeMarkerParser {
    /** 標記在 `pack.mcmeta` 中的區段名稱。 */
    const val SECTION: String = "mahjongcraft_theme"

    /**
     * 讀取主題的類別。
     *
     * @param marker 標記區段的 JSON 文字。
     * @return 主題的類別。
     * @throws IllegalArgumentException 內容不是 JSON 物件、沒有寫類別，或類別不認得。
     */
    fun parse(marker: String): ThemeCategory {
        val root = try {
            Json.parseToJsonElement(marker)
        } catch (exception: SerializationException) {
            throw IllegalArgumentException("The $SECTION section is not valid JSON", exception)
        }
        val fields = requireNotNull(root as? JsonObject) { "The $SECTION section must be an object" }
        val type = requireNotNull((fields["type"] as? JsonPrimitive)?.takeIf { it.isString }?.content) { "The $SECTION section needs a type" }
        return requireNotNull(ThemeCategory.entries.find { it.markerName == type }) { "Unknown theme type: $type" }
    }
}
