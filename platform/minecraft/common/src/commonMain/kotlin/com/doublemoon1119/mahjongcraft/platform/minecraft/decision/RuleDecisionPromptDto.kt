package com.doublemoon1119.mahjongcraft.platform.minecraft.decision

import kotlinx.serialization.Serializable

/**
 * 規則選擇輸入供呈現層顯示的受控網路表示。
 *
 * [stepId] 是規則選擇步驟的完整 namespaced ID。規則為它登記顯示名稱時，操作面板以這個名稱說明玩家正在做什麼選擇。
 */
@Serializable
sealed interface RuleDecisionPromptDto {
    /** 規則選擇步驟的完整 namespaced ID。 */
    val stepId: String

    /**
     * 只需要確認的選擇步驟。
     *
     * @property stepId 規則選擇步驟 ID。
     */
    @Serializable
    data class Confirmation(override val stepId: String) : RuleDecisionPromptDto

    /**
     * 從穩定 option ID 清單中選擇一項的選擇步驟。
     *
     * @property stepId 規則選擇步驟 ID。
     * @property optionIds 可選的選項 ID。
     * @property previewTileAssetKeysByOptionId 各選項卡片展示的牌面資產，已依接收玩家的讀取權裁切。沒有列出的選項不展示牌。
     * @property passOptionId 以一般跳過按鈕呈現、不佔卡片位置的選項。沒有時為 null。
     */
    @Serializable
    data class SingleChoice(
        override val stepId: String,
        val optionIds: List<String>,
        val previewTileAssetKeysByOptionId: Map<String, List<String>>,
        val passOptionId: String?,
    ) : RuleDecisionPromptDto

    /**
     * 使用實體手牌選擇指定數量牌張的選擇步驟。
     *
     * @property stepId 規則選擇步驟 ID。
     * @property eligibleTileIds 可選的實體手牌 ID。
     * @property eligibleTileAssetKeys 與 [eligibleTileIds] 相同順序、只公開給本人的牌面資產。
     * @property minCount 最少選牌數量。
     * @property maxCount 最多選牌數量。
     * @property groupByTileId 每張可選牌所屬的組別，例如花色。空的時候沒有組別限制；不是空的時候一次選取的牌必須全部同組。
     */
    @Serializable
    data class TileSelection(
        override val stepId: String,
        val eligibleTileIds: List<String>,
        val eligibleTileAssetKeys: List<String>,
        val minCount: Int,
        val maxCount: Int,
        val groupByTileId: Map<String, String>,
    ) : RuleDecisionPromptDto
}
