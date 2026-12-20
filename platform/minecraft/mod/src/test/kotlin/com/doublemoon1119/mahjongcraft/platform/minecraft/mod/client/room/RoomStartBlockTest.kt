package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.room

import com.doublemoon1119.mahjongcraft.platform.minecraft.room.MinecraftRoomScreenKeys
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** 驗證房主的開始按鈕不能按時顯示的原因與優先順序。 */
class RoomStartBlockTest {
    /** 沒有任何原因時可以開始。 */
    @Test
    fun `nothing blocks the start`() {
        assertNull(RoomStartBlock.tooltipKey(pendingSettings = false, layoutBlocked = false, spaceObstructed = false))
    }

    /** 設定頁有尚未套用的變更時，即使牌桌也有問題，仍先提示套用或復原。 */
    @Test
    fun `unapplied settings come before table problems`() {
        assertEquals(
            expected = MinecraftRoomScreenKeys.START_BLOCKED_UNAPPLIED_SETTINGS,
            actual = RoomStartBlock.tooltipKey(pendingSettings = true, layoutBlocked = true, spaceObstructed = true),
        )
    }

    /** 牌桌放不下所有的牌時，比方塊擋住優先。 */
    @Test
    fun `a table that cannot fit the tiles comes before blocks in the way`() {
        assertEquals(
            expected = MinecraftRoomScreenKeys.START_BLOCKED_TABLE_LAYOUT,
            actual = RoomStartBlock.tooltipKey(pendingSettings = false, layoutBlocked = true, spaceObstructed = true),
        )
        assertEquals(
            expected = MinecraftRoomScreenKeys.START_BLOCKED_TABLE_SPACE,
            actual = RoomStartBlock.tooltipKey(pendingSettings = false, layoutBlocked = false, spaceObstructed = true),
        )
    }
}
