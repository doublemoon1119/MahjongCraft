package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.achievement

import com.doublemoon1119.mahjongcraft.platform.minecraft.achievement.AchievementCondition
import com.doublemoon1119.mahjongcraft.platform.minecraft.achievement.PlayerAchievements
import com.doublemoon1119.mahjongcraft.platform.minecraft.achievement.StatisticThreshold
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.metadata.v0.MinecraftModMetadata
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.resourceId
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.gson.JsonPrimitive
import net.minecraft.advancements.critereon.AbstractCriterionTriggerInstance
import net.minecraft.advancements.critereon.ContextAwarePredicate
import net.minecraft.advancements.critereon.DeserializationContext
import net.minecraft.advancements.critereon.SerializationContext
import net.minecraft.advancements.critereon.SimpleCriterionTrigger
import net.minecraft.resources.ResourceLocation
import net.minecraft.server.level.ServerPlayer
import net.minecraft.util.GsonHelper

/**
 * 「麻將成果」進度條件：玩家在同一次交易中達成指定成果時成立。
 *
 * 條件 JSON：
 * - `achievements`：成果 ID 陣列，必須全部在同一次觸發中成立。
 * - `rule`：選填，限定規則模組 ID。
 * - `statistic` 與 `at_least`：選填，玩家該統計值至少要達到 `at_least`。
 */
class MahjongAchievementCriterion : SimpleCriterionTrigger<MahjongAchievementCriterion.Conditions>() {
    override fun getId(): ResourceLocation = ID

    override fun createInstance(
        obj: JsonObject,
        playerPredicate: ContextAwarePredicate,
        predicateDeserializer: DeserializationContext,
    ): Conditions = Conditions(playerPredicate, conditionFromJson(obj))

    /**
     * 以 [achievements] 檢查玩家正在追蹤的條件。
     *
     * @param player 達成成果的在線玩家。
     * @param achievements 同一次交易中這位玩家達成的成果。
     * @param statisticValue 取得玩家目前統計值。應已包含這次交易累加的部分。
     */
    fun trigger(
        player: ServerPlayer,
        achievements: PlayerAchievements,
        statisticValue: (String) -> Int,
    ) {
        trigger(player) { conditions -> conditions.condition.matches(achievements, statisticValue) }
    }

    /**
     * 解析後的條件。
     *
     * @param playerPredicate 原版進度系統的玩家條件。
     * @property condition 與 Minecraft 版本無關的條件內容。
     */
    class Conditions(
        playerPredicate: ContextAwarePredicate,
        val condition: AchievementCondition,
    ) : AbstractCriterionTriggerInstance(ID, playerPredicate) {
        override fun serializeToJson(predicateSerializer: SerializationContext): JsonObject = super.serializeToJson(predicateSerializer).apply {
            add(ACHIEVEMENTS, JsonArray().apply { condition.achievementIds.forEach { add(JsonPrimitive(it)) } })
            condition.ruleModuleId?.let { addProperty(RULE, it) }
            condition.statistic?.let { threshold ->
                addProperty(STATISTIC, threshold.statisticId)
                addProperty(AT_LEAST, threshold.atLeast)
            }
        }
    }

    /** 進度條件識別碼與 JSON 欄位解析。 */
    companion object {
        /** 進度 JSON 引用此條件的 trigger ID。 */
        val ID: ResourceLocation = resourceId(MinecraftModMetadata.MOD_ID, "mahjong_achievement")

        /** 同次觸發必須達成的成果 ID 清單欄位。 */
        private const val ACHIEVEMENTS = "achievements"

        /** 限定規則模組的欄位。 */
        private const val RULE = "rule"

        /** 要檢查門檻的統計 ID 欄位。 */
        private const val STATISTIC = "statistic"

        /** 統計值至少必須達到的門檻欄位。 */
        private const val AT_LEAST = "at_least"

        /**
         * 解析條件 JSON。欄位缺漏或格式錯誤時拋出例外，讓原版載入流程略過該進度並記錄原因。
         *
         * @param obj 進度 JSON 的 `conditions` 物件。
         * @return 條件內容。
         */
        internal fun conditionFromJson(obj: JsonObject): AchievementCondition = AchievementCondition(
            achievementIds = GsonHelper.getAsJsonArray(obj, ACHIEVEMENTS)
                .mapTo(linkedSetOf()) { element -> GsonHelper.convertToString(element, ACHIEVEMENTS) },
            ruleModuleId = GsonHelper.getAsString(obj, RULE, null),
            statistic = GsonHelper.getAsString(obj, STATISTIC, null)?.let { statisticId ->
                StatisticThreshold(statisticId, GsonHelper.getAsInt(obj, AT_LEAST))
            },
        )
    }
}
