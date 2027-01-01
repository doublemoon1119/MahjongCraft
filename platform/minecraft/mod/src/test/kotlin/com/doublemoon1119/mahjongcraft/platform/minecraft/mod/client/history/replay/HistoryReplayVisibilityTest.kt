package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.history.replay

import com.doublemoon1119.mahjongcraft.platform.minecraft.figure.FigureOpacity
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** 驗證回放場景的顯示設定與人物不透明度。 */
class HistoryReplayVisibilityTest {
    /** 預設人物自動，自由視角的面板隱藏、某一家的視角的面板顯示，桌上物件、摸切標示與胡牌特效顯示。改過後恢復預設值。 */
    @Test
    fun `defaults and reset`() {
        val visibility = HistoryReplayVisibility()
        assertTrue(visibility.isDefault(visibility.freePanels))
        assertEquals(HistoryReplayVisibilityOption.AUTO, visibility.figure(2))
        assertFalse(visibility.freePanels.playerInfo(2))
        assertFalse(visibility.freePanels.roundInfo)
        assertTrue(visibility.seatPanels.playerInfo(2))
        assertTrue(visibility.seatPanels.roundInfo)
        assertTrue(visibility.tableProps)
        assertTrue(visibility.drawnDiscards)
        assertTrue(visibility.winEffect)

        visibility.setFigure(2, HistoryReplayVisibilityOption.HIDDEN)
        visibility.freePanels.setPlayerInfo(1, true)
        visibility.freePanels.roundInfo = true
        visibility.tableProps = false
        visibility.winEffect = false
        assertFalse(visibility.isDefault(visibility.freePanels))
        assertEquals(HistoryReplayVisibilityOption.HIDDEN, visibility.figure(2))
        assertTrue(visibility.freePanels.playerInfo(1))

        visibility.reset(visibility.freePanels)
        assertTrue(visibility.isDefault(visibility.freePanels))
        assertTrue(visibility.winEffect)
        assertEquals(HistoryReplayVisibilityOption.AUTO, visibility.figure(2))
    }

    /** 關掉摸切標示就不是預設值，恢復預設值後重新打開。 */
    @Test
    fun `drawn discard marks can be turned off and reset`() {
        val visibility = HistoryReplayVisibility()
        visibility.drawnDiscards = false
        assertFalse(visibility.isDefault(visibility.freePanels))
        visibility.reset(visibility.freePanels)
        assertTrue(visibility.drawnDiscards)
        assertTrue(visibility.isDefault(visibility.freePanels))
    }

    /** 牌牆與投影透明牌預設顯示，各自關掉都不是預設值，恢復預設值後重新打開。 */
    @Test
    fun `the wall and the projection can be hidden and reset`() {
        val visibility = HistoryReplayVisibility()
        assertTrue(visibility.wall)
        assertTrue(visibility.tileProjection)
        visibility.wall = false
        assertFalse(visibility.isDefault(visibility.freePanels))
        assertTrue(visibility.tileProjection)
        visibility.reset(visibility.freePanels)
        assertTrue(visibility.wall)
        visibility.tileProjection = false
        assertFalse(visibility.isDefault(visibility.freePanels))
        visibility.reset(visibility.freePanels)
        assertTrue(visibility.tileProjection)
        assertTrue(visibility.isDefault(visibility.freePanels))
    }

    /** 聽的牌與放銃牌預設顯示，各自關掉互不影響，恢復預設值後重新打開。 */
    @Test
    fun `waits and deal-in tiles are switched separately and reset`() {
        val visibility = HistoryReplayVisibility()
        assertTrue(visibility.waits)
        assertTrue(visibility.dealInTiles)
        visibility.waits = false
        assertFalse(visibility.isDefault(visibility.freePanels))
        assertTrue(visibility.dealInTiles)
        visibility.reset(visibility.freePanels)
        assertTrue(visibility.waits)
        visibility.dealInTiles = false
        assertFalse(visibility.isDefault(visibility.freePanels))
        visibility.reset(visibility.freePanels)
        assertTrue(visibility.dealInTiles)
        assertTrue(visibility.isDefault(visibility.freePanels))
    }

