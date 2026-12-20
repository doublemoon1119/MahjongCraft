package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.opening

/**
 * 開局各段擺放最早的世界 tick：開局、牌牆、發牌依序分在不同 tick 擺放，同一個 tick 的工作量不會集中在開局那一刻。
 *
 * - 牌牆最早在開局送出的下一個 tick 擺放。
 * - 發牌最早在牌牆開始或清完的下一個 tick 擺放。
 * - 各段動畫的開始時間以牌牆開始的時間為準，晚擺放不改變已排定的動畫。
 */
internal object OpeningPresentationTicks {
    /**
     * 牌牆最早可以擺放的世界 tick。
     *
     * @param publishedTick 開局送出時的世界 tick。
     * @return 世界 tick。
     */
    fun earliestWallTick(publishedTick: Long): Long = publishedTick + 1

    /**
     * 發牌最早可以擺放的世界 tick。
     *
     * @param wall 牌牆結果。
     * @return 世界 tick；牌牆失敗時為 null，不等待。
     */
    fun earliestDealTick(wall: WallOutcome): Long? = when (wall) {
        is WallOutcome.Started -> wall.time + 1
        is WallOutcome.NoWall -> wall.time + 1
        is WallOutcome.Failed -> null
    }
}
