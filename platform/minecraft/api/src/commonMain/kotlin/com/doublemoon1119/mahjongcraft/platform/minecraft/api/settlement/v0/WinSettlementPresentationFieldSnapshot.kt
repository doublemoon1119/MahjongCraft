package com.doublemoon1119.mahjongcraft.platform.minecraft.api.settlement.v0

/**
 * 提供給欄位 provider 的規則中立、已序列化快照。
 *
 * @property outcomeId 結算結果 ID。
 * @property isTsumo 是否為自摸。
 * @property winActionLabelKey 這次和牌動作（自摸或榮和）在本規則的名稱 translation key，例如台灣麻將的榮和是「胡牌」。
 * @property winnerId 贏家 ID。
 * @property winnerDisplayName 贏家顯示名稱。
 * @property winnerIsAi 贏家是否為 AI。
 * @property responsiblePlayerId 負責支付者 ID。
 * @property responsiblePlayerDisplayName 負責支付者顯示名稱。
 * @property responsiblePlayerIsAi 負責支付者是否為 AI。
 * @property totalScore 總分。
 * @property tileAssetKeys 手牌 asset key。
 * @property tileGroups 手牌與各組副露。蓋著的牌只帶牌背。
 * @property winningTileAssetKey 和牌張 asset key。
 * @property extensionFields 第三方欄位。
 * @property initialFadeTicks 初始淡入時間。
 * @property entryStaggerTicks 條目間隔。
 * @property scoreRevealTicks 分數揭曉時間。
 * @property scoreRevealDelayTicks 分數揭曉延遲。
 * @property winnerPosition 這位贏家在同一次結算中的順序，從 1 開始。
 * @property winnerCount 同一次結算依序列出的贏家人數，例如一炮多響，或本局結束時一起列出的每次和牌。
 */
data class WinSettlementPresentationFieldSnapshot(
    val outcomeId: String,
    val isTsumo: Boolean,
    val winActionLabelKey: String,
    val winnerId: String,
    val winnerDisplayName: String,
    val winnerIsAi: Boolean,
    val responsiblePlayerId: String?,
    val responsiblePlayerDisplayName: String?,
    val responsiblePlayerIsAi: Boolean?,
    val totalScore: Int,
    val tileAssetKeys: List<String>,
    val tileGroups: List<List<PresentationTile>>,
    val winningTileAssetKey: String?,
    val extensionFields: List<ExtensionPresentationField> = emptyList(),
    val initialFadeTicks: Int = 16,
    val entryStaggerTicks: Int = 8,
    val scoreRevealTicks: Int = 18,
    val scoreRevealDelayTicks: Int = 0,
    val winnerPosition: Int = 1,
    val winnerCount: Int = 1,
) {
    /**
     * 依完整 ID 取得強型別 extension 欄位。重複 ID 由建構端拒絕。
     *
     * @param id 欄位的完整識別碼。
     * @return 對應欄位值。未提供時為 `null`。
     */
    fun extensionField(id: PresentationFieldId): PresentationValue? = extensionFields.firstOrNull { it.id == id }?.value

    init {
        require(extensionFields.map(ExtensionPresentationField::id).distinct().size == extensionFields.size)
        require(winnerPosition in 1..winnerCount)
    }
}