    /** 改回預設值的項目不算改過。 */
    @Test
    fun `setting a default value counts as default`() {
        val visibility = HistoryReplayVisibility()
        visibility.setFigure(0, HistoryReplayVisibilityOption.SHOWN)
        visibility.setFigure(0, HistoryReplayVisibilityOption.AUTO)
        visibility.freePanels.setPlayerInfo(0, true)
        visibility.freePanels.setPlayerInfo(0, false)
        assertTrue(visibility.isDefault(visibility.freePanels))
    }

    /** 在一種視角隱藏、顯示或重設面板，不影響另一種視角。各視角共用的項目一起重設。 */
    @Test
    fun `panels of the two views are set and reset separately`() {
        val visibility = HistoryReplayVisibility()
        visibility.seatPanels.setPlayerInfo(1, false)
        visibility.seatPanels.roundInfo = false
        visibility.wall = false
        assertTrue(visibility.freePanels.isDefault)
        assertFalse(visibility.seatPanels.playerInfo(1))
        assertTrue(visibility.seatPanels.playerInfo(0))

        visibility.freePanels.setPlayerInfo(1, true)
        assertFalse(visibility.seatPanels.playerInfo(1))

        visibility.reset(visibility.freePanels)
        assertTrue(visibility.isDefault(visibility.freePanels))
        assertTrue(visibility.wall)
        assertFalse(visibility.isDefault(visibility.seatPanels))
        assertFalse(visibility.seatPanels.playerInfo(1))
        assertFalse(visibility.seatPanels.roundInfo)

        visibility.reset(visibility.seatPanels)
        assertTrue(visibility.isDefault(visibility.seatPanels))
    }

    /** 自動時只有鏡頭那一側的座位半透明。視角所在的那一家一律不畫。 */
    @Test
    fun `auto makes the camera side translucent`() {
        // 鏡頭角度是某一家的座位朝向轉半圈時，鏡頭在那一家後方。
        val seatYaw = 90f
        val behind = seatYaw - 180f
        val auto = HistoryReplayVisibilityOption.AUTO
        assertEquals(FigureOpacity.TRANSLUCENT, HistoryReplayFigureOpacity.target(auto, viewed = false, seatYaw = seatYaw, cameraYaw = behind))
        assertEquals(FigureOpacity.TRANSLUCENT, HistoryReplayFigureOpacity.target(auto, viewed = false, seatYaw = seatYaw, cameraYaw = behind + 45f))
        assertEquals(1f, HistoryReplayFigureOpacity.target(auto, viewed = false, seatYaw = seatYaw, cameraYaw = behind + 90f))
        assertEquals(1f, HistoryReplayFigureOpacity.target(auto, viewed = false, seatYaw = seatYaw, cameraYaw = seatYaw))
        assertEquals(0f, HistoryReplayFigureOpacity.target(HistoryReplayVisibilityOption.SHOWN, viewed = true, seatYaw = seatYaw, cameraYaw = behind))
    }

    /** 固定的顯示方式不看鏡頭方向。 */
    @Test
    fun `fixed choices ignore the camera`() {
        assertEquals(1f, HistoryReplayFigureOpacity.target(HistoryReplayVisibilityOption.SHOWN, viewed = false, seatYaw = 0f, cameraYaw = -180f))
        assertEquals(FigureOpacity.TRANSLUCENT, HistoryReplayFigureOpacity.target(HistoryReplayVisibilityOption.TRANSLUCENT, viewed = false, seatYaw = 0f, cameraYaw = 0f))
        assertEquals(0f, HistoryReplayFigureOpacity.target(HistoryReplayVisibilityOption.HIDDEN, viewed = false, seatYaw = 0f, cameraYaw = 0f))
    }
}
