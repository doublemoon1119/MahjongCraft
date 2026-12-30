package com.doublemoon1119.mahjongcraft.flow.common.game.statistics.platform

import com.doublemoon1119.mahjongcraft.logic.MahjongCraftPlatformApi

/** 回報統計項目的判斷失敗。失敗已隔離，那一次不列入該項目。 */
@MahjongCraftPlatformApi
fun interface PlayerStatisticsItemFailureReporter {
    /**
     * 回報一次判斷失敗。
     *
     * @param ruleModuleId 對局的規則模組 ID。
     * @param itemId 失敗的項目 ID。
     * @param cause 失敗原因。
     */
    fun itemFailed(ruleModuleId: String, itemId: String, cause: Throwable)

    /** [NONE] 所在的伴生物件。 */
    @MahjongCraftPlatformApi
    companion object {
        /** 不記錄失敗的回報器。 */
        val NONE: PlayerStatisticsItemFailureReporter = PlayerStatisticsItemFailureReporter { _, _, _ -> }
    }
}
