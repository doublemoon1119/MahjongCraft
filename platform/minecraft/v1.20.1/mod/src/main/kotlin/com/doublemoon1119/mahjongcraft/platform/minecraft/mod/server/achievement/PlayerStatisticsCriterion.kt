package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.achievement

import com.doublemoon1119.mahjongcraft.flow.api.statistics.v0.PlayerStatisticsTotals
import com.doublemoon1119.mahjongcraft.platform.minecraft.achievement.PlayerStatisticsCondition
import com.doublemoon1119.mahjongcraft.platform.minecraft.achievement.PlayerStatisticsCount
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.metadata.v0.MinecraftModMetadata
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.resourceId
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import net.minecraft.advancements.critereon.AbstractCriterionTriggerInstance
import net.minecraft.advancements.critereon.ContextAwarePredicate
import net.minecraft.advancements.critereon.DeserializationContext
import net.minecraft.advancements.critereon.SerializationContext
import net.minecraft.advancements.critereon.SimpleCriterionTrigger
import net.minecraft.resources.ResourceLocation
import net.minecraft.server.level.ServerPlayer
import net.minecraft.util.GsonHelper

/**
 * 「對局數據」進度條件：玩家累計的對局數據達到門檻時成立。
 *
 * 條件 JSON：
 * - `rules`：一起合計的規則模組 ID 陣列。
 * - `counts`：共同次數的名稱陣列，見 [PlayerStatisticsCount]。
 * - `ranks`：最終名次陣列。
 * - `patterns`：和牌條目 ID 陣列。
 * - `items`：統計項目 ID 陣列。
 * - `at_least`：合計至少要達到的值。
 *
 * `counts`、`ranks`、`patterns` 與 `items` 至少要有一個，同時指定時全部合計。
 */
class PlayerStatisticsCriterion : SimpleCriterionTrigger<PlayerStatisticsCriterion.Conditions>() {
    override fun getId(): ResourceLocation = ID

    override fun createInstance(
        obj: JsonObject,
        playerPredicate: ContextAwarePredicate,
        predicateDeserializer: DeserializationContext,
    ): Conditions = Conditions(playerPredicate, conditionFromJson(obj))

    /**
     * 以 [totals] 檢查玩家正在追蹤的條件。
     *
     * @param player 在線玩家。
     * @param totals 玩家在各規則的累計對局數據。
     */
    fun trigger(player: ServerPlayer, totals: List<PlayerStatisticsTotals>) {
        trigger(player) { conditions -> conditions.condition.matches(totals) }
    }

    /**
     * 解析後的條件。
     *
     * @param playerPredicate 原版進度系統的玩家條件。
     * @property condition 與 Minecraft 版本無關的條件內容。
     */
    class Conditions(
        playerPredicate: ContextAwarePredicate,
        val condition: PlayerStatisticsCondition,
    ) : AbstractCriterionTriggerInstance(ID, playerPredicate) {
        override fun serializeToJson(predicateSerializer: SerializationContext): JsonObject = super.serializeToJson(predicateSerializer).apply {
            add(RULES, condition.ruleModuleIds.toJson())
            if (condition.counts.isNotEmpty()) add(COUNTS, condition.counts.mapTo(linkedSetOf()) { it.serializedName }.toJson())
            if (condition.ranks.isNotEmpty()) add(RANKS, JsonArray().also { array -> condition.ranks.forEach(array::add) })
            if (condition.patternIds.isNotEmpty()) add(PATTERNS, condition.patternIds.toJson())
            if (condition.itemIds.isNotEmpty()) add(ITEMS, condition.itemIds.toJson())
            addProperty(AT_LEAST, condition.atLeast)
        }
    }

    /** 進度條件識別碼與 JSON 欄位解析。 */
    companion object {
        /** 進度 JSON 引用此條件的 trigger ID。 */
        val ID: ResourceLocation = resourceId(MinecraftModMetadata.MOD_ID, "player_statistics")

        /** 規則模組 ID 清單欄位。 */
        private const val RULES = "rules"

        /** 共同次數清單欄位。 */
        private const val COUNTS = "counts"

        /** 最終名次清單欄位。 */
        private const val RANKS = "ranks"

        /** 和牌條目 ID 清單欄位。 */
        private const val PATTERNS = "patterns"

        /** 統計項目 ID 清單欄位。 */
        private const val ITEMS = "items"

        /** 合計至少必須達到的門檻欄位。 */
        private const val AT_LEAST = "at_least"

        /**
         * 解析條件 JSON。欄位缺漏或格式錯誤時拋出例外，讓原版載入流程略過該進度並記錄原因。
         *
         * @param obj 進度 JSON 的 `conditions` 物件。
         * @return 條件內容。
         */
        internal fun conditionFromJson(obj: JsonObject): PlayerStatisticsCondition = PlayerStatisticsCondition(
            ruleModuleIds = GsonHelper.getAsJsonArray(obj, RULES).toIds(RULES),
            counts = obj.optionalArray(COUNTS).toIds(COUNTS).mapTo(linkedSetOf(), PlayerStatisticsCount::of),
            ranks = obj.optionalArray(RANKS).mapTo(linkedSetOf()) { GsonHelper.convertToInt(it, RANKS) },
            patternIds = obj.optionalArray(PATTERNS).toIds(PATTERNS),
            itemIds = obj.optionalArray(ITEMS).toIds(ITEMS),
            atLeast = GsonHelper.getAsInt(obj, AT_LEAST),
        )

        /**
         * 讀取可以省略的陣列欄位。
         *
         * @param field 欄位名稱。
         * @return 欄位的內容。省略時為空陣列。
         */
        private fun JsonObject.optionalArray(field: String): JsonArray = if (has(field)) GsonHelper.getAsJsonArray(this, field) else JsonArray()

        /**
         * 讀取 ID 清單。
         *
         * @param field 欄位名稱，用於錯誤訊息。
         * @return 依原順序排列的 ID。
         */
        private fun JsonArray.toIds(field: String): Set<String> = mapTo(linkedSetOf()) { GsonHelper.convertToString(it, field) }

        /** 轉為 ID 清單欄位。 */
        private fun Set<String>.toJson(): JsonArray = JsonArray().also { array -> forEach(array::add) }
    }
}
