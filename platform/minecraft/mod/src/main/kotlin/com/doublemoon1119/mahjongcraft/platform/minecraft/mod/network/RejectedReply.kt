package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.network

import kotlinx.serialization.DeserializationStrategy
import kotlinx.serialization.StringFormat
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject

/**
 * 無法照 DTO 解碼而被丟棄的回覆中，仍能各自讀出的最上層欄位，讓接收端判斷這筆回覆屬於哪一筆要求。
 *
 * @property fields 回覆最上層的 JSON 物件。
 * @property format 用來讀出單一欄位的線路序列化設定。
 */
internal class RejectedReply(
    private val fields: JsonObject,
    private val format: StringFormat,
) {
    /** 最上層字串欄位 `requestId` 的值。沒有這個欄位或它不是字串時為 null。 */
    val requestId: String? get() = field(name = "requestId", deserializer = String.serializer())

    /**
     * 讀出一個最上層欄位。
     *
     * @param F 欄位型別。
     * @param name 欄位名稱。
     * @param deserializer 欄位的反序列化方式。
     * @return 欄位值。沒有這個欄位或它不符合 [deserializer] 時為 null。
     */
    fun <F> field(name: String, deserializer: DeserializationStrategy<F>): F? {
        val element = fields[name] ?: return null
        return try {
            format.decodeFromString(deserializer, element.toString())
        } catch (_: IllegalArgumentException) {
            null
        }
    }

    companion object {
        /**
         * 從回覆的原始文字讀出最上層欄位。
         *
         * @param raw 回覆的原始 JSON 文字。
         * @param format 用來讀出單一欄位的線路序列化設定。
         * @return 最上層欄位。文字不是 JSON 物件時為 null。
         */
        fun parse(raw: String, format: StringFormat): RejectedReply? = try {
            (Json.parseToJsonElement(raw) as? JsonObject)?.let { RejectedReply(fields = it, format = format) }
        } catch (_: IllegalArgumentException) {
            null
        }
    }
}
