package com.doublemoon1119.mahjongcraft.flow.common.game.model

import kotlin.time.Duration

/**
 * 暫停時保存的一次決策的剩餘基本思考時間。只有之後同一個決策（[decision] 相同）才接續它。
 *
 * @property decision 暫停時玩家正在做的決策。
 * @property base 尚未使用的基本思考時間，有限且不為負。
 */
data class InterruptedDecisionBase(
    val decision: PlayerDecisionIdentity,
    val base: Duration,
) {
    init {
        require(base.isFinite() && !base.isNegative()) { "Interrupted base time must be finite and not negative" }
    }
}
