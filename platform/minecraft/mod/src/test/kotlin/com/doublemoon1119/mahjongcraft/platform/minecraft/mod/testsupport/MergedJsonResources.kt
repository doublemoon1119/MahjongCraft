package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.testsupport

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject

/**
 * 讀取 classpath 上所有同路徑的 JSON 資源並以第一層 key 合併，例如 common 與各規則模組各自的語系檔。
 *
 * - 同一個 key 在多份檔案中值相同時視為同一筆，例如載入器測試同時看得到合併後的資源與各模組的 JAR。
 * - 同一個 key 的值不同時測試失敗。
 *
 * @param path classpath 上的資源路徑，不以 `/` 開頭，例如 `assets/mahjongcraft/lang/en_us.json`。
 * @return 合併後的物件。
 * @throws IllegalStateException 找不到資源，或兩份檔案的同一個 key 值不同時拋出。
 */
internal fun mergedJsonResource(path: String): JsonObject {
    val urls = checkNotNull(Thread.currentThread().contextClassLoader ?: ClassLoader.getSystemClassLoader())
        .getResources(path).toList()
    check(urls.isNotEmpty()) { "Missing resource: $path" }
    val merged = linkedMapOf<String, JsonElement>()
    urls.forEach { url ->
        Json.parseToJsonElement(url.readText()).jsonObject.forEach { (key, value) ->
            val existing = merged.putIfAbsent(key, value)
            check(existing == null || existing == value) { "Conflicting values for $key in $path ($url)" }
        }
    }
    return JsonObject(merged)
}
