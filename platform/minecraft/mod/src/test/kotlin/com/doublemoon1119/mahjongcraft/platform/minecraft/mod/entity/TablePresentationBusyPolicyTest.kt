package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity

import com.doublemoon1119.mahjongcraft.platform.minecraft.animation.TablePresentationBusyPolicy
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.busy.TableBusyContribution
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.busy.TableBusyKind
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.motion.MahjongTileMotionTimings
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * 驗證牌動畫對整桌忙碌狀態的影響，以及動畫豁免的到期時間。
 *
 * 測試涵蓋一般牌局動畫、中途和牌演出與到期豁免。判斷規則由不依賴 `World`／`Entity` 的
 * [TablePresentationBusyPolicy] 提供。
 */
class TablePresentationBusyPolicyTest {
    /** 沒有豁免的一般牌局動畫（發牌、摸牌、捨牌）必須照舊讓整桌忙碌。 */
    @Test
    fun `an ordinary deal or discard animation still makes the table busy`() {
        assertTrue(
            actual = TablePresentationBusyPolicy.tileBlocksTableBusy(
                isAnimating = true,
                nonBlockingUntilGameTime = NO_EXEMPTION,
                currentGameTime = 1_000L,
            ),
            message = "Deal/draw/discard animations carry no exemption, so they must keep blocking the table.",
        )
    }

    /** 沒有動畫就不忙碌，不論有沒有豁免。 */
    @Test
    fun `a tile that is not animating never makes the table busy`() {
        assertFalse(
            actual = TablePresentationBusyPolicy.tileBlocksTableBusy(
                isAnimating = false,
                nonBlockingUntilGameTime = NO_EXEMPTION,
                currentGameTime = 1_000L,
            ),
        )
        assertFalse(
            actual = TablePresentationBusyPolicy.tileBlocksTableBusy(
                isAnimating = false,
                nonBlockingUntilGameTime = 2_000L,
                currentGameTime = 1_000L,
            ),
        )
    }

    /**
     * 普通（非役滿）中途胡牌：整段演出期間贏家的真實牌都在播動畫，但整桌**不**忙碌——其他仍在本局
     * 中的玩家要能照常摸打。
     */
    @Test
    fun `an ordinary continuing win never makes the table busy while its tiles animate`() {
        val presentationEnd = 1_000L
        val exemptUntil = presentationEnd + MahjongTileMotionTimings.WIN_LAYDOWN_DURATION_TICKS
        listOf(500L, presentationEnd - 1, presentationEnd, exemptUntil - 1).forEach { now ->
            assertFalse(
                actual = TablePresentationBusyPolicy.tileBlocksTableBusy(
                    isAnimating = true,
                    nonBlockingUntilGameTime = exemptUntil,
                    currentGameTime = now,
                ),
                message = "An ordinary continuing win must not block the table at game time $now.",
            )
        }
    }

    /**
     * 含役滿 showcase 的中途和牌：showcase 期間阻擋全桌，蓋牌動畫期間不阻擋。
     *
     * showcase 期間由牌桌的 `presentationBusyUntilGameTime` 阻擋操作。牌的動畫豁免則讓 showcase
     * 結束後即使蓋牌動畫仍在播放，也不會延長整桌忙碌狀態。本測試以 `tableIsPresenting` 模擬牌桌忙碌檢查。
     */
    @Test
    fun `a continuing yakuman blocks only until its showcase ends, not through the conceal animation`() {
        val showcaseEnd = 800L
        val presentationEnd = 1_000L
        val exemptUntil = presentationEnd + MahjongTileMotionTimings.WIN_LAYDOWN_DURATION_TICKS

        /**
         * 合併牌桌演出與牌動畫的忙碌判斷。
         *
         * @param now 要檢查的遊戲時間。
         * @return 此時是否仍應阻擋整桌操作。
         */
        fun tableBusyAt(now: Long): Boolean {
            // 比照 TablePresentationBusyTracker.isBusy 的順序：先看牌桌共用時間軸，再看牌的動畫。
            val tableIsPresenting = now < showcaseEnd
            return tableIsPresenting ||
                TablePresentationBusyPolicy.tileBlocksTableBusy(
                    isAnimating = true,
                    nonBlockingUntilGameTime = exemptUntil,
                    currentGameTime = now,
                )
        }

        assertTrue(tableBusyAt(0L), "The showcase must be watched from the moment it is scheduled.")
        assertTrue(tableBusyAt(showcaseEnd - 1), "Still inside the showcase window.")
        assertFalse(tableBusyAt(showcaseEnd), "Once the showcase ends the other players must be free again.")
        assertFalse(
            actual = tableBusyAt(presentationEnd),
            message = "The settlement panel and the conceal animation must not keep blocking the table.",
        )
        assertFalse(tableBusyAt(exemptUntil - 1), "The conceal animation is still playing but must not block.")
    }

    /** 豁免到期之後，同一張牌若還在動畫就恢復阻塞——豁免是有期限的租約，不是永久旗標。 */
    @Test
    fun `the exemption expires and the tile blocks again afterwards`() {
        val exemptUntil = 1_000L
        assertFalse(
            actual = TablePresentationBusyPolicy.tileBlocksTableBusy(true, exemptUntil, exemptUntil - 1),
        )
        assertTrue(
            actual = TablePresentationBusyPolicy.tileBlocksTableBusy(true, exemptUntil, TablePresentationBusyPolicy.blockingFromGameTime(exemptUntil)),
            message = "Once the lease has expired the tile is no longer exempt.",
        )
    }

    /** 動畫預定在豁免到期時結束。從結束前到最慢清空動畫的那個 tick，已發布的遊戲時間都不讓整桌忙碌。 */
    @Test
    fun `an exempt animation does not make the table busy while it finishes`() {
        val exemptUntil = 1_000L
        val contribution = TableBusyContribution(
            kind = TableBusyKind.WHOLE_TABLE,
            dimensionId = DIMENSION,
            from = TablePresentationBusyPolicy.blockingFromGameTime(exemptUntil),
        )
        // 晚一個 tick 開始的動畫在到期後一個 tick 清空；在那之前最後發布的是到期當下的時間。
        listOf(exemptUntil - 2, exemptUntil - 1, exemptUntil).forEach { published ->
            assertFalse(contribution.isActive(mapOf(DIMENSION to published)), "The table must stay free at published game time $published.")
        }
        assertTrue(contribution.isActive(mapOf(DIMENSION to exemptUntil + 1)), "An animation that keeps playing blocks the table again.")
    }

    /** 沒有豁免的動畫從頭就讓整桌忙碌，不多留時間。 */
    @Test
    fun `an animation without an exemption blocks from the start`() {
        assertEquals(0L, TablePresentationBusyPolicy.blockingFromGameTime(NO_EXEMPTION))
        assertTrue(TablePresentationBusyPolicy.tileBlocksTableBusy(isAnimating = true, nonBlockingUntilGameTime = NO_EXEMPTION, currentGameTime = 0L))
    }

    private companion object {
        /** 沒有豁免時的欄位值。直接引用生產程式碼的常數，不鏡射字面值。 */
        const val NO_EXEMPTION = NonBlockingPresentationLeaseCodec.NO_LEASE

        /** 測試用的維度。 */
        const val DIMENSION = "minecraft:overworld"
    }
}
