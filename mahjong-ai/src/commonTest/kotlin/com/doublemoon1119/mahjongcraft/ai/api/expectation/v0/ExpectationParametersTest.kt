package com.doublemoon1119.mahjongcraft.ai.api.expectation.v0

import kotlin.test.Test
import kotlin.test.assertFailsWith

/** 驗證期望值估計參數建立時的範圍檢查。 */
class ExpectationParametersTest {
    /** 內建參數與範圍兩端的值都可以建立。 */
    @Test
    fun `defaults and boundary values are accepted`() {
        ExpectationParameters.DEFAULT
        ExpectationParameters(
            opponentDiscardDiscount = 1.0,
            typicalWaitTiles = 0,
            typicalAdvanceTiles = 0,
            roundEndRatePerOpponent = 0.0,
            highThreatReadyProbability = 1.0,
            attackTurnsPerShanten = Int.MAX_VALUE,
            placementStepPoints = 0,
            abortiveDrawWinProbability = 0.0,
            lockedFutureRiskFactor = 0.0,
        )
        ExpectationParameters(lockedFutureRiskFactor = ExpectationParameters.MAX_LOCKED_FUTURE_RISK_FACTOR)
    }

    /** 會讓風險或機率計算反轉、超出意義的值都拒絕建立。 */
    @Test
    fun `values that would invert the estimates are rejected`() {
        listOf<() -> ExpectationParameters>(
            { ExpectationParameters(attackTurnsPerShanten = -1) },
            { ExpectationParameters(opponentDiscardDiscount = 1.5) },
            { ExpectationParameters(roundEndRatePerOpponent = -0.1) },
            { ExpectationParameters(highThreatReadyProbability = Double.NaN) },
            { ExpectationParameters(abortiveDrawWinProbability = 2.0) },
            { ExpectationParameters(typicalWaitTiles = -1) },
            { ExpectationParameters(typicalAdvanceTiles = -1) },
            { ExpectationParameters(placementStepPoints = -1) },
            { ExpectationParameters(lockedFutureRiskFactor = Double.POSITIVE_INFINITY) },
            { ExpectationParameters(lockedFutureRiskFactor = Double.MAX_VALUE) },
            { ExpectationParameters(lockedFutureRiskFactor = ExpectationParameters.MAX_LOCKED_FUTURE_RISK_FACTOR + 0.1) },
            { ExpectationParameters(lockedFutureRiskFactor = -1.0) },
        ).forEach { create -> assertFailsWith<IllegalArgumentException> { create() } }
    }
}
