package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.history.query

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds

/** 驗證同一連線的歷史查詢送出順序：一次一筆、從上一筆交還起算間隔、前景優先。 */
@OptIn(ExperimentalCoroutinesApi::class)
class ClientHistoryRequestGateTest {
    /** 上一筆還在途時下一筆不送出，不論過了多久；交還之後再等滿間隔才送出。 */
    @Test
    fun `next request waits for the previous reply and then the interval`() = runTest {
        val fixture = Fixture()
        val first = fixture.gate.awaitSendSlot(ClientHistoryRequestPriority.FOREGROUND)

        var sent = false
        val next = launch {
            fixture.gate.awaitSendSlot(ClientHistoryRequestPriority.FOREGROUND)
            sent = true
        }
        fixture.advance(this, 500.milliseconds)
        assertFalse(sent, "The previous request is still in flight")

        first.settle()
        fixture.advance(this, 99.milliseconds)
        assertFalse(sent, "The interval counts from the reply")
        fixture.advance(this, 1.milliseconds)
        assertTrue(sent)
        next.cancel()
    }

    /** 交還不是在途名額的名額（例如重複交還）不影響目前在途的查詢。 */
    @Test
    fun `settling twice does not release a later request`() = runTest {
        val fixture = Fixture()
        val first = fixture.gate.awaitSendSlot(ClientHistoryRequestPriority.FOREGROUND)
        first.settle()
        fixture.advance(this, 100.milliseconds)
        fixture.gate.awaitSendSlot(ClientHistoryRequestPriority.FOREGROUND)

        var sent = false
        val next = launch {
            fixture.gate.awaitSendSlot(ClientHistoryRequestPriority.FOREGROUND)
            sent = true
        }
        first.settle()
        fixture.advance(this, 200.milliseconds)
        assertFalse(sent)
        next.cancel()
    }

    /** 前景查詢等待時，背景保存輪詢不會在間隔結束時插隊；前景送出並交還後背景才繼續。 */
    @Test
    fun `foreground request takes priority over archive polling`() = runTest {
        val fixture = Fixture()
        fixture.gate.awaitSendSlot(ClientHistoryRequestPriority.FOREGROUND).settle()

        val order = mutableListOf<String>()
        val slots = mutableListOf<ClientHistoryRequestSlot>()
        val background = launch {
            slots += fixture.gate.awaitSendSlot(ClientHistoryRequestPriority.BACKGROUND)
            order += "background"
        }
        runCurrent()
        val foreground = launch {
            slots += fixture.gate.awaitSendSlot(ClientHistoryRequestPriority.FOREGROUND)
            order += "foreground"
        }
        fixture.advance(this, 100.milliseconds)
        assertEquals(listOf("foreground"), order)

        slots.single().settle()
        fixture.advance(this, 100.milliseconds)
        assertEquals(listOf("foreground", "background"), order)
        foreground.cancel()
        background.cancel()
    }

    /** 取得名額前取消時，前景等待者會被移除，之後的背景輪詢仍可送出。 */
    @Test
    fun `cancelling foreground waiter releases its priority`() = runTest {
        val fixture = Fixture()
        fixture.gate.awaitSendSlot(ClientHistoryRequestPriority.FOREGROUND).settle()

        val foreground = launch { fixture.gate.awaitSendSlot(ClientHistoryRequestPriority.FOREGROUND) }
        runCurrent()
        foreground.cancel()
        runCurrent()

        var sent = false
        launch {
            fixture.gate.awaitSendSlot(ClientHistoryRequestPriority.BACKGROUND)
            sent = true
        }
        fixture.advance(this, 100.milliseconds)
        assertTrue(sent)
    }

    /** 連線工作階段改變時，下一次查詢不等上一個工作階段的在途查詢與間隔。 */
    @Test
    fun `session revision resets the in-flight request and the interval`() = runTest {
        val fixture = Fixture()
        fixture.gate.awaitSendSlot(ClientHistoryRequestPriority.FOREGROUND)

        fixture.revision = 1L
        var sent = false
        launch {
            fixture.gate.awaitSendSlot(ClientHistoryRequestPriority.BACKGROUND)
            sent = true
        }
        runCurrent()

        assertTrue(sent)
    }

    /** 新工作階段被觀察到時，喚醒仍在等待舊查詢的前景工作；它送出後背景仍等它交還。 */
    @Test
    fun `observing a new session wakes old foreground waiters`() = runTest {
        val fixture = Fixture()
        fixture.gate.awaitSendSlot(ClientHistoryRequestPriority.FOREGROUND)
        var foregroundSent = false
        launch {
            fixture.gate.awaitSendSlot(ClientHistoryRequestPriority.FOREGROUND)
            foregroundSent = true
        }
        fixture.advance(this, 10.milliseconds)

        fixture.revision++
        var backgroundSent = false
        val background = launch {
            fixture.gate.awaitSendSlot(ClientHistoryRequestPriority.BACKGROUND)
            backgroundSent = true
        }
        runCurrent()
        assertTrue(foregroundSent)
        assertFalse(backgroundSent)
        background.cancel()
    }

    /**
     * 受測 gate 與它讀的時間和工作階段。間隔固定為 100 毫秒。
     */
    private class Fixture {
        /** 單調時間。 */
        var now: Duration = Duration.ZERO

        /** 連線工作階段版本。 */
        var revision: Long = 0L

        /** 受測物件。 */
        val gate = ClientHistoryRequestGate(minimumInterval = { 100.milliseconds }, now = { now }, sessionRevision = { revision })

        /**
         * 時間前進 [duration]，並執行到期的工作。
         *
         * @param scope 測試的協程範圍。
         * @param duration 前進的時間。
         */
        fun advance(scope: TestScope, duration: Duration) {
            now += duration
            scope.advanceTimeBy(duration)
            scope.runCurrent()
        }
    }
}
