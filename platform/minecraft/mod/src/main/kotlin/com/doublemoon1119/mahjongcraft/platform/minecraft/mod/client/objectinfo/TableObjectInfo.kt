package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.objectinfo

import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.v0.RoundInfoLine

/** 準星指到牌桌時可以顯示的公開桌況。 */
sealed interface TableObjectInfo {
    /**
     * 等待開局的房間。
     *
     * @property ruleModuleId 房間規則的模組 ID。
     * @property playerCount 目前人數。
     * @property maximumPlayerCount 人數上限。
     */
    data class Waiting(
        val ruleModuleId: String,
        val playerCount: Int,
        val maximumPlayerCount: Int,
    ) : TableObjectInfo

    /**
     * 進行中的對局。
     *
     * @property ruleModuleId 對局規則的模組 ID。用戶端還沒收到這場對局時為 `null`。
     * @property playerCount 對局人數。還沒收到玩家資訊時為 0。
     * @property roundLines 桌面中央目前顯示的局況行。局況隱藏時為空。
     * @property offlinePaused 是否因為真人都離線而暫停。
     */
    data class Playing(
        val ruleModuleId: String?,
        val playerCount: Int,
        val roundLines: List<RoundInfoLine>,
        val offlinePaused: Boolean,
    ) : TableObjectInfo
}
