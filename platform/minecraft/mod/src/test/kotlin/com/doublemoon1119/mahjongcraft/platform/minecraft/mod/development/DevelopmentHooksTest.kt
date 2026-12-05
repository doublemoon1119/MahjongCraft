package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.development

import com.doublemoon1119.mahjongcraft.flow.common.game.model.WinCelebrationRequest
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertSame
import kotlin.uuid.Uuid

/** 驗證和牌展示調整、牌桌結束通知與呈現等待點的套用順序。 */
class DevelopmentHooksTest {
    /** 測試用的演出請求。 */
    private val request = WinCelebrationRequest(winningTileId = Uuid.random(), isTsumo = true, winners = emptyList(), revealsWinnerHands = false)

    /** 沒有登記任何調整時，演出請求原樣傳回。 */
    @Test
    fun `adjusters keep the request when nothing is registered`() {
        assertSame(request, WinCelebrationRequestAdjusters().adjust(Uuid.random(), request))
    }

    /** 調整依登記順序套用，每個調整收到前一個調整的結果。 */
    @Test
    fun `adjusters apply in registration order`() {
        val tableId = Uuid.random()
        val adjusters = WinCelebrationRequestAdjusters()
        val seen = mutableListOf<Pair<Uuid, Boolean>>()
        adjusters.register { id, current ->
            seen += id to current.isTsumo
            current.copy(isTsumo = false)
        }
        adjusters.register { id, current ->
            seen += id to current.isTsumo
            current.copy(revealsWinnerHands = true)
        }

        val adjusted = adjusters.adjust(tableId, request)

        assertEquals(listOf(tableId to true, tableId to false), seen)
        assertEquals(request.copy(isTsumo = false, revealsWinnerHands = true), adjusted)
    }

    /** 牌桌結束時依登記順序通知每個接收者。 */
    @Test
    fun `table end listeners are notified in registration order`() {
        val tableId = Uuid.random()
        val listeners = TableEndListeners()
        val calls = mutableListOf<String>()
        listeners.register { id -> calls += "first:$id" }
        listeners.register { id -> calls += "second:$id" }

        listeners.notifyTableEnded(tableId)

        assertEquals(listOf("first:$tableId", "second:$tableId"), calls)
    }

    /** 呈現工作依登記順序等過每個等待點，每個等待點收到同一份工作資訊。 */
    @Test
    fun `presentation holds are awaited in registration order`() = runBlocking {
        val venueId = Uuid.random()
        val matchId = Uuid.random()
        val holds = TablePresentationHolds()
        val calls = mutableListOf<String>()
        holds.register { venue, match, operation -> calls += "first:$venue:$match:$operation" }
        holds.register { venue, match, operation -> calls += "second:$venue:$match:$operation" }

        holds.await(venueId, matchId, "deal")

        assertEquals(listOf("first:$venueId:$matchId:deal", "second:$venueId:$matchId:deal"), calls)
    }
}
