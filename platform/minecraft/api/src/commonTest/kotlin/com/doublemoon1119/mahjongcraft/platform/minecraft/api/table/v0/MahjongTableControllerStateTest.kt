package com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.v0

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

/** 驗證麻將桌狀態物件的呈現時間軸與還原。 */
class MahjongTableControllerStateTest {
    /** 時間軸只會延長，而且只有真正延長時才通知方塊實體存檔。 */
    @Test
    fun `timelines only extend and mark dirty when extended`() {
        var dirtyCount = 0
        val state = MahjongTableControllerState { dirtyCount += 1 }

        state.extendPresentationUntil(100L)
        state.extendPresentationUntil(60L)
        state.extendContinuingWinPresentationUntil(40L)
        state.extendContinuingWinPresentationUntil(40L)

        assertEquals(100L, state.presentationBusyUntilGameTime)
        assertEquals(40L, state.continuingWinPresentationBusyUntilGameTime)
        assertEquals(2, dirtyCount)
        assertTrue(state.isPresenting(99L))
        assertFalse(state.isPresenting(100L))
        assertTrue(state.isPresentingContinuingWin(39L))
        assertFalse(state.isPresentingContinuingWin(40L))
    }

    /** 收回把兩條時間軸拉回現在；已經結束時不改變，也不通知存檔。 */
    @Test
    fun `ending presentations pulls both timelines back to now`() {
        var dirtyCount = 0
        val state = MahjongTableControllerState { dirtyCount += 1 }
        state.extendPresentationUntil(100L)
        state.extendContinuingWinPresentationUntil(30L)
        dirtyCount = 0

        state.endPresentations(50L)

        assertEquals(50L, state.presentationBusyUntilGameTime)
        assertEquals(30L, state.continuingWinPresentationBusyUntilGameTime)
        assertFalse(state.isPresenting(50L))
        assertEquals(1, dirtyCount)
        state.endPresentations(60L)
        assertEquals(1, dirtyCount)
    }

    /** 還原會套用存檔內容且不通知存檔。沒有可用 ID 時保留目前的 ID。 */
    @Test
    fun `restore applies saved values without marking dirty`() {
        var dirtyCount = 0
        val state = MahjongTableControllerState { dirtyCount += 1 }
        val generated = state.tableId
        val saved = Uuid.random()
        val savedMatch = Uuid.random()

        state.restore(
            tableId = null,
            presentationBusyUntilGameTime = 30L,
            continuingWinPresentationBusyUntilGameTime = 20L,
            presentedMatchId = Uuid.random(),
        )
        assertEquals(generated, state.tableId)
        state.restore(
            tableId = saved,
            presentationBusyUntilGameTime = 50L,
            continuingWinPresentationBusyUntilGameTime = 10L,
            presentedMatchId = savedMatch,
        )

        assertEquals(saved, state.tableId)
        assertEquals(savedMatch, state.presentedMatchId)
        assertEquals(50L, state.presentationBusyUntilGameTime)
        assertEquals(10L, state.continuingWinPresentationBusyUntilGameTime)
        assertEquals(0, dirtyCount)
    }

    /** 換成新的一場時清除兩條時間軸並通知存檔，同一場再開局時不改變任何狀態。 */
    @Test
    fun `begin match resets timelines only for another match`() {
        var dirtyCount = 0
        val state = MahjongTableControllerState { dirtyCount += 1 }
        val first = Uuid.random()
        assertTrue(state.beginMatch(first))
        state.extendPresentationUntil(100L)
        state.extendContinuingWinPresentationUntil(40L)
        dirtyCount = 0

        assertFalse(state.beginMatch(first))
        assertEquals(100L, state.presentationBusyUntilGameTime)
        assertEquals(40L, state.continuingWinPresentationBusyUntilGameTime)
        assertEquals(0, dirtyCount)

        val second = Uuid.random()
        assertTrue(state.beginMatch(second))
        assertEquals(second, state.presentedMatchId)
        assertEquals(0L, state.presentationBusyUntilGameTime)
        assertEquals(0L, state.continuingWinPresentationBusyUntilGameTime)
        assertEquals(1, dirtyCount)
    }

    /** 每個新狀態物件取得不同的桌子 ID。 */
    @Test
    fun `new states get distinct table ids`() {
        assertNotEquals(MahjongTableControllerState {}.tableId, MahjongTableControllerState {}.tableId)
    }

    /** 演出略過一段時，還沒到的時間軸一起提早但不早於現在，已過的不變。 */
    @Test
    fun `bringing presentations forward keeps finished timelines`() {
        var dirtyCount = 0
        val state = MahjongTableControllerState { dirtyCount += 1 }
        state.extendPresentationUntil(200L)
        state.extendContinuingWinPresentationUntil(90L)
        state.extendConcurrentPresentationUntil(110L)
        dirtyCount = 0

        state.bringPresentationsForward(currentGameTime = 100L, ticks = 40L)

        assertEquals(160L, state.presentationBusyUntilGameTime)
        assertEquals(90L, state.continuingWinPresentationBusyUntilGameTime)
        assertEquals(100L, state.concurrentPresentationUntilGameTime)
        assertEquals(1, dirtyCount)
    }
}
