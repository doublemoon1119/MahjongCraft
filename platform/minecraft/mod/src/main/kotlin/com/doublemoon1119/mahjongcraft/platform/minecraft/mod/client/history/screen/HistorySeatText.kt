package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.history.screen

import com.doublemoon1119.mahjongcraft.format.protocol.message.HistoryParticipantSummaryDto
import com.doublemoon1119.mahjongcraft.format.protocol.message.HistoryReplayIdentityDto
import com.doublemoon1119.mahjongcraft.platform.minecraft.history.MinecraftHistoryScreenKeys
import net.minecraft.network.chat.Component

/**
 * 依初始座位找出目前牌譜摘要裡的參與者。以玩家識別碼對應，不使用重排後的座位。
 *
 * @param identity 初始玩家身分。
 * @param seat 初始座位。
 * @return 對應的參與者。沒有時為 null。
 */
internal fun HistoryBrowseSession.participantAt(identity: HistoryReplayIdentityDto, seat: Int): HistoryParticipantSummaryDto? {
    val id = identity.players.firstOrNull { it.initialSeatIndex == seat }?.playerId ?: return null
    return controller.state.value.summary?.detail?.summary?.participants?.firstOrNull { it.playerId.equals(id, ignoreCase = true) }
}

/**
 * 初始座位上玩家的名稱。
 *
 * @param identity 初始玩家身分。
 * @param seat 初始座位。
 * @return 玩家名稱。摘要裡沒有這位玩家時為從 1 開始的座位名稱。
 */
internal fun HistoryBrowseSession.seatName(identity: HistoryReplayIdentityDto, seat: Int): Component {
    val summary = controller.state.value.summary?.detail?.summary
    return participantAt(identity, seat)?.let { participants.name(it, summary?.participants.orEmpty(), summary?.matchId) }
        ?: Component.translatable(MinecraftHistoryScreenKeys.ROUND_SEAT, seat + 1)
}
