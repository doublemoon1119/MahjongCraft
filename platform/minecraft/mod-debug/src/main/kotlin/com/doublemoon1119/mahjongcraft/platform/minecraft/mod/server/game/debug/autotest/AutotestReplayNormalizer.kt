package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.autotest

import com.doublemoon1119.mahjongcraft.format.persistence.history.replay.CompactReplayCodec
import com.doublemoon1119.mahjongcraft.format.persistence.history.replay.DecodedReplayHeader
import com.doublemoon1119.mahjongcraft.format.persistence.history.replay.DecodedReplayTransaction
import com.doublemoon1119.mahjongcraft.format.persistence.history.replay.ReplayReadLimits
import com.doublemoon1119.mahjongcraft.format.persistence.history.replay.ReplayRoundVisitor
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.put
import java.security.MessageDigest
import kotlin.uuid.Uuid

/**
 * 把一場牌譜整理成可以跨次執行比對的內容：同樣的種子與規則打出同樣的牌局時，整理後的內容逐字相同。
 *
 * 會因執行而不同、又不代表牌局行為的部分如下處理，其他內容原樣保留：
 * - 對局、場地識別碼與開局時刻：不放進結果。
 * - 交易時刻：解碼後的交易本來就沒有時刻。
 * - AI 玩家的識別碼：每次開局隨機產生，換成 `AI#座位`；固定身分的玩家保留原識別碼。規則自己的附加資料也可能記下玩家識別碼
 *   （例如香港麻將的 `playerId`），所以牌譜中任何位置的 AI 識別碼，不論是值還是欄位名稱，都一律替換。
 * - 桌況附註中的散放牌河位置表種子：由每次建立牌桌時隨機產生的牌桌識別碼算出，只影響牌河擺放，從每份桌況與
 *   每個中間段落去掉；附註因此變空時，與沒有附註一樣記為 null。
 *
 * 交易中依序呈現的中間段落除了上述種子以外原樣保留，段落中的牌索引與呈現代碼由同一份牌譜決定，同樣的牌局得到相同內容。
 *
 * 牌種索引換成實際牌種，字典順序不同但內容相同的牌譜整理後相同。物件欄位依名稱排序後不排版序列化。
 * 讀取牌譜時檢查資源上限；內容邊序列化邊寫出並計算雜湊，不同時持有整場的每份桌況，寫出的字元數超過上限時立刻停止。
 */
internal object AutotestReplayNormalizer {
    /** 整理規則的版本。規則改變時加一，舊版本的指紋不再拿來比較。 */
    const val VERSION: Int = 4

    /** 桌況中的呈現附註欄位。 */
    private const val PRESENTATION_NOTES = "presentationNotes"

    /** 呈現附註中的散放牌河位置表種子欄位。 */
    private const val SCATTER_SEED = "scatterSeed"

    /** 取出一個位元組的無號值。 */
    private const val BYTE_MASK = 0xff

    /** 十六進位。 */
    private const val HEX_RADIX = 16

    /**
     * 整理一場牌譜並寫出。
     *
     * 每一局至少要有一筆交易，第一筆必須開啟該局，其後的交易都不能開啟新局；不符合時視為牌譜損壞。
     *
     * @param document 牌譜文件，用 [CompactReplayCodec.visitRounds] 逐局讀取。
     * @param matchId 這場牌譜應屬的對局；header 記錄的對局不同時拒絕。
     * @param out 寫出整理後內容的目的地。
     * @param maximumChars 允許寫出的字元數上限。
     * @param limits 讀取牌譜時的資源上限，在展開與重建每份桌況時檢查。
     * @return 寫出內容的雜湊與交易筆數。
     * @throws IllegalStateException 超過字元數上限時。
     * @throws IllegalArgumentException 牌譜不符合格式或開局順序，或讀取超過資源上限時。
     */
    fun write(document: JsonObject, matchId: Uuid, out: Appendable, maximumChars: Long, limits: ReplayReadLimits = ReplayReadLimits()): Result {
        val header = CompactReplayCodec.decodeHeader(document, matchId, limits)
        val aiSeatNames = header.players.withIndex()
            .filter { (_, player) -> player.aiStrategyKey != null }
            .associate { (seat, player) -> player.id.toString() to aiSeatName(seat) }
        val sink = Sink(out, maximumChars, aiSeatNames)
        val types = header.tileTypes
        sink.append("{\"flow\":")
        sink.canonical(header.flow)
        sink.append(",\"normalization\":$VERSION,\"players\":")
        sink.canonical(players(header))
        sink.append(",\"rounds\":[")
        var transactionCount = 0
        var roundCount = 0
        var roundTransactions = 0
        CompactReplayCodec.visitRounds(
            document = document,
            visitor = object : ReplayRoundVisitor {
                override fun round(number: Int, openingTileTypes: List<Int>, initial: JsonElement) {
                    if (roundCount > 0) {
                        require(roundTransactions > 0) { "Replay round has no transactions" }
                        sink.append("]},")
                    }
                    roundCount++
                    roundTransactions = 0
                    sink.append("{\"initial\":")
                    sink.canonical(withoutScatterSeed(initial))
                    sink.append(",\"number\":$number,\"tiles\":")
                    sink.canonical(JsonArray(openingTileTypes.map(types::get)))
                    sink.append(",\"transactions\":[")
                }

                override fun transaction(transaction: DecodedReplayTransaction) {
                    require(transaction.isRoundOpening == (roundTransactions == 0)) { "Replay round opening is out of order" }
                    if (roundTransactions > 0) sink.append(",")
                    roundTransactions++
                    transactionCount++
                    writeTransaction(sink, transaction, types)
                }
            },
            limits = limits,
        )
        if (roundCount > 0) {
            require(roundTransactions > 0) { "Replay round has no transactions" }
            sink.append("]}")
        }
        sink.append("],\"rule\":")
        sink.canonical(header.rule)
        sink.append("}")
        return Result(sha256 = sink.sha256(), transactionCount = transactionCount)
    }

