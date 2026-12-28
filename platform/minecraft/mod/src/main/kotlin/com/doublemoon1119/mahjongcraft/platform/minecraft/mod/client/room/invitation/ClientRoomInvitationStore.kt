package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.room.invitation

import com.doublemoon1119.mahjongcraft.flow.api.extension.v0.parseCanonicalUuidOrNull
import com.doublemoon1119.mahjongcraft.platform.minecraft.room.invitation.RoomInvitationObstacle
import com.doublemoon1119.mahjongcraft.platform.minecraft.room.invitation.RoomInvitationObstaclesDto
import kotlin.uuid.Uuid

/** 伺服器最近一次回覆的、房主目前不能邀請的玩家。只在用戶端主執行緒使用。 */
class ClientRoomInvitationStore {
    /** 最近一次回覆所屬的麻將桌。沒有回覆時為 null。 */
    private var tableId: Uuid? = null

    /** 最近一次回覆的玩家與原因。 */
    private var obstacles: Map<Uuid, RoomInvitationObstacle> = emptyMap()

    /** 伺服器處理完對每位玩家的邀請並回覆的次數。 */
    private val invitationReplies = mutableMapOf<Uuid, Int>()

    /**
     * 收下伺服器的回覆。桌子識別碼格式不對時略過整份，玩家識別碼格式不對時略過那一位。
     *
     * @param payload 伺服器的回覆。
     */
    fun receive(payload: RoomInvitationObstaclesDto) {
        tableId = parseCanonicalUuidOrNull(payload.tableId) ?: return
        obstacles = payload.obstacles.mapNotNull { (id, obstacle) -> parseCanonicalUuidOrNull(id)?.let { it to obstacle } }.toMap()
        payload.invitedPlayerId?.let(::parseCanonicalUuidOrNull)?.let { invitationReplies.merge(it, 1, Int::plus) }
    }

    /**
     * 指定桌子不能邀請的玩家。
     *
     * @param tableId 麻將桌。
     * @return 玩家與原因。還沒收到這張桌子的回覆時為 null。
     */
    fun obstaclesAt(tableId: Uuid): Map<Uuid, RoomInvitationObstacle>? = obstacles.takeIf { this.tableId == tableId }

    /**
     * 伺服器處理完對這位玩家的邀請並回覆的次數，用來分辨送出邀請之後的回覆與定期查詢的回覆。
     *
     * @param playerId 邀請的玩家。
     * @return 回覆次數。
     */
    fun invitationReplies(playerId: Uuid): Int = invitationReplies[playerId] ?: 0

    /** 清除回覆。開啟選擇畫面與離開伺服器時呼叫，避免顯示過時的狀態。 */
    fun clear() {
        tableId = null
        obstacles = emptyMap()
        invitationReplies.clear()
    }
}
