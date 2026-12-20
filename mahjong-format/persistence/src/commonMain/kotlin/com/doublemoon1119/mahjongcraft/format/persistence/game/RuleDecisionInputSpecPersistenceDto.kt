package com.doublemoon1119.mahjongcraft.format.persistence.game

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** 規則選擇輸入規格的持久化資料。 */
@Serializable
@SerialName("rule_decision_input_spec")
sealed interface RuleDecisionInputSpecPersistenceDto {
    /** 確認輸入。 */
    @Serializable
    @SerialName("confirmation")
    data object Confirmation : RuleDecisionInputSpecPersistenceDto

    /**
     * 單選輸入規格。
     *
     * @property optionIds 可選項目的識別碼。
     * @property previewTileIdsByOptionId 各選項要展示的牌張識別碼。
     * @property passOptionId 代表跳過的選項。沒有時為 null。
     */
    @Serializable
    @SerialName("single_choice")
    data class SingleChoice(
        val optionIds: List<String>,
        val previewTileIdsByOptionId: Map<String, List<String>>,
        val passOptionId: String?,
    ) : RuleDecisionInputSpecPersistenceDto

    /**
     * 牌張選擇輸入規格。
     *
     * @property eligibleTileIds 可選取的牌張識別碼。
     * @property minCount 允許選取的最少數量。
     * @property maxCount 允許選取的最多數量。
     * @property groupByTileId 每張可選牌所屬的組別。空的時候沒有組別限制。
     */
    @Serializable
    @SerialName("tile_selection")
    data class TileSelection(
        val eligibleTileIds: Set<String>,
        val minCount: Int,
        val maxCount: Int,
        val groupByTileId: Map<String, String>,
    ) : RuleDecisionInputSpecPersistenceDto
}
