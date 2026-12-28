package com.doublemoon1119.mahjongcraft.platform.minecraft.room.invitation

import kotlin.uuid.Uuid

/**
 * 記錄哪些玩家不接收房間邀請。
 *
 * 只存在記憶體，用戶端每次加入世界都會送出目前的設定，離線時清除。還沒收到設定的玩家視為接收。只在伺服器主執行緒使用。
 */
class RoomInvitationPreferences {
    /** 不接收邀請的玩家。 */
    private val declining = mutableSetOf<Uuid>()

    /**
     * 玩家是否接收邀請。
     *
     * @param playerId 玩家識別碼。
     * @return 接收時為 true。
     */
    fun accepts(playerId: Uuid): Boolean = playerId !in declining

    /**
     * 更新玩家的設定。
     *
     * @param playerId 玩家識別碼。
     * @param accepts 是否接收邀請。
     */
    fun set(playerId: Uuid, accepts: Boolean) {
        if (accepts) declining -= playerId else declining += playerId
    }

    /**
     * 玩家離線時清除設定，下一次連線送出設定之前視為接收。
     *
     * @param playerId 離線的玩家。
     */
    fun forget(playerId: Uuid) {
        declining -= playerId
    }
}
