package com.doublemoon1119.mahjongcraft.platform.minecraft.mousemode

import kotlin.uuid.Uuid

/**
 * 判斷本人的對局是不是在這次連線中開始的，用來決定何時自動進入滑鼠模式或提示按鍵。
 *
 * - 先看到自己在等待室，之後出現對局：對局剛開始。
 * - 已經看過一場，之後換成另一場：新的一場剛開始。
 * - 連線後第一次看到的就是進行中的對局：重新進入遊戲，不算開始。
 *
 * 每場最多算一次開始。
 */
class MouseModeMatchStart {
    /** 剛開始、還沒處理的場次。沒有時為 null。 */
    var pending: Uuid? = null
        private set

    /** 最近一次看到的場次。 */
    private var lastMatch: Uuid? = null

    /** 這次連線中看過本人在等待室。 */
    private var waited = false

    /**
     * 更新目前看到的狀態。
     *
     * @param waiting 本人是否在等待室。
     * @param matchId 本人正在進行的場次。沒有時為 null。
     */
    fun update(waiting: Boolean, matchId: Uuid?) {
        if (waiting) waited = true
        if (matchId == null || matchId == lastMatch) return
        pending = matchId.takeIf { waited || lastMatch != null }
        lastMatch = matchId
    }

    /** 這一場已經進入或提示過，不再處理。 */
    fun handled() {
        pending = null
    }

    /** 斷線時清除，下次連線重新判斷。 */
    fun reset() {
        pending = null
        lastMatch = null
        waited = false
    }
}
