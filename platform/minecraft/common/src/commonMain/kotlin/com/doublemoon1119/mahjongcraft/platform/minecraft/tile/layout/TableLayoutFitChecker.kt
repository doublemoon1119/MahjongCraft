package com.doublemoon1119.mahjongcraft.platform.minecraft.tile.layout

import com.doublemoon1119.mahjongcraft.logic.config.MahjongRuleConfig
import com.doublemoon1119.mahjongcraft.logic.registry.MahjongModuleRegistry
import com.doublemoon1119.mahjongcraft.platform.minecraft.compatibility.RemoveIn

/**
 * 開局前確認依房間選項排出的牌桌放得下所有的牌，見 [MahjongTileTableLayout.tableFitProblem]。
 *
 * 房間畫面用它決定開始按鈕能不能按，伺服器開局時再用它確認一次。
 *
 * @property moduleRegistry 依房間選項建立規則模組。
 * @property tileLayoutProfiles 規則的桌面牌位配置。
 */
class TableLayoutFitChecker(
    private val moduleRegistry: MahjongModuleRegistry,
    private val tileLayoutProfiles: TableTileLayoutProfileRegistry,
) {
    /**
     * 找出這個房間選項與人數排不下牌桌的原因。
     *
     * @param ruleConfig 房間選項。
     * @param playerCount 開局的人數。
     * @return 擺不下的原因，供記錄檔診斷。擺得下，或這個規則沒有安裝而交給其他開局檢查處理時為 null。
     */
    fun problem(ruleConfig: MahjongRuleConfig, playerCount: Int): String? {
        val module = try {
            moduleRegistry.getModule(ruleConfig)
        } catch (_: IllegalStateException) {
            return null
        }
        return MahjongTileTableLayout.tableFitProblem(module, playerCount, tileLayoutProfiles.profileFor(module.id))
    }

    /**
     * 找出這個房間選項讓散放的牌河放進桌子中央的原因，見 [MahjongTileTableLayout.centreDiscardReason]。
     *
     * 只看沒有牌牆布局的玩法：中央那一排公開牌只有房間選項確定後才知道有幾張。只看配置就知道的情況啟動時已由
     * [TableTileLayoutProfileRegistry.centreDiscardReasons] 列出，這裡不重複。
     *
     * @param ruleConfig 房間選項。
     * @param playerCount 開局的人數。
     * @return 供記錄檔說明的原因。避得開桌子中央、啟動時已列出、有牌牆布局或這個規則沒有安裝時為 null。
     */
    @RemoveIn("0.5.0", "Remove the warning; such a match does not start anymore.")
    fun centreDiscardReason(ruleConfig: MahjongRuleConfig, playerCount: Int): String? {
        val module = try {
            moduleRegistry.getModule(ruleConfig)
        } catch (_: IllegalStateException) {
            return null
        }
        if (MahjongTileTableLayout.wallSideStacks(module, playerCount) != null) return null
        val profile = tileLayoutProfiles.profileFor(module.id)
        if (MahjongTileTableLayout.centreDiscardReason(profile) != null) return null
        return MahjongTileTableLayout.centreDiscardReason(profile, module.maxFaceUpWallTileCount())
    }
}
