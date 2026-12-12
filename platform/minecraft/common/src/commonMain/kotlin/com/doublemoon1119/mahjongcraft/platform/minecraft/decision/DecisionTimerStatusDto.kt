package com.doublemoon1119.mahjongcraft.platform.minecraft.decision

import kotlinx.serialization.Serializable
import kotlin.time.Duration

/**
 * 一次權威決策計時同步的剩餘時間。
 *
 * @property phase 目前決策階段。
 * @property baseRemaining 尚未使用的基本思考時間。
 * @property reserveRemaining 尚未使用的保留思考時間。
 * @property pace 送出之後每一秒實際時間，倒數前進幾秒。0 代表倒數暫停（例如世界暫停），停在送來的剩餘時間。
 * @property prompt 目前有效的決策提示。
 * @throws IllegalArgumentException [pace] 為負數或不是有限數時拋出；解碼這樣的內容同樣失敗，不會套用到倒數或提示。
 */
@Serializable
data class DecisionTimerStatusDto(
    val phase: PlayerDecisionPhaseDto,
    val baseRemaining: Duration,
    val reserveRemaining: Duration,
    val pace: Double,
    val prompt: PlayerDecisionPromptDto?,
) {
    init {
        require(pace.isFinite() && pace >= 0.0) { "The countdown pace must be finite and not negative: $pace" }
    }
}
