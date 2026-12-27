package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.loader

import java.util.concurrent.CopyOnWriteArrayList

/**
 * 決定這一幀要不要畫原版的準星、快捷欄、生命、飢餓與經驗。
 *
 * 以原版 `Gui.render` 繪製遊戲畫面的載入器由共用的 `GuiMixin` 查詢，其他載入器以自己的畫面圖層事件查詢。各載入器的
 * [ClientEvents.hidePlayerHudWhile] 都把條件登記到這裡。
 */
object PlayerHudHidingHook {
    /** 隱藏的條件，任何一個成立就隱藏。 */
    private val conditions = CopyOnWriteArrayList<() -> Boolean>()

    /**
     * 登記隱藏的條件。
     *
     * @param condition 每一幀詢問，要隱藏時回傳 true。
     */
    fun addCondition(condition: () -> Boolean) {
        conditions += condition
    }

    /**
     * 這一幀是否要隱藏。
     *
     * @return 要隱藏時為 true。
     */
    @JvmStatic
    fun isHidden(): Boolean = conditions.any { it() }
}
