package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.room

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.gui.FormScreenLayout
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** 驗證已排除玩家清單一列的垂直位置。 */
class RoomExcludedParticipantRowLayoutTest {
    /** 名稱與 UUID 兩行看得見的部分合起來，中線與頭像中線相同。 */
    @Test
    fun `the name and uuid lines are centred on the portrait together`() {
        val rowTop = 100
        val faceCenter = RoomExcludedParticipantRowLayout.faceTop(rowTop) * 2 + RoomExcludedParticipantRowLayout.FACE_SIZE
        val textTop = RoomExcludedParticipantRowLayout.nameTop(rowTop)
        val textBottom = RoomExcludedParticipantRowLayout.uuidTop(rowTop) + FormScreenLayout.VISIBLE_TEXT_HEIGHT

        assertEquals(expected = faceCenter, actual = textTop + textBottom)
    }

    /** 頭像整個落在列內，不與下一列重疊。 */
    @Test
    fun `the portrait stays inside its row`() {
        val faceTop = RoomExcludedParticipantRowLayout.faceTop(rowTop = 0)

        assertTrue(faceTop >= 0)
        assertTrue(faceTop + RoomExcludedParticipantRowLayout.FACE_SIZE <= RoomExcludedParticipantRowLayout.ROW_HEIGHT)
    }
}
