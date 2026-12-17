package com.doublemoon1119.mahjongcraft.ai.expectation

import com.doublemoon1119.mahjongcraft.ai.api.expectation.v0.ExpectationParameters
import com.doublemoon1119.mahjongcraft.logic.table.TableStateSnapshot
import kotlin.math.pow

/**
 * 本局剩餘的和牌機會。
 *
 * 一輪指自己摸一張牌，以及在下一次摸牌前其他仍在局中的玩家各打出一張牌。
 *
 * @property ownDraws 估計時使用的剩餘輪數，也就是自己剩餘的摸牌次數，最多為 [MAX_ESTIMATED_DRAWS]。
 * @property ronChancesPerCycle 每一輪中，對手捨牌折算成與自己摸牌同等的和牌機會數。
 * @property continuationRate 每一輪結束時，本局沒有因其他玩家和牌而結束的機率。
 */
internal data class DrawOutlook(
    val ownDraws: Int,
    val ronChancesPerCycle: Double,
    val continuationRate: Double,
) {
    /** [DrawOutlook] 的建立方式與估計上限。 */
    companion object {
        /**
         * 估計和牌前景與後續風險時，最多往後推算的輪數。超過的輪數視為沒有和牌機會，也不計後續風險。
         *
         * 用來限制大型牌山下每次判斷的計算量。內建規則的正常對局每人遠少於此輪數。
         * 四人桌使用預設參數時，64 輪內本局沒有因對手和牌而結束的機率約 0.29%，對手越少此值越大。
         */
        const val MAX_ESTIMATED_DRAWS: Int = 64

        /**
         * 以牌山快照扣除王牌後的張數，平均分給仍在局中的玩家，最多 [MAX_ESTIMATED_DRAWS] 輪。
         *
         * @param snapshot 用來估算剩餘牌山與仍在局中玩家的桌況快照。
         * @param parameters 對手捨牌折算率與每輪結束率等估計參數。
         * @return 本局剩餘摸牌與榮和機會的估計。
         */
        fun from(snapshot: TableStateSnapshot, parameters: ExpectationParameters): DrawOutlook {
            val activePlayers = (snapshot.players.size - snapshot.finishedPlayerIds.size).coerceAtLeast(1)
            val liveWall = (snapshot.tileWall.tiles.size - snapshot.config.reservedTileCount).coerceAtLeast(0)
            return DrawOutlook(
                ownDraws = minOf(liveWall / activePlayers, MAX_ESTIMATED_DRAWS),
                ronChancesPerCycle = (activePlayers - 1) * parameters.opponentDiscardDiscount,
                continuationRate = (1 - parameters.roundEndRatePerOpponent).pow(activePlayers - 1),
            )
        }
    }
}
