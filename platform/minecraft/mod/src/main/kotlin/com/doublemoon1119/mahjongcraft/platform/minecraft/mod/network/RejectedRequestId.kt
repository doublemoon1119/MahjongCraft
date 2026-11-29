package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.network

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * 從無法照 DTO 解碼的回覆中只讀出最上層的 `requestId`，讓接收端判斷被丟棄的回覆屬於哪一筆要求。
 *
 * @param raw 回覆的原始 JSON 文字。
 * @return 最上層字串欄位 `requestId` 的值。文字不是 JSON 物件或沒有這個字串欄位時為 null。
 */
internal fun rejectedRequestId(raw: String): String? = try {
    ((Json.parseToJsonElement(raw) as? JsonObject)?.get("requestId") as? JsonPrimitive)?.takeIf { it.isString }?.content
} catch (_: IllegalArgumentException) {
    null
}
