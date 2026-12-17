package com.doublemoon1119.mahjongcraft.logic.table

/** 只決定下一局莊家去留的強制結束宣告：參數 [ForcedRoundEndParameters.DEALER]，連莊次數由換局政策計算。 */
data object DealerForcedRoundEndDeclaration : ForcedRoundEndDeclaration {
    override val parameters: List<ForcedRoundEndParameter> = listOf(ForcedRoundEndParameters.DEALER)

    override fun resolve(tableState: TableState, values: Map<String, ForcedRoundEndValue>): ForcedRoundEndResolution = ForcedRoundEndResolution.Accepted(ForcedRoundEndParameters.dealerDirective(values), nextComboCount = null)
}
