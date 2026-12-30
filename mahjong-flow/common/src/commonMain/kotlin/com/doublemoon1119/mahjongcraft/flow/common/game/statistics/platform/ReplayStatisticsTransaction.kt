package com.doublemoon1119.mahjongcraft.flow.common.game.statistics.platform

import com.doublemoon1119.mahjongcraft.flow.common.game.history.replay.HistoryReplayFact
import com.doublemoon1119.mahjongcraft.flow.common.game.history.replay.HistoryRoundState
import com.doublemoon1119.mahjongcraft.logic.MahjongCraftPlatformApi

/**
 * 牌譜中的一筆交易，以及計算玩家統計需要的交易前桌況。
 *
 * @property roundNumber 牌譜保存的局序號，從 1 開始。
 * @property facts 這筆交易的事實。
 * @property discardCountsBySeat 交易前每個座位這一局打出的牌數，包含已被取走的牌。
 * @property awaitsReaction 交易前是否正在等待玩家回應打出的牌或加槓。
 * @property awaitsRobbing 等待的是否為搶槓。
 * @property stateAfterWin 交易後的桌況，提供贏家的手牌與副露。這筆交易沒有和牌結算時為 null。
 */
@MahjongCraftPlatformApi
class ReplayStatisticsTransaction(
    val roundNumber: Int,
    val facts: List<HistoryReplayFact>,
    val discardCountsBySeat: Map<Int, Int>,
    val awaitsReaction: Boolean,
    val awaitsRobbing: Boolean,
    val stateAfterWin: HistoryRoundState?,
)
