package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla

import com.google.gson.JsonObject
import com.mojang.serialization.Codec
import com.mojang.serialization.JsonOps
import net.minecraft.server.packs.PackResources
import net.minecraft.server.packs.metadata.MetadataSectionType
import net.minecraft.server.packs.resources.ResourceMetadata
import net.minecraft.util.GsonHelper

/**
 * 資源設定檔（`.mcmeta`）中的一個 JSON 區段。
 *
 * @param T 區段內容的型別。
 * @property name 區段名稱。
 * @property read 從區段的 JSON 物件讀出內容。內容有錯時丟出例外。
 */
class JsonMetadataSection<T : Any>(val name: String, val read: (JsonObject) -> T) {
    /** 原版讀取這個區段使用的型別。 */
    internal val type: MetadataSectionType<T> = MetadataSectionType(
        name,
        Codec.PASSTHROUGH.xmap(
            { read(GsonHelper.convertToJsonObject(it.convert(JsonOps.INSTANCE).value, name)) },
            { error("Resource metadata is only read: $name") },
        ),
    )
}

/**
 * 讀取資源設定檔中的區段。
 *
 * @param section 要讀取的區段。
 * @return 區段內容。沒有這個區段時為 null。
 */
fun <T : Any> ResourceMetadata.readSection(section: JsonMetadataSection<T>): T? = getSection(section.type).orElse(null)

/**
 * 讀取資源包 `pack.mcmeta` 中的區段。
 *
 * @param section 要讀取的區段。
 * @return 區段內容。沒有這個區段時為 null。
 */
fun <T : Any> PackResources.readSection(section: JsonMetadataSection<T>): T? = getMetadataSection(section.type)
