package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.scenario

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.state.PresentationBatchResult

/** [DebugGameScenarioPresenter.admit] 的結果。 */
sealed interface DebugGameScenarioAdmission {
    /** 場地目前的對局已不是這次載入的場次與開局，沒有提交任何呈現。 */
    data object Superseded : DebugGameScenarioAdmission

    /**
     * 整批呈現已提交。
     *
     * @property result 等這一批的結果，見 [com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.state.PresentationBatch.await]。
     */
    class Admitted(val result: suspend () -> PresentationBatchResult) : DebugGameScenarioAdmission
}
