package com.doublemoon1119.mahjongcraft.platform.minecraft.history

import com.doublemoon1119.mahjongcraft.format.persistence.renaming.withCurrentTileTypeIds
import com.doublemoon1119.mahjongcraft.format.protocol.conversion.platform.NetworkDtoRegistries
import com.doublemoon1119.mahjongcraft.format.protocol.conversion.platform.NetworkJson
import com.doublemoon1119.mahjongcraft.format.protocol.model.TileDto
import com.doublemoon1119.mahjongcraft.format.protocol.model.toDomain
import com.doublemoon1119.mahjongcraft.format.protocol.model.toDto
import com.doublemoon1119.mahjongcraft.logic.judgment.HandReadinessAnalysis
import com.doublemoon1119.mahjongcraft.logic.judgment.WaitingTileAvailability
import com.doublemoon1119.mahjongcraft.logic.judgment.WaitingTileAvailabilityIds
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

/**
 * 牌譜呈現附註中 [ReplayHandAnalysis] 的寫法。
 *
 * - 聽的牌：`"w": {"座位": [狀態, [牌, 剩餘張數], [牌, 剩餘張數, 和牌資格]]}`。沒有狀態時為 null，沒有限制的牌不寫和牌資格。
 * - 會放銃的牌：`"d": [局內牌索引]`，由小到大。
 *
 * 沒有內容的項目不寫，兩項都沒有時仍寫成空物件，和沒有記下分析的牌譜區分。
 */
internal object ReplayHandAnalysisFormat {
    /** 聽的牌欄位。 */
    private const val WAITS = "w"

    /** 會放銃的牌欄位。 */
    private const val DEAL_IN = "d"

    /**
     * 寫出分析。
     *
     * @param analysis 分析。
     * @param registries 寫出牌所用的網路資料登記。
     * @return JSON 物件。
     */
    fun encode(analysis: ReplayHandAnalysis, registries: NetworkDtoRegistries): JsonObject = JsonObject(
        content = buildMap {
            if (analysis.readiness.isNotEmpty()) {
                put(WAITS, JsonObject(analysis.readiness.entries.associate { (seat, readiness) -> seat.toString() to encodeReadiness(readiness, NetworkJson(registries)) }))
            }
            if (analysis.dealInTiles.isNotEmpty()) put(DEAL_IN, JsonArray(analysis.dealInTiles.sorted().map(::JsonPrimitive)))
        },
    )

    /**
     * 讀取分析。
     *
     * @param element 保存的 JSON。
     * @param registries 讀取牌所用的網路資料登記。
     * @return 分析。格式不符時為 null。
     */
    fun decode(element: JsonElement, registries: NetworkDtoRegistries): ReplayHandAnalysis? {
        val root = element as? JsonObject ?: return null
        if (!root.keys.all { it == WAITS || it == DEAL_IN }) return null
        val readiness = when (val waits = root[WAITS]) {
            null -> emptyMap()
            is JsonObject -> waits.entries.associate { (seat, value) ->
                (noteSeatIndex(seat) ?: return null) to (decodeReadiness(value, NetworkJson(registries)) ?: return null)
            }
            else -> return null
        }
        val dealInTiles = when (val tiles = root[DEAL_IN]) {
            null -> emptySet()
            is JsonArray -> tiles.mapTo(mutableSetOf()) { tile -> tile.noteInteger?.takeIf { it >= 0 } ?: return null }
            else -> return null
        }
        return ReplayHandAnalysis(readiness = readiness, dealInTiles = dealInTiles)
    }

    /**
     * 寫出一個座位的手牌分析。
     *
     * @param readiness 手牌分析。
     * @param json 寫出牌所用的格式。
     * @return JSON 陣列。
     */
    private fun encodeReadiness(readiness: HandReadinessAnalysis, json: NetworkJson): JsonArray = JsonArray(
        content = listOf(readiness.statusIndicatorId?.let(::JsonPrimitive) ?: JsonNull) + readiness.waitingTiles.map { wait ->
            val tile = Json.parseToJsonElement(json.encodeToString(TileDto.serializer(), wait.tile.toDto()))
            val availability = wait.winAvailability.takeIf { it != WaitingTileAvailabilityIds.WIN_AVAILABLE }?.let(::JsonPrimitive)
            JsonArray(listOfNotNull(tile, JsonPrimitive(wait.remainingCount), availability))
        },
    )

    /**
     * 讀取一個座位的手牌分析。
     *
     * @param element 保存的 JSON。
     * @param json 讀取牌所用的格式。
     * @return 手牌分析。格式不符時為 null。
     */
    private fun decodeReadiness(element: JsonElement, json: NetworkJson): HandReadinessAnalysis? {
        val parts = (element as? JsonArray)?.takeIf { it.isNotEmpty() } ?: return null
        val status = when (val value = parts.first()) {
            JsonNull -> null
            else -> text(value) ?: return null
        }
        return HandReadinessAnalysis(waitingTiles = parts.drop(1).map { decodeWait(it, json) ?: return null }, statusIndicatorId = status)
    }

    /**
     * 讀取一張聽的牌。
     *
     * @param element 保存的 JSON。
     * @param json 讀取牌所用的格式。
     * @return 聽的牌。格式不符時為 null。
     */
    private fun decodeWait(element: JsonElement, json: NetworkJson): WaitingTileAvailability? {
        val parts = (element as? JsonArray)?.takeIf { it.size in 2..3 } ?: return null
        val tile = runCatching { json.decodeFromString(TileDto.serializer(), parts[0].withCurrentTileTypeIds().toString()).toDomain() }.getOrNull() ?: return null
        return WaitingTileAvailability(
            tile = tile,
            remainingCount = parts[1].noteInteger?.takeIf { it >= 0 } ?: return null,
            winAvailability = if (parts.size == 2) WaitingTileAvailabilityIds.WIN_AVAILABLE else text(parts[2]) ?: return null,
        )
    }

    /**
     * 讀取字串。
     *
     * @param value 待讀取的值。
     * @return 字串。不是字串時為 null。
     */
    private fun text(value: JsonElement): String? = (value as? JsonPrimitive)?.takeIf { it.isString }?.contentOrNull
}
