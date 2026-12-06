package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.scenario

import com.doublemoon1119.mahjongcraft.platform.minecraft.server.game.debug.scenario.DebugGameScenarioResult

/** 把載入的情境呈現到牌桌上。呼叫端須切換至伺服器主執行緒。 */
fun interface DebugGameScenarioPresenter {
    /**
     * 呈現 [result]。
     *
     * - 場地目前的對局仍是 [result] 的場次與開局世代時清除既有呈現並發布。
     * - 否則不碰桌面，回傳 [DebugGameScenarioSynchronization.SUPERSEDED]。
     *
     * @param result 已通過驗證的對局與呈現資料。
     * @return 是否已發布。
     */
    fun synchronize(result: DebugGameScenarioResult): DebugGameScenarioSynchronization
}
