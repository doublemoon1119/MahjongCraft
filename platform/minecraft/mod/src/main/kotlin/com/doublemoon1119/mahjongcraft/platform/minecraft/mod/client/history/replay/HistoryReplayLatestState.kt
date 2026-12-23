package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.history.replay

import com.doublemoon1119.mahjongcraft.format.protocol.message.HistoryRoundStateDto
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.history.HistoryBrowseReplayState

/**
 * 這一局最近一次取得的牌面。
 *
 * 換步後新的牌面可能還沒載入。同一局的玩家與座位風不變，只需要玩家資料的控制項在這段時間沿用上一步的牌面。
 */
internal class HistoryReplayLatestState {
    /** 最近一次取得牌面的局序號。還沒有時為 null。 */
    private var roundNumber: Int? = null

    /** 最近一次取得的牌面。 */
    private var latest: HistoryRoundStateDto? = null

    /**
     * 記下目前回放的牌面。
     *
     * @param replay 目前回放。不在回放時為 null。
     * @return 目前這一步的牌面。還沒載入時為同一局最近一次的牌面，這一局還沒有任何牌面時為 null。
     */
    fun update(replay: HistoryBrowseReplayState?): HistoryRoundStateDto? {
        if (replay?.roundNumber != roundNumber) latest = null
        roundNumber = replay?.roundNumber
        replay?.state?.let { latest = it }
        return latest
    }
}
