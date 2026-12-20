package com.doublemoon1119.mahjongcraft.flow.common.game.model

import com.doublemoon1119.mahjongcraft.logic.id.NamespacedId
import kotlin.uuid.Uuid

/** 規則選擇步驟要求玩家提交的受控輸入。 */
sealed interface RuleDecisionInputSpec {
    /** 只需確認的輸入。 */
    data object Confirmation : RuleDecisionInputSpec

    /**
     * 從完整 namespaced 選項中選擇一項的輸入。
     *
     * @property optionIds 可選擇的完整命名空間識別碼。不可為空或重複。
     * @property previewTileIdsByOptionId 選項要展示的牌，例如這個選項會用來和牌的牌，依展示順序排列。沒有列出的選項不展示牌。
     * 展示時依觀看者的讀取權顯示牌面。
     * @property passOptionId 代表「不做這件事」的選項，例如放棄特殊和牌。呈現端把它當成一般的跳過，不另佔選項位置。
     * 沒有這種選項時為 null。
     */
    data class SingleChoice(
        val optionIds: List<String>,
        val previewTileIdsByOptionId: Map<String, List<Uuid>> = emptyMap(),
        val passOptionId: String? = null,
    ) : RuleDecisionInputSpec {
        init {
            require(optionIds.isNotEmpty()) { "Rule decision choices must not be empty" }
            require(optionIds.distinct().size == optionIds.size) { "Rule decision choices must be unique" }
            require(optionIds.all(NamespacedId::isValid)) {
                "Rule decision choices must use namespaced IDs"
            }
            require(previewTileIdsByOptionId.keys.all { it in optionIds }) { "Rule decision previews must belong to a choice" }
            require(passOptionId == null || passOptionId in optionIds) { "Rule decision pass option must be one of the choices" }
        }
    }

    /**
     * 從指定牌集合選取限定數量的輸入。
     *
     * @property eligibleTileIds 可選取的牌張識別碼集合。
     * @property minCount 最少選取張數。
     * @property maxCount 最多選取張數。不可少於最少張數或超過可選牌張數。
     * @property groupByTileId 每張可選牌所屬的組別，例如花色。
     * - 空的時候沒有組別限制。
     * - 不是空的時候每張可選牌都要有組別，一次選取的牌必須全部同組。
     */
    data class TileSelection(
        val eligibleTileIds: Set<Uuid>,
        val minCount: Int,
        val maxCount: Int,
        val groupByTileId: Map<Uuid, String> = emptyMap(),
    ) : RuleDecisionInputSpec {
        init {
            require(minCount >= 0) { "Minimum tile selection count must not be negative" }
            require(maxCount >= minCount) { "Maximum tile selection count must not be less than minimum" }
            require(maxCount <= eligibleTileIds.size) { "Maximum tile selection count exceeds eligible tiles" }
            require(groupByTileId.isEmpty() || groupByTileId.keys == eligibleTileIds) {
                "Tile selection groups must cover exactly the eligible tiles"
            }
        }
    }
}
