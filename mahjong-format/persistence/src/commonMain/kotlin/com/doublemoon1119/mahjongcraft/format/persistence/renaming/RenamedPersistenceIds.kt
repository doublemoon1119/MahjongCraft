package com.doublemoon1119.mahjongcraft.format.persistence.renaming

import com.doublemoon1119.mahjongcraft.logic.MahjongCraftPlatformApi
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** 已更名的牌種識別碼，以舊識別碼為鍵。 */
private val RENAMED_TILE_TYPE_IDS: Map<String, String> =
    listOf("spring", "summer", "autumn", "winter", "plum", "orchid", "chrysanthemum", "bamboo").associate { "mahjongcraft:taiwan/$it" to "mahjongcraft:flower/$it" }

/** 已更名的牌河存檔識別碼，以舊識別碼為鍵。新舊牌河的內容結構相同。 */
private val RENAMED_DISCARD_PILE_KEYS: Map<String, String> =
    listOf("taiwan", "sichuan").associate { "mahjongcraft:$it/discard_pile" to "mahjongcraft:discard_pile" }

/**
 * 查詢保存資料中的牌種目前使用的識別碼。
 *
 * @param typeId 保存的牌種識別碼。
 * @return 更名後的識別碼；沒有更名時為原本的識別碼。
 */
internal fun currentTileTypeId(typeId: String): String = RENAMED_TILE_TYPE_IDS[typeId] ?: typeId

/**
 * 把保存的 JSON 中已更名的牌種換成目前的識別碼。只更動完整的擴充牌，也就是只有 `type` 與 `typeId`、且 `type` 是擴充牌的物件。
 *
 * @receiver 保存的 JSON，可以是任何一層的內容。
 * @return 使用目前識別碼的 JSON，其他內容不變。
 */
@MahjongCraftPlatformApi
fun JsonElement.withCurrentTileTypeIds(): JsonElement = rewriteObjects(JsonObject::withCurrentTileTypeId)

/**
 * 把保存的 JSON 中已更名的牌種與牌河換成目前的識別碼。牌河只更動完整的封套，也就是只有 `typeKey` 與 `payload` 的物件。
 *
 * @receiver 保存的 JSON，可以是任何一層的內容。
 * @return 使用目前識別碼的 JSON，其他內容不變。
 */
internal fun JsonElement.withCurrentPersistenceIds(): JsonElement = rewriteObjects { it.withCurrentTileTypeId().withCurrentDiscardPileKey() }

/**
 * 由內而外改寫每一個 JSON 物件。
 *
 * @receiver 要改寫的 JSON。
 * @param rewrite 改寫一個物件，內層的物件已經改寫過。
 * @return 改寫後的 JSON。
 */
private fun JsonElement.rewriteObjects(rewrite: (JsonObject) -> JsonObject): JsonElement = when (this) {
    is JsonObject -> rewrite(JsonObject(mapValues { (_, value) -> value.rewriteObjects(rewrite) }))
    is JsonArray -> JsonArray(map { it.rewriteObjects(rewrite) })
    is JsonPrimitive -> this
}

/** 這個物件是已更名的擴充牌時，換成目前的識別碼。 */
private fun JsonObject.withCurrentTileTypeId(): JsonObject = if (keys == TILE_KEYS && string("type") == "extension") withRenamed("typeId", RENAMED_TILE_TYPE_IDS) else this

/** 這個物件是已更名的牌河封套時，換成目前的識別碼。 */
private fun JsonObject.withCurrentDiscardPileKey(): JsonObject = if (keys == ENVELOPE_KEYS) withRenamed("typeKey", RENAMED_DISCARD_PILE_KEYS) else this

/**
 * 依對照表更換一個字串欄位。
 *
 * @receiver 要更換的物件。
 * @param key 欄位名稱。
 * @param renamed 以舊值為鍵的對照表。
 * @return 更換後的物件；欄位的值不在對照表時為原物件。
 */
private fun JsonObject.withRenamed(key: String, renamed: Map<String, String>): JsonObject = renamed[string(key)]?.let { JsonObject(this + (key to JsonPrimitive(it))) } ?: this

/**
 * 讀取字串欄位。
 *
 * @receiver 要讀取的物件。
 * @param key 欄位名稱。
 * @return 欄位的字串；沒有欄位或不是字串時為 null。
 */
private fun JsonObject.string(key: String): String? = (this[key] as? JsonPrimitive)?.takeIf { it.isString }?.content

/** 擴充牌的欄位。 */
private val TILE_KEYS: Set<String> = setOf("type", "typeId")

/** 型別封套的欄位。 */
private val ENVELOPE_KEYS: Set<String> = setOf("typeKey", "payload")
