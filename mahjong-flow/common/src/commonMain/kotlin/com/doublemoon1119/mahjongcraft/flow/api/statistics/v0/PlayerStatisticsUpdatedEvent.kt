package com.doublemoon1119.mahjongcraft.flow.api.statistics.v0

import com.doublemoon1119.mahjongcraft.flow.api.event.v0.MatchEndedEvent
import com.doublemoon1119.mahjongcraft.logic.MahjongCraftPlatformApi
import kotlin.jvm.JvmSynthetic
import kotlin.uuid.Uuid

/**
 * 一位玩家的對局數據加入了打完的對局。每位真人玩家各通知一次，AI 沒有對局數據。
 *
 * 通知在對局數據寫入之後才送出，與同一場的 [MatchEndedEvent] 沒有固定的先後。
 *
 * @property totals 更新後的累計。連續打完多場時可能已經包含之後的對局。
 * @property matchId 這次加入的場次 UUID。由牌譜補算過去的對局時，全部加入後才通知一次，此時為 `null`。
 */
class PlayerStatisticsUpdatedEvent private constructor(
    val totals: PlayerStatisticsTotals,
    val matchId: Uuid?,
) {
    /** MahjongCraft 內部建立事件的入口。 */
    @MahjongCraftPlatformApi
    companion object {
        /**
         * 建立對局數據更新事件。
         *
         * @param totals 更新後的累計。
         * @param matchId 這次加入的場次 UUID。補算過去的對局時為 `null`。
         * @return 建立的事件。
         */
        @JvmSynthetic
        fun create(totals: PlayerStatisticsTotals, matchId: Uuid?): PlayerStatisticsUpdatedEvent = PlayerStatisticsUpdatedEvent(totals, matchId)
    }
}