    /**
     * 整理後的一場牌譜。
     *
     * @property sha256 寫出內容以 UTF-8 編碼後的 SHA-256，十六進位小寫。
     * @property transactionCount 各局交易筆數的總和。
     */
    data class Result(val sha256: String, val transactionCount: Int)

    /**
     * 依初始座位列出玩家，AI 玩家的識別碼換成座位代號。
     *
     * @param header 牌譜的 header。
     * @return 玩家清單。
     */
    private fun players(header: DecodedReplayHeader): JsonArray = buildJsonArray {
        header.players.forEachIndexed { seat, player ->
            addJsonObject {
                put("seat", seat)
                put("id", if (player.aiStrategyKey != null) aiSeatName(seat) else player.id.toString())
                put("ai", player.aiStrategyKey)
            }
        }
    }

    /**
     * AI 玩家的座位代號。
     *
     * @param seat 初始座位。
     * @return 代號。
     */
    private fun aiSeatName(seat: Int): String = "AI#$seat"

    /**
     * 寫出一筆交易整理後的 JSON，欄位依名稱排序。
     *
     * @param sink 寫出的目的地。
     * @param transaction 交易內容。
     * @param types 全場牌種字典。
     */
    private fun writeTransaction(sink: Sink, transaction: DecodedReplayTransaction, types: List<JsonElement>) {
        sink.append("{\"actors\":")
        sink.canonical(JsonArray(transaction.actorSeats.map { seat -> seat?.let(::JsonPrimitive) ?: JsonNull }))
        sink.append(",\"facts\":")
        sink.canonical(JsonArray(transaction.facts))
        sink.append(",\"frames\":")
        sink.canonical(JsonArray(transaction.frames.map(::withoutScatterSeed)))
        sink.append(",\"newTiles\":")
        sink.canonical(JsonArray(transaction.newTileTypes.map(types::get)))
        sink.append(",\"opening\":${transaction.isRoundOpening},\"projection\":")
        sink.canonical(withoutScatterSeed(transaction.projection))
        sink.append("}")
    }

    /**
     * 從一份桌況或一個中間段落去掉散放牌河位置表種子。
     *
     * @param projection 一份桌況或一個中間段落，附註放在同樣的欄位。
     * @return 去掉種子後的桌況；沒有種子時原樣回傳。
     */
    private fun withoutScatterSeed(projection: JsonElement): JsonElement {
        val state = projection as? JsonObject ?: return projection
        val notes = state[PRESENTATION_NOTES] as? JsonObject ?: return projection
        if (SCATTER_SEED !in notes) return projection
        val remaining = notes - SCATTER_SEED
        return JsonObject(state + (PRESENTATION_NOTES to if (remaining.isEmpty()) JsonNull else JsonObject(remaining)))
    }

    /**
     * 寫出整理後的內容，同時計算雜湊並檢查字元數上限。
     *
     * @property out 寫出的目的地。
     * @property maximumChars 允許寫出的字元數上限。
     * @property replacements 要替換的字串，以原本的內容索引。
     */
    private class Sink(private val out: Appendable, private val maximumChars: Long, private val replacements: Map<String, String>) {
        /** 已寫出內容的雜湊計算。 */
        private val digest = MessageDigest.getInstance("SHA-256")

        /** 已寫出的字元數。 */
        private var chars = 0L

        /**
         * 寫出一段文字。
         *
         * @param text 文字。
         */
        fun append(text: String) {
            chars += text.length
            check(chars <= maximumChars) { "Normalized replay exceeds $maximumChars characters" }
            digest.update(text.encodeToByteArray())
            out.append(text)
        }

        /**
         * 把內容序列化成物件欄位依名稱排序、陣列保持順序的不排版 JSON，邊序列化邊寫出。整個字串符合 [replacements] 的值與
         * 欄位名稱先替換，欄位以替換後的名稱排序。
         *
         * @param element 要寫出的內容。
         */
        fun canonical(element: JsonElement) {
            when (element) {
                is JsonObject -> {
                    append("{")
                    element.entries.map { (key, value) -> (replacements[key] ?: key) to value }.sortedBy { it.first }.forEachIndexed { index, (key, value) ->
                        if (index > 0) append(",")
                        append(JsonPrimitive(key).toString())
                        append(":")
                        canonical(value)
                    }
                    append("}")
                }
                is JsonArray -> {
                    append("[")
                    element.forEachIndexed { index, value ->
                        if (index > 0) append(",")
                        canonical(value)
                    }
                    append("]")
                }
                is JsonPrimitive -> append((replacements[element.content]?.takeIf { element.isString }?.let(::JsonPrimitive) ?: element).toString())
            }
        }

        /**
         * 已寫出內容的雜湊。
         *
         * @return 十六進位小寫的 SHA-256。
         */
        fun sha256(): String = digest.digest().joinToString("") { (it.toInt() and BYTE_MASK).toString(HEX_RADIX).padStart(2, '0') }
    }
}
