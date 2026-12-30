package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.statistics

import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import java.time.DateTimeException
import java.time.OffsetDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

/** 原版保存的玩家進度檔。用來取得離線玩家已經完成的進度。 */
internal object SavedAdvancements {
    /** 達成時間的格式。 */
    private val OBTAINED_FORMAT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss Z", Locale.ROOT)

    /**
     * 讀取已經完成的進度。
     *
     * @param text 進度檔的內容。
     * @return 以進度識別碼索引的完成時間 UTC 毫秒時間戳，無法得知時間時為 null。
     * @throws SerializationException 內容不是 JSON 物件。
     */
    fun completed(text: String): Map<String, Long?> {
        val root = Json.parseToJsonElement(text) as? JsonObject ?: throw SerializationException("The advancement file is not a JSON object")
        return root.mapNotNull { (id, value) ->
            val progress = value as? JsonObject ?: return@mapNotNull null
            if ((progress["done"] as? JsonPrimitive)?.booleanOrNull != true) return@mapNotNull null
            val times = (progress["criteria"] as? JsonObject)?.values.orEmpty().mapNotNull { (it as? JsonPrimitive)?.contentOrNull?.let(::epochMillis) }
            id to times.maxOrNull()
        }.toMap()
    }

    /**
     * 解析達成時間。
     *
     * @param text 進度檔中的時間。
     * @return UTC 毫秒時間戳。格式不對時為 null。
     */
    private fun epochMillis(text: String): Long? = try {
        OffsetDateTime.parse(text, OBTAINED_FORMAT).toInstant().toEpochMilli()
    } catch (_: DateTimeException) {
        null
    }
}
