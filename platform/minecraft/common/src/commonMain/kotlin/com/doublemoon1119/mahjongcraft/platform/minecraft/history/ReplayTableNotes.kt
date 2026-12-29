package com.doublemoon1119.mahjongcraft.platform.minecraft.history

import com.doublemoon1119.mahjongcraft.format.persistence.history.replay.ReplayWallLayoutFormat
import com.doublemoon1119.mahjongcraft.format.protocol.conversion.platform.NetworkDtoRegistries
import com.doublemoon1119.mahjongcraft.logic.module.PublicPlayerIndicator
import com.doublemoon1119.mahjongcraft.logic.table.layout.TileWallPlacement
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.v0.BuiltInRoundInfoLineKeys
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.v0.RoundInfoLine
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.v0.TablePropPlacement
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.info.RoundInfoLineCodec
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull

/**
 * 牌譜為每份桌況保存的呈現附註，回放時與遊戲中用同樣的資料擺牌與畫出桌上的資訊。
 *
 * 這些資料在對局中由規則或桌子依完整桌況算出，牌譜本身沒有足夠資料重算，所以保存結果。
 *
 * @property extraWallReach 手牌與副露要讓開、但目前沒有牌牆牌的牌牆格位，例如之後補牌會用到的位置。
 * @property scatterPatternSeed 散放牌河這一局使用的位置表種子。牌河不散放時為 null。
 * @property roundInfo 本局資訊面板的內容，由規則提供。
 * @property tableInfo 桌面局況面板中央的文字，由規則提供。牌譜只在它與 [roundInfo] 不同時記下，沒有記下時與 [roundInfo] 相同，
 * 例如 0.4.0 保存的牌譜。
 * @property playerIndicators 各座位玩家資訊上的公開標記，例如立直。沒有列出的座位沒有標記。
 * @property tableProps 規則描述的桌上物件，例如點棒。
 * @property drawHandReveals 流局（包含途中流局）結束時各座位的手牌是否公開：公開的倒下、其他的蓋起來。本局先胡牌退場的座位與不是流局
 * 結束的桌況不列出。
 * @property handAnalysis 各家聽的牌與會放銃的牌。本局已經結束時沒有內容。沒有記下時為 null，例如 0.4.0 保存的牌譜。
 */
