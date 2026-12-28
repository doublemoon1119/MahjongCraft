package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.room.invitation

/**
 * 讓伺服器知道玩家是否接收房間邀請：加入世界後送出一次，之後設定改變時再送出。
 *
 * 每刻比對目前的設定與最後送出的值，設定從哪裡修改都會同步。
 *
 * @property accepts 讀取目前的設定。
 * @property send 把設定送往伺服器。
 */
internal class ClientRoomInvitationPreferenceSync(
    private val accepts: () -> Boolean,
    private val send: (Boolean) -> Unit,
) {
    /** 是否在世界中。 */
    private var joined = false

    /** 這次連線最後送出的值。還沒送出時為 null。 */
    private var sent: Boolean? = null

    /** 加入世界。 */
    fun begin() {
        joined = true
        sent = null
    }

    /** 離開世界。 */
    fun end() {
        joined = false
    }

    /** 每刻檢查一次，設定與最後送出的值不同時送出。 */
    fun tick() {
        if (!joined) return
        val current = accepts()
        if (current == sent) return
        sent = current
        send(current)
    }
}
