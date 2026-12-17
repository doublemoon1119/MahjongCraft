package com.doublemoon1119.mahjongcraft.example.ai

import com.doublemoon1119.mahjongcraft.ai.api.expectation.v0.ExpectationParameters
import com.doublemoon1119.mahjongcraft.ai.api.expectation.v0.FutureRiskTiles
import com.doublemoon1119.mahjongcraft.ai.api.expectation.v0.InformationLevel
import com.doublemoon1119.mahjongcraft.ai.api.extension.v0.AiStrategyServices
import com.doublemoon1119.mahjongcraft.ai.api.extension.v0.MahjongAiStrategy
import com.doublemoon1119.mahjongcraft.ai.expectation.ExpectedValueAiStrategy

/**
 * 範例用的謹慎 AI：沿用內建的期望值策略，只調整資訊範圍與估計參數，比內建高級更重視防守。
 *
 * - 以內建高級的資訊範圍為基礎，另外計入繼續進攻時後續捨牌的放銃風險。
 * - 後續風險假設之後依序打出最安全的牌，宣告後不能換牌的手牌風險加倍。
 * - 聽牌可能性達三成的對手就視為高威脅。
 *
 * 規則模組、對手模型與擴充動作都由平台提供的 [AiStrategyServices] 取得，所以適用於任何規則。
 */
object ExampleCautiousAiStrategy {
    /** 謹慎 AI 使用的資訊範圍。 */
    val LEVEL: InformationLevel = InformationLevel.ADVANCED.copy(considersFutureRisk = true)

    /** 謹慎 AI 使用的估計參數。 */
    val PARAMETERS: ExpectationParameters = ExpectationParameters(
        highThreatReadyProbability = 0.3,
        futureRiskTiles = FutureRiskTiles.SAFEST,
        lockedFutureRiskFactor = 2.0,
    )

    /**
     * 建立謹慎 AI。
     *
     * @param services 平台提供給策略的執行期服務。
     * @return 使用 [LEVEL] 與 [PARAMETERS] 的期望值策略。
     */
    fun create(services: AiStrategyServices): MahjongAiStrategy = ExpectedValueAiStrategy(level = LEVEL, services = services, parameters = PARAMETERS)
}