data class ReplayTableNotes(
    val extraWallReach: Set<TileWallPlacement>,
    val scatterPatternSeed: Int?,
    val roundInfo: List<RoundInfoLine>,
    val tableInfo: List<RoundInfoLine>,
    val playerIndicators: Map<Int, List<PublicPlayerIndicator>>,
    val tableProps: List<TablePropPlacement>,
    val drawHandReveals: Map<Int, Boolean>,
    val handAnalysis: ReplayHandAnalysis?,
) {
    /**
     * 寫成牌譜保存的 JSON 物件。空的項目不寫。
     *
     * @param registries 寫出桌上物件中牌面所用的網路資料登記。
     * @return 附註物件。沒有任何內容時為 null。
     */
    fun encode(registries: NetworkDtoRegistries): JsonObject? {
        val fields = buildMap {
            if (extraWallReach.isNotEmpty()) put(WALL_REACH, JsonArray(extraWallReach.map(ReplayWallLayoutFormat::encodePlacement)))
            scatterPatternSeed?.let { put(SCATTER_SEED, JsonPrimitive(it)) }
            if (roundInfo.isNotEmpty()) put(ROUND_INFO, Json.parseToJsonElement(RoundInfoLineCodec.encode(roundInfo)))
            if (tableInfo != roundInfo) put(TABLE_INFO, Json.parseToJsonElement(RoundInfoLineCodec.encode(tableInfo)))
            val indicators = playerIndicators.filterValues { it.isNotEmpty() }
            if (indicators.isNotEmpty()) put(INDICATORS, ReplayPanelNotesFormat.encodeIndicators(indicators))
            if (tableProps.isNotEmpty()) put(TABLE_PROPS, JsonArray(tableProps.map { ReplayPanelNotesFormat.encodeProp(it, registries) }))
            if (drawHandReveals.isNotEmpty()) put(DRAW_HANDS, JsonObject(drawHandReveals.entries.associate { (seat, revealed) -> seat.toString() to JsonPrimitive(revealed) }))
            handAnalysis?.let { put(HAND_ANALYSIS, ReplayHandAnalysisFormat.encode(it, registries)) }
        }
        return fields.takeIf { it.isNotEmpty() }?.let(::JsonObject)
    }

    /** 附註的欄位名稱與讀取。 */
    companion object {
        /** 讓位範圍欄位。 */
        private const val WALL_REACH: String = "wallReach"

        /** 位置表種子欄位。 */
        private const val SCATTER_SEED: String = "scatterSeed"

        /** 本局資訊欄位。 */
        private const val ROUND_INFO: String = "roundInfo"

        /** 桌面局況面板文字欄位。 */
        private const val TABLE_INFO: String = "tableInfo"

        /** 0.4.0 的日麻記下剩餘張數用的 key。 */
        private const val RIICHI_WALL_REMAINING: String = "mahjongcraft:riichi/wall_remaining"

        /** 玩家公開標記欄位。 */
        private const val INDICATORS: String = "indicators"

        /** 桌上物件欄位。 */
        private const val TABLE_PROPS: String = "props"

        /** 流局手牌公開欄位。 */
        private const val DRAW_HANDS: String = "drawHands"

        /** 各家聽的牌與會放銃的牌欄位。 */
        private const val HAND_ANALYSIS: String = "hands"

        /** 所有欄位名稱。 */
        private val FIELDS: Set<String> = setOf(WALL_REACH, SCATTER_SEED, ROUND_INFO, TABLE_INFO, INDICATORS, TABLE_PROPS, DRAW_HANDS, HAND_ANALYSIS)

        /** 沒有任何附註時的內容。 */
        val EMPTY: ReplayTableNotes = ReplayTableNotes(
            extraWallReach = emptySet(),
            scatterPatternSeed = null,
            roundInfo = emptyList(),
            tableInfo = emptyList(),
            playerIndicators = emptyMap(),
            tableProps = emptyList(),
            drawHandReveals = emptyMap(),
            handAnalysis = null,
        )

        /**
         * 讀取牌譜保存的附註原文。各家聽的牌與會放銃的牌不影響擺放，格式不符時只當作沒有記下。
         *
         * @param text 附註原文。沒有附註時為 null。
         * @param registries 讀取桌上物件中牌面所用的網路資料登記。
         * @return 附註。原文格式不符時為 null。
         */
        fun decode(text: String?, registries: NetworkDtoRegistries): ReplayTableNotes? {
            if (text == null) return EMPTY
            val root = runCatching { Json.parseToJsonElement(text) }.getOrNull() as? JsonObject ?: return null
            if (!root.keys.all { it in FIELDS }) return null
            val reach = when (val value = root[WALL_REACH]) {
                null -> emptySet()
                is JsonArray -> value.map { ReplayWallLayoutFormat.decodePlacement(it) ?: return null }.toSet()
                else -> return null
            }
            val seed = root[SCATTER_SEED]?.let { it.noteInteger ?: return null }
            val roundInfo = root[ROUND_INFO]?.let { lines(it) ?: return null }.orEmpty()
            val tableInfo = root[TABLE_INFO]?.let { lines(it) ?: return null } ?: roundInfo.map(::withSharedRemainingKey)
            val indicators = root[INDICATORS]?.let { ReplayPanelNotesFormat.decodeIndicators(it) ?: return null }.orEmpty()
            val props = when (val value = root[TABLE_PROPS]) {
                null -> emptyList()
                is JsonArray -> value.map { ReplayPanelNotesFormat.decodeProp(it, registries) ?: return null }
                else -> return null
            }
            val drawHands = when (val value = root[DRAW_HANDS]) {
                null -> emptyMap()
                is JsonObject -> value.entries.associate { (seat, revealed) ->
                    val seatIndex = noteSeatIndex(seat) ?: return null
                    seatIndex to ((revealed as? JsonPrimitive)?.takeUnless { it.isString }?.booleanOrNull ?: return null)
                }
                else -> return null
            }
            val handAnalysis = root[HAND_ANALYSIS]?.let { ReplayHandAnalysisFormat.decode(it, registries) }
            return ReplayTableNotes(
                extraWallReach = reach,
                scatterPatternSeed = seed,
                roundInfo = roundInfo,
                tableInfo = tableInfo,
                playerIndicators = indicators,
                tableProps = props,
                drawHandReveals = drawHands,
                handAnalysis = handAnalysis,
            )
        }

        /**
         * 讀取局況行。
         *
         * @param value 待讀取的值。
         * @return 局況行。格式不符時為 null。
         */
        private fun lines(value: JsonElement): List<RoundInfoLine>? = (value as? JsonArray)?.let { array ->
            RoundInfoLineCodec.decode(array.toString()).takeIf { it.size == array.size }
        }

        /**
         * 0.4.0 的日麻以自己的 key 記下剩餘張數。改成共用的 key，桌面局況面板才認得出來。
         *
         * @param line 本局資訊的文字行。
         * @return 使用共用 key 的文字行。
         */
        private fun withSharedRemainingKey(line: RoundInfoLine): RoundInfoLine = if (line.key == RIICHI_WALL_REMAINING) line.copy(key = BuiltInRoundInfoLineKeys.WALL_REMAINING) else line
    }
}
