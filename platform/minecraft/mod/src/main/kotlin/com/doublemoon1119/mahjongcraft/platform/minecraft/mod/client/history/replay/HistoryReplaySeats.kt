package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.history.replay

import com.doublemoon1119.mahjongcraft.format.protocol.message.HistoryRoundStateDto

/**
 * 初始座位在這一步玩家清單中的位置。牌面以初始座位記下莊家與輪到的玩家，玩家清單的順序可能不同。
 *
 * @receiver 牌面。
 * @param initialSeat 初始座位。
 * @return 玩家清單中的位置。沒有這一家時為 null。
 */
internal fun HistoryRoundStateDto.playerIndexOf(initialSeat: Int): Int? = players.indexOfFirst { it.initialSeatIndex == initialSeat }.takeIf { it >= 0 }

/** 莊家在玩家清單中的位置。沒有這一家時為 null。 */
internal val HistoryRoundStateDto.dealerIndex: Int? get() = playerIndexOf(dealerSeat)

/** 輪到的玩家在玩家清單中的位置。等待其他家反應或這一局已經有結果時為 null。 */
internal val HistoryRoundStateDto.turnIndex: Int?
    get() = playerIndexOf(currentPlayerSeat).takeUnless { hasPendingReaction || hasPendingRobbingReaction || outcome != null }
