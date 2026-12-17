package com.doublemoon1119.mahjongcraft.platform.minecraft.tile.celebration

import kotlin.uuid.Uuid

/**
 * 記下和牌演出已經排入真實牌的部分，供演出中途失敗時仍能收尾。
 *
 * 呈現元件在改動牌的動畫佇列之前呼叫，所以之後丟錯也不會漏記已經動到的牌。
 */
fun interface WinCelebrationInstallRecorder {
    /**
     * 記下一批即將排入演出動畫的牌。
     *
     * @param tileIds 即將改動動畫佇列的牌。
     * @param endGameTime 這批牌的動畫最晚結束的絕對世界遊戲時間。
     */
    fun recordTiles(tileIds: Collection<Uuid>, endGameTime: Long)

    companion object {
        /** 不記錄任何東西。 */
        val NONE: WinCelebrationInstallRecorder = WinCelebrationInstallRecorder { _, _ -> }
    }
}
