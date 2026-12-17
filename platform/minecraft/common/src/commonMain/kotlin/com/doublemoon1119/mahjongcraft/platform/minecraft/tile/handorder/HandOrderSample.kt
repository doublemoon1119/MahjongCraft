package com.doublemoon1119.mahjongcraft.platform.minecraft.tile.handorder

import kotlin.uuid.Uuid

/**
 * 本人入座時採用的手牌排列與它的來源，見 [HandOrderTimelines.sample]。
 *
 * @property order 採用的排列。
 * @property timelineMatchId 排列取自時間軸時，該時間軸的場次。取自快照時為 null。
 * @property timelineOpeningGeneration 排列取自時間軸時，該時間軸的開局世代。取自快照時為 null。
 * @property latestEffectiveAt 可採用的時間軸中最晚的生效時間。沒有項目時為 null。
 */
data class HandOrderSample(
    val order: PrivateHandOrder,
    val timelineMatchId: Uuid?,
    val timelineOpeningGeneration: Long?,
    val latestEffectiveAt: Long?,
) {
    /** 排列是否取自時間軸。 */
    val fromTimeline: Boolean get() = timelineMatchId != null
}
