package com.doublemoon1119.mahjongcraft.format.testing

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement

/** 把寫出的內容整理成適合提交的標準範例：容易在審查時閱讀，而且每次產生都相同。 */
object FormatSampleText {
    /** 範例檔使用的 JSON 縮排格式。只改空白，欄位順序與數值的寫法不變。 */
    private val indented = Json {
        prettyPrint = true
        prettyPrintIndent = "  "
    }

    /**
     * JSON 的內容，用來比對兩份 JSON 是否相同：物件的欄位順序不算差異，陣列的順序算。
     *
     * 以 UUID 為鍵的對照表依鍵的雜湊值排列，換成固定 ID 的範例讀回再寫出時順序可能不同，內容仍相同。
     *
     * @param json 要比對的 JSON。
     * @return JSON 的內容。
     */
    fun jsonContent(json: String): JsonElement = indented.parseToJsonElement(json)

    /** 小寫、帶連字號的 UUID。 */
    private val uuidPattern = Regex("[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}")

    /**
     * 把單行 JSON 排成縮排格式，並在結尾加上換行。
     *
     * @param json 寫出的 JSON。
     * @return 縮排後的 JSON。讀取時與原本的 JSON 相同。
     */
    fun indentJson(json: String): String = indented.encodeToString(JsonElement.serializer(), indented.parseToJsonElement(json)) + "\n"

    /**
     * 依出現順序把每個不同的 UUID 換成固定的值：第一個是 `00000000-0000-0000-0000-000000000001`，依此類推。
     *
     * 同一個 UUID 換成同一個值，所以彼此的參照關係不變。用於內容每次相同、只有隨機 ID 不同的範例。
     *
     * @param text 要整理的內容。
     * @return 換掉 UUID 的內容。
     */
    fun fixUuids(text: String): String {
        val replacements = LinkedHashMap<String, String>()
        return uuidPattern.replace(text) { match ->
            replacements.getOrPut(match.value) { "00000000-0000-0000-0000-" + (replacements.size + 1).toString().padStart(UUID_LAST_GROUP_LENGTH, '0') }
        }
    }

    /** UUID 最後一段的字數。 */
    private const val UUID_LAST_GROUP_LENGTH: Int = 12
}
