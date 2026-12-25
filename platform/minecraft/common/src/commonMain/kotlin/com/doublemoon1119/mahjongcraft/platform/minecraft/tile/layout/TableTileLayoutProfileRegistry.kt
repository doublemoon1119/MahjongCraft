package com.doublemoon1119.mahjongcraft.platform.minecraft.tile.layout

import com.doublemoon1119.mahjongcraft.platform.minecraft.api.registration.v0.TableTileLayoutProfileRegistrar
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.tile.v0.TableTileLayoutProfile
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.tile.v0.TableTileLayoutProfileDefinition
import com.doublemoon1119.mahjongcraft.platform.minecraft.compatibility.RemoveIn
/** 依規則模組識別碼查詢桌面牌位配置。擴充只透過 [TableTileLayoutProfileRegistrar] 登記。 */
interface TableTileLayoutProfileRegistry : TableTileLayoutProfileRegistrar {
    /**
     * 取得指定規則的桌面牌位配置。
     *
     * @param ruleModuleId 規則模組識別碼。
     * @return 已登記的配置。未登記時為 [TableTileLayoutProfile.STANDARD]。
     */
    fun profileFor(ruleModuleId: String): TableTileLayoutProfile

    /**
     * 取得指定規則一位玩家最多移出手牌的牌數，見 [TableTileLayoutProfileDefinition.setAsideTileLimit]。
     *
     * @param ruleModuleId 規則模組識別碼。
     * @return 已登記的上限。未登記時為 `0`。
     */
    fun setAsideTileLimitFor(ruleModuleId: String): Int

    /**
     * 取得指定規則正在交給其他玩家的牌所在的玩家牌區，見 [TableTileLayoutProfileDefinition.passingAreaIds]。
     *
     * @param ruleModuleId 規則模組識別碼。
     * @return 已登記的牌區識別碼。未登記時為空集合。
     */
    fun passingAreaIdsFor(ruleModuleId: String): Set<String>

    /**
     * 找出散放的牌河要放進桌子中央才有位置的已登記配置。這樣的配置已棄用，0.5.0 起在登記時拒絕。
     *
     * @return 規則模組識別碼對應到供記錄檔說明的原因。
     */
    @RemoveIn("0.5.0", "Remove the warning; registration rejects such profiles.")
    fun centreDiscardReasons(): Map<String, String>

    /** 凍結 registry，禁止後續登記。 */
    fun freeze()
}
