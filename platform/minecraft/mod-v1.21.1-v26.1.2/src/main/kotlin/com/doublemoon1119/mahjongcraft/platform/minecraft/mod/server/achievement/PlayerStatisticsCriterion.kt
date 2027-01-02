package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.achievement

import com.doublemoon1119.mahjongcraft.flow.api.statistics.v0.PlayerStatisticsTotals
import com.doublemoon1119.mahjongcraft.platform.minecraft.achievement.PlayerStatisticsCondition
import com.doublemoon1119.mahjongcraft.platform.minecraft.achievement.PlayerStatisticsCount
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.metadata.v0.MinecraftModMetadata
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.ContextAwarePredicate
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.EntityPredicate
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.Identifier
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.SimpleCriterionInstance
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.SimpleCriterionTrigger
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.resourceId
import com.google.gson.JsonObject
import com.mojang.serialization.Codec
import com.mojang.serialization.DataResult
import com.mojang.serialization.JsonOps
import com.mojang.serialization.MapCodec
import com.mojang.serialization.codecs.RecordCodecBuilder
import net.minecraft.server.level.ServerPlayer
import java.util.Optional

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
    override fun codec(): Codec<Conditions> = CONDITIONS_CODEC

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
     * @property playerPredicate 原版進度系統的玩家條件。沒有時為空。
     * @property condition 與 Minecraft 版本無關的條件內容。
     */
    class Conditions(
        val playerPredicate: Optional<ContextAwarePredicate>,
        val condition: PlayerStatisticsCondition,
    ) : SimpleCriterionInstance {
        override fun player(): Optional<ContextAwarePredicate> = playerPredicate
    }

    /**
     * 條件 JSON 的原始欄位，檢查欄位之間的關係前的樣子。
     *
     * @property rules 規則模組 ID。
     * @property counts 共同次數的名稱。
     * @property ranks 最終名次。
     * @property patterns 和牌條目 ID。
     * @property items 統計項目 ID。
     * @property atLeast 合計的門檻。
     */
    private data class ConditionFields(
        val rules: List<String>,
        val counts: List<String>,
        val ranks: List<Int>,
        val patterns: List<String>,
        val items: List<String>,
        val atLeast: Int,
    ) {
        /** 轉成條件內容。內容不合法時拋出例外。 */
        fun toCondition(): PlayerStatisticsCondition = PlayerStatisticsCondition(
            ruleModuleIds = rules.toCollection(linkedSetOf()),
            counts = counts.mapTo(linkedSetOf(), PlayerStatisticsCount::of),
            ranks = ranks.toCollection(linkedSetOf()),
            patternIds = patterns.toCollection(linkedSetOf()),
            itemIds = items.toCollection(linkedSetOf()),
            atLeast = atLeast,
        )
    }

    /** 進度條件識別碼與 JSON 欄位解析。 */
    companion object {
        /** 進度 JSON 引用此條件的 trigger ID。 */
        val ID: Identifier = resourceId(MinecraftModMetadata.MOD_ID, "player_statistics")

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

        /** 玩家條件的欄位。 */
        private const val PLAYER = "player"

        /** 條件內容的欄位，與玩家條件放在同一層。 */
        private val CONDITION_CODEC: MapCodec<PlayerStatisticsCondition> = RecordCodecBuilder.mapCodec<ConditionFields> { instance ->
            instance.group(
                Codec.STRING.listOf().fieldOf(RULES).forGetter(ConditionFields::rules),
                Codec.STRING.listOf().optionalFieldOf(COUNTS, emptyList()).forGetter(ConditionFields::counts),
                Codec.INT.listOf().optionalFieldOf(RANKS, emptyList()).forGetter(ConditionFields::ranks),
                Codec.STRING.listOf().optionalFieldOf(PATTERNS, emptyList()).forGetter(ConditionFields::patterns),
                Codec.STRING.listOf().optionalFieldOf(ITEMS, emptyList()).forGetter(ConditionFields::items),
                Codec.INT.fieldOf(AT_LEAST).forGetter(ConditionFields::atLeast),
            ).apply(instance, ::ConditionFields)
        }.flatXmap(
            { fields ->
                runCatching { fields.toCondition() }.fold(
                    onSuccess = { DataResult.success(it) },
                    onFailure = { error -> DataResult.error { error.message ?: error.toString() } },
                )
            },
            { condition ->
                DataResult.success(
                    ConditionFields(
                        rules = condition.ruleModuleIds.toList(),
                        counts = condition.counts.map { it.serializedName },
                        ranks = condition.ranks.toList(),
                        patterns = condition.patternIds.toList(),
                        items = condition.itemIds.toList(),
                        atLeast = condition.atLeast,
                    ),
                )
            },
        )

        /** 整個條件 JSON 的格式。 */
        private val CONDITIONS_CODEC: Codec<Conditions> = RecordCodecBuilder.create { instance ->
            instance.group(
                EntityPredicate.ADVANCEMENT_CODEC.optionalFieldOf(PLAYER).forGetter(Conditions::playerPredicate),
                CONDITION_CODEC.forGetter(Conditions::condition),
            ).apply(instance, ::Conditions)
        }

        /**
         * 解析條件 JSON。欄位缺漏或格式錯誤時拋出例外，讓原版載入流程略過該進度並記錄原因。
         *
         * @param obj 進度 JSON 的 `conditions` 物件。
         * @return 條件內容。
         */
        internal fun conditionFromJson(obj: JsonObject): PlayerStatisticsCondition = CONDITION_CODEC.codec().parse(JsonOps.INSTANCE, obj).getOrThrow()
    }
}
