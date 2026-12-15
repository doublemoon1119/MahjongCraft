package com.doublemoon1119.mahjongcraft.flow.common.game.model.platform

import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.logic.MahjongCraftPlatformApi
import com.doublemoon1119.mahjongcraft.logic.base.NamespacedId
import com.doublemoon1119.mahjongcraft.logic.module.internal.requireValidAutomaticControlIds
import kotlin.uuid.Uuid
/**
 * 可公開給單一玩家的本局自動操作權威狀態。
 *
 * @property gameId 所屬對局識別碼。
 * @property matchId 所屬的場次。同一個場地換場之後不同，revision 只在同一場內比較。
 * @property ruleModuleId 所屬對局採用的規則模組 ID，供呈現端選擇規則用語。
 * @property revision 建立快照時的 [Game.automaticControlRevision]。
 * @property supportedControlIds 當前規則允許玩家啟用的完整控制 ID。
 * @property enabledControlIds 該玩家目前已啟用的控制 ID。
 */
@MahjongCraftPlatformApi
data class PlayerAutomaticControlSnapshot(
    val gameId: Uuid,
    val matchId: Uuid,
    val ruleModuleId: String,
    val revision: Long,
    val supportedControlIds: Set<String>,
    val enabledControlIds: Set<String>,
) {
    init {
        NamespacedId.requireValid(ruleModuleId) { "Rule module ID must be namespaced: $ruleModuleId" }
        require(revision >= 0L) { "Automatic control revision must not be negative" }
        requireValidAutomaticControlIds(supportedControlIds)
        requireValidAutomaticControlIds(enabledControlIds)
        require(enabledControlIds.all { it in supportedControlIds }) {
            "Enabled automatic controls must be supported by the current rule"
        }
    }
}
