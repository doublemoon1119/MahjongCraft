package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.settlement

import kotlin.uuid.Uuid

/** 可以一頁一頁提早換頁的結算面板。 */
interface PagedSettlementPanel {
    /** 所屬麻將桌。資料未設定或損壞時為 null。 */
    val managedTableId: Uuid?

    /** 面板開始的絕對遊戲時間。 */
    val startGameTime: Long

    /** 面板結束的絕對遊戲時間。 */
    val endGameTime: Long

    /**
     * 面板開始後經過多久。
     *
     * @param tickDelta 本 tick 的部分經過時間。
     * @return 經過的 tick，還沒開始時為負值。
     */
    fun elapsedTicks(tickDelta: Float): Double

    /**
     * 依時間排列的每一頁。
     *
     * @return 每一頁。打牌途中只列分數變化的小面板不能提早，為空。
     */
    fun pages(): List<SettlementPage>

    /**
     * 把面板的開始、結束與還沒播放的聲音都提早 [ticks]，顯示中的面板就跳到 [ticks] 之後的樣子。只能在伺服器使用。
     *
     * @param ticks 提早多少 tick。
     */
    fun bringForward(ticks: Long)
}
