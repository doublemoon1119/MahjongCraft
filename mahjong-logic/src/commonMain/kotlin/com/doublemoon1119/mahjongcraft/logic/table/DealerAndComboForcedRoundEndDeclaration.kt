package com.doublemoon1119.mahjongcraft.logic.table

/**
 * 決定下一局莊家去留與連莊次數的強制結束宣告：參數 [ForcedRoundEndParameters.DEALER] 與 [ForcedRoundEndParameters.COMBO]。
 * 沒寫連莊次數時由換局政策計算。
 */
data object DealerAndComboForcedRoundEndDeclaration : ForcedRoundEndDeclaration {
    override val parameters: List<ForcedRoundEndParameter> = listOf(ForcedRoundEndParameters.DEALER, ForcedRoundEndParameters.COMBO)

    override fun resolve(tableState: TableState, values: Map<String, ForcedRoundEndValue>): ForcedRoundEndResolution = ForcedRoundEndResolution.Accepted(ForcedRoundEndParameters.dealerDirective(values), ForcedRoundEndParameters.comboCount(values))
}
