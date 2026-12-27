package com.doublemoon1119.mahjongcraft.platform.minecraft.text

import com.doublemoon1119.mahjongcraft.logic.base.TileFaceView

/** 規則目前要玩家回答的選擇，以指令可以輸入的文字表示，供手牌查詢與指令補全使用。 */
sealed interface RuleDecisionQuestion {
    /** 選擇步驟的完整 ID，用來查詢步驟名稱。 */
    val stepId: String

    /**
     * 只需要確認。
     *
     * @property stepId 選擇步驟的完整 ID。
     */
    data class Confirmation(override val stepId: String) : RuleDecisionQuestion {
        /** 確認使用的固定文字。 */
        companion object {
            /** 指令中代表確認的文字。 */
            const val TOKEN: String = "confirm"
        }
    }

    /**
     * 從選項中選一個。
     *
     * @property stepId 選擇步驟的完整 ID。
     * @property options 可以選的選項，依規則列出的順序排列。
     */
    data class Choice(
        override val stepId: String,
        val options: List<RuleDecisionOption>,
    ) : RuleDecisionQuestion

    /**
     * 從手牌選出指定張數的牌。
     *
     * @property stepId 選擇步驟的完整 ID。
     * @property tiles 可以選的牌，依手牌的順序排列。
     * @property minCount 最少要選的張數。
     * @property maxCount 最多能選的張數。
     */
    data class TileSelection(
        override val stepId: String,
        val tiles: List<TileFaceView>,
        val minCount: Int,
        val maxCount: Int,
    ) : RuleDecisionQuestion
}
