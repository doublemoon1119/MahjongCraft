package com.doublemoon1119.mahjongcraft.platform.minecraft.background

import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.intOrNull

/**
 * 讀取底圖設定檔（`.png.mcmeta`）中 `gui` 區段的延展方式。
 *
 * - 寫法與 Minecraft 1.21.1 的介面貼圖相同，每個 Minecraft 版本都由這裡讀取，同一份資源包可以共用。
 * - 支援 `stretch`、`tile` 與 `nine_slice`。其他欄位略過。
 * - 沒有寫延展方式時整張拉伸。
 */
object BackgroundScalingParser {
    /**
     * 讀取延展方式。
     *
     * @param gui `gui` 區段的 JSON 文字。
     * @return 延展方式。
     * @throws IllegalArgumentException 內容不是 JSON 物件、延展方式不認得，或尺寸與邊框不合理。
     */
    fun parse(gui: String): BackgroundScaling {
        val root = try {
            Json.parseToJsonElement(gui)
        } catch (exception: SerializationException) {
            throw IllegalArgumentException("The gui section is not valid JSON", exception)
        }
        val scaling = root.asObject("gui")["scaling"]?.asObject("scaling") ?: return BackgroundScaling.Stretch
        return when (val type = (scaling["type"] as? JsonPrimitive)?.content) {
            "stretch" -> BackgroundScaling.Stretch
            "tile" -> BackgroundScaling.Tile(width = scaling.size("width"), height = scaling.size("height"))
            "nine_slice" -> nineSlice(scaling)
            else -> throw IllegalArgumentException("Unknown scaling type: $type")
        }
    }

    /**
     * 讀取固定四角的延展方式。
     *
     * @param scaling `scaling` 物件。
     * @return 延展方式。
     */
    private fun nineSlice(scaling: JsonObject): BackgroundScaling.NineSlice {
        val border = requireNotNull(scaling["border"]) { "border is missing" }
        val result = BackgroundScaling.NineSlice(
            width = scaling.size("width"),
            height = scaling.size("height"),
            left = border.side("left"),
            top = border.side("top"),
            right = border.side("right"),
            bottom = border.side("bottom"),
        )
        require(result.left.toLong() + result.right < result.width) { "The left and right borders leave no centre" }
        require(result.top.toLong() + result.bottom < result.height) { "The top and bottom borders leave no centre" }
        return result
    }

    /**
     * 讀取一側邊框的寬度。邊框可以是四側共用的一個數字，或分別寫出四側的物件。
     *
     * @param name 這一側的欄位名稱。
     * @return 邊框寬度。
     */
    private fun JsonElement.side(name: String): Int {
        val value = if (this is JsonObject) this[name] else this
        return requireNotNull((value as? JsonPrimitive)?.intOrNull?.takeIf { it >= 0 }) { "border $name must be a whole number of at least 0" }
    }

    /**
     * 讀取底圖的一個尺寸。
     *
     * @param name 欄位名稱。
     * @return 尺寸。
     */
    private fun JsonObject.size(name: String): Int = requireNotNull((this[name] as? JsonPrimitive)?.intOrNull?.takeIf { it > 0 }) { "$name must be a whole number above 0" }

    /**
     * 將元素當成物件讀取。
     *
     * @param name 錯誤訊息使用的名稱。
     * @return JSON 物件。
     */
    private fun JsonElement.asObject(name: String): JsonObject = requireNotNull(this as? JsonObject) { "$name must be an object" }
}
