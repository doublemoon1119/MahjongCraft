package com.doublemoon1119.mahjongcraft.flow.server.game.orchestration

import kotlin.uuid.Uuid

/**
 * 對局自然結束、場地轉回房間之前的等待點，例如開發工具在場地還是這一場時記下它的狀態。
 *
 * - 在收斂待完成的回房流程時、呼叫回房用例之前等待；等待期間同一個協調器的其他待完成流程也在等。
 * - 等待結束後照常回房；等待拋出的例外照收斂流程原本的錯誤處理。
 */
fun interface ReturnToRoomHold {
    /**
     * 等到可以把場地轉回房間。
     *
     * @param venueId 場地。
     * @param matchId 即將結束的那一場。
     */
    suspend fun beforeReturn(venueId: Uuid, matchId: Uuid)

    /** 不等待的實作。 */
    companion object {
        /** 立即返回。 */
        val NONE: ReturnToRoomHold = ReturnToRoomHold { _, _ -> }
    }
}
