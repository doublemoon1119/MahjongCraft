package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.scenario

import com.doublemoon1119.mahjongcraft.platform.minecraft.server.game.debug.scenario.DebugGameScenarioResult

/** 把載入的情境呈現到牌桌上。 */
fun interface DebugGameScenarioPresenter {
    /**
     * 同步提交重建 [result] 桌面的整批呈現。在換上情境的同一次場地寫入持有內呼叫，不掛起、不等呈現執行。
     *
     * - 場地目前的對局仍是 [result] 的場次與開局世代時，依序提交：移除已載入的呈現實體、清除牌區，再擺牌牆、擲骰與發牌或靜態桌況。
     * - 否則不提交，回傳 [DebugGameScenarioAdmission.Superseded]。
     *
     * @param result 已通過驗證、已採用的對局與呈現資料。
     * @return 提交的結果。
     */
    fun admit(result: DebugGameScenarioResult): DebugGameScenarioAdmission
}
