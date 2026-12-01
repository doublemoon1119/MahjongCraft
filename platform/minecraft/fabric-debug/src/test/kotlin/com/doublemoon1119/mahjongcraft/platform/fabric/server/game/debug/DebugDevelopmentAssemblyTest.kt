package com.doublemoon1119.mahjongcraft.platform.fabric.server.game.debug

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.DebugDevelopmentAssemblyContract
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.koin.core.KoinApplication

/** 以 Fabric 的服務組合驗證 debug 服務接上本體。 */
class DebugDevelopmentAssemblyTest : DebugDevelopmentAssemblyContract() {
    override fun debugServices(): KoinApplication = debugKoinApplication()

    /** 讀取 debug 模組 `fabric.mod.json` 的進入點；Fabric 的進入點可寫成類別名稱或帶 `value` 的物件。 */
    override fun declaredDevelopmentEntrypoints(): List<String> {
        val metadata = javaClass.classLoader.getResources("fabric.mod.json").toList()
            .map { url -> Json.parseToJsonElement(url.readText()).jsonObject }
            .single { it["id"]?.jsonPrimitive?.content == DEBUG_MOD_ID }
        val entrypoints = metadata["entrypoints"]?.jsonObject?.get(DEVELOPMENT_ENTRYPOINT)?.jsonArray ?: return emptyList()
        return entrypoints.map { entry ->
            when (entry) {
                is JsonPrimitive -> entry.content
                is JsonObject -> checkNotNull(entry["value"]).jsonPrimitive.content
                else -> error("Unexpected entrypoint declaration: $entry")
            }
        }
    }
}
