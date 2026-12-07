package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.opening

/**
 * 釋放桌中央預約並重擺桌上物件的一個義務步驟，可重試。
 *
 * - 釋放只做一次：成功後先記下，之後的重試不再釋放。
 * - 釋放後桌中央需要重擺時才重擺。重擺拋出例外時保留重擺，步驟失敗，留待重試；重試依當下的狀態重擺。
 * - 重擺回報的失敗不在這裡重試，由桌子的重擺債務處理。
 *
 * @property release 釋放預約。釋放後桌中央需要重擺時回傳 true。
 * @property repaint 依當下的狀態重擺桌上物件。
 */
internal class CenterReservationRelease(
    private val release: () -> Boolean,
    private val repaint: () -> Unit,
) {
    /** 還沒有釋放。 */
    private var releasePending = true

    /** 已釋放但還沒有重擺。 */
    private var repaintPending = false

    /** 執行尚未完成的部分。 */
    fun run() {
        if (releasePending) {
            repaintPending = release()
            releasePending = false
        }
        if (!repaintPending) return
        repaint()
        repaintPending = false
    }
}
