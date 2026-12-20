package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.room

import com.doublemoon1119.mahjongcraft.platform.minecraft.room.MinecraftRoomScreenKeys

/** 房主的開始按鈕不能按的原因。 */
internal object RoomStartBlock {
    /**
     * 選出開始按鈕要顯示的原因。同時有多個原因時依下列順序取第一個：
     * - 設定頁有尚未套用的變更：套用後牌桌是否放得下可能跟著改變，所以優先。
     * - 依目前的房間選項，牌桌放不下所有的牌。
     * - 桌面上方有方塊擋住。
     *
     * @param pendingSettings 設定頁是否有尚未套用的變更，包括不合法的欄位與過期的草稿。
     * @param layoutBlocked 牌桌是否放不下所有的牌。
     * @param spaceObstructed 桌面上方是否有方塊擋住。
     * @return 提示的翻譯鍵。可以開始時為 null。
     */
    fun tooltipKey(pendingSettings: Boolean, layoutBlocked: Boolean, spaceObstructed: Boolean): String? = when {
        pendingSettings -> MinecraftRoomScreenKeys.START_BLOCKED_UNAPPLIED_SETTINGS
        layoutBlocked -> MinecraftRoomScreenKeys.START_BLOCKED_TABLE_LAYOUT
        spaceObstructed -> MinecraftRoomScreenKeys.START_BLOCKED_TABLE_SPACE
        else -> null
    }
}
