package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla

import com.google.gson.JsonObject
import net.minecraft.server.packs.PackResources
import net.minecraft.server.packs.metadata.MetadataSectionSerializer
import net.minecraft.server.packs.resources.ResourceMetadata

/**
 * 資源設定檔（`.mcmeta`）中的一個 JSON 區段。
 *
 * @param T 區段內容的型別。
 * @property name 區段名稱。
 * @property read 從區段的 JSON 物件讀出內容。內容有錯時丟出例外。
 */
class JsonMetadataSection<T : Any>(val name: String, val read: (JsonObject) -> T) : MetadataSectionSerializer<T> {
    override fun getMetadataSectionName(): String = name

    override fun fromJson(json: JsonObject): T = read(json)
}

/**
 * 讀取資源設定檔中的區段。
 *
 * @param section 要讀取的區段。
 * @return 區段內容。沒有這個區段時為 null。
 */
fun <T : Any> ResourceMetadata.readSection(section: JsonMetadataSection<T>): T? = getSection(section).orElse(null)

/**
 * 讀取資源包 `pack.mcmeta` 中的區段。
 *
 * @param section 要讀取的區段。
 * @return 區段內容。沒有這個區段時為 null。
 */
fun <T : Any> PackResources.readSection(section: JsonMetadataSection<T>): T? = getMetadataSection(section)
