package com.doublemoon1119.mahjongcraft.platform.minecraft.api.event.v0

/**
 * MahjongCraft 對外公開的遊戲事件訂閱入口。
 *
 * - 開發環境中使用 debug 指令排除的場次不再發送後續通知。訂閱者可能收到對局開始，卻收不到該場之後的結算與對局結束，
 *   因此不得假設每個開始通知必然配對結束通知。
 * - 只通知有效伺服器事件 session 內提交的事實。啟動前已完成的清理不補發。
 */
object MahjongCraftEvents {
    /** 一筆交易中成立的規則結果訂閱點。不是額外的和牌計數通知。 */
    @JvmField
    val RULE_RESULTS_RESOLVED: MahjongCraftEvent<RuleResultsResolvedListener> = MahjongCraftEvent.create()

    /** 一筆交易中成立的動作事件訂閱點。 */
    @JvmField
    val ACTIONS_PERFORMED: MahjongCraftEvent<ActionsPerformedListener> = MahjongCraftEvent.create()

    /** 一局正式完成事件訂閱點。 */
    @JvmField
    val ROUND_COMPLETED: MahjongCraftEvent<RoundCompletedListener> = MahjongCraftEvent.create()

    /** 一筆交易內所有公開事件交付完成後的批次訂閱點。 */
    @JvmField
    val EVENT_BATCH_COMMITTED: MahjongCraftEvent<EventBatchCommittedListener> = MahjongCraftEvent.create()

    /** 對局開始事件訂閱點。 */
    @JvmField
    val MATCH_STARTED: MahjongCraftEvent<MatchStartedListener> = MahjongCraftEvent.create()

    /** 一局結算事件訂閱點。 */
    @JvmField
    val ROUND_SETTLED: MahjongCraftEvent<RoundSettledListener> = MahjongCraftEvent.create()

    /**
     * 對局結束事件訂閱點。包含正常完成與中途終止。
     *
     * Minecraft 清理造成的中途終止原因見 [MinecraftMatchAbortReasonIds]。分數為移除前的當下分數，不重新結算。
     */
    @JvmField
    val MATCH_ENDED: MahjongCraftEvent<MatchEndedListener> = MahjongCraftEvent.create()

    /**
     * 玩家的對局數據更新事件訂閱點。
     *
     * 在打完的對局寫入對局數據之後通知，不屬於交易批次，與 [MATCH_ENDED] 沒有固定的先後。伺服器停止記錄對局數據時不通知。
     */
    @JvmField
    val PLAYER_STATISTICS_UPDATED: MahjongCraftEvent<PlayerStatisticsUpdatedListener> = MahjongCraftEvent.create()
}
