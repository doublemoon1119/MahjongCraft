package com.doublemoon1119.mahjongcraft.flow.server.room.repository

import com.doublemoon1119.mahjongcraft.flow.common.room.model.internal.Room
import kotlin.uuid.Uuid

/**
 * 從同一份已發布權威狀態讀出的場地內容，供其他 repository 在鎖內一次判斷。
 *
 * @property room 場地目前的房間。沒有房間時為 null。
 * @property gameParticipantIds 場地目前對局的參與者。沒有對局時為 null。
 */
data class PublishedVenue(val room: Room?, val gameParticipantIds: List<Uuid>?) {
    /** 場地沒有房間也沒有對局。 */
    val isVacant: Boolean get() = room == null && gameParticipantIds == null

    /** 場地目前有對局。 */
    val hasGame: Boolean get() = gameParticipantIds != null

    /**
     * 玩家是否在房間成員或對局參與者中。
     *
     * @param playerId 玩家的 Uuid。
     * @return 在名冊中時為 true。
     */
    fun isParticipant(playerId: Uuid): Boolean = room?.playerIds?.contains(playerId) == true || gameParticipantIds?.contains(playerId) == true
}
