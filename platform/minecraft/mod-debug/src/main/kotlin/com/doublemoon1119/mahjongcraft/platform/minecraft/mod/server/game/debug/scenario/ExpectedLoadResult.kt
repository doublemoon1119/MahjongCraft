package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.scenario

import com.doublemoon1119.mahjongcraft.platform.minecraft.server.game.debug.scenario.DebugGameScenarioLoadResult

/** [DebugGameScenarioLoader.loadExpecting] 的結果。 */
internal sealed interface ExpectedLoadResult {
    /**
     * 換上已被採用；之後的呈現與局首選擇的結果。
     *
     * @property result 與一般載入相同的結果。
     */
    data class Loaded(val result: DebugGameScenarioLoadResult) : ExpectedLoadResult

    /** 要換掉的那一場在換上前已結束，沒有寫入。 */
    data object Ended : ExpectedLoadResult

    /**
     * 沒有寫入。
     *
     * @property reason 原因。
     */
    data class Rejected(val reason: String) : ExpectedLoadResult
}
