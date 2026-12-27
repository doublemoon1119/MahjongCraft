package com.doublemoon1119.mahjongcraft.platform.minecraft.mousemode

import kotlin.uuid.Uuid

/**
 * 判斷本人的對局是不是在這次連線中開始的，用來決定何時自動進入滑鼠模式或提示按鍵。
 *
 * - 先看到自己在等待室，之後同一桌出現對局：對局剛開始。
 * - 已經看過一場，之後同一桌換成另一場：新的一場剛開始。
 * - 第一次看到這一桌時對局已經在進行：重新進入遊戲或走回牌桌，不算開始。
 *
 * 每場最多算一次開始。
 */
class MouseModeMatchStart {
    /** 剛開始、還沒處理的場次。沒有時為 null。 */
    var pending: Uuid? = null
        private set

    /** 最近一次看到的場次。 */
    private var lastMatch: Uuid? = null

    /** 最近一次看到本人在等待室或對局中的牌桌。 */
    private var lastTable: Uuid? = null

    /**
     * 更新目前看到的狀態。
     *
     * @param tableId 本人所在的牌桌。沒有時為 null。
     * @param waiting 本人是否在等待室。
     * @param matchId 本人正在進行的場次。沒有時為 null。
     */
    fun update(tableId: Uuid?, waiting: Boolean, matchId: Uuid?) {
        val known = tableId != null && tableId == lastTable
        if (tableId != null && (waiting || matchId != null)) lastTable = tableId
        if (matchId == null || matchId == lastMatch) return
        pending = matchId.takeIf { known }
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
        lastTable = null
    }
}
