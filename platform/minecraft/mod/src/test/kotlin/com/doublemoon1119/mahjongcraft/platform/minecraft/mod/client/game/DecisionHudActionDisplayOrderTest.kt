package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.game

import com.doublemoon1119.mahjongcraft.platform.minecraft.api.action.v0.BuiltInGameActionIds
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.action.RiichiGameAction
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiExhaustiveDrawReason
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiRuleModuleIds
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** 驗證操作卡順序由登記決定：核心動作為吃、碰、槓、榮和、自摸，槓的三種型態同序。 */
class DecisionHudActionDisplayOrderTest {
    /** 以內建註冊資料解析動作顯示順序的測試 resolver。 */
    private val texts = testDecisionTextResolver()

    /** 依登記的順序排列後，核心動作應精確符合吃、碰、槓、榮和、自摸。 */
    @Test
    fun `sorting shuffled built-in actions restores chi pon kan ron tsumo order`() {
        val shuffled = listOf(
            BuiltInGameActionIds.TSUMO,
            BuiltInGameActionIds.KAN_OPEN,
            BuiltInGameActionIds.RON,
            BuiltInGameActionIds.CHI,
            BuiltInGameActionIds.PON,
        )

        val sorted = shuffled.sortedBy { texts.actionOrder(RiichiRuleModuleIds.RIICHI, it) }

        assertEquals(
            expected = listOf(
                BuiltInGameActionIds.CHI,
                BuiltInGameActionIds.PON,
                BuiltInGameActionIds.KAN_OPEN,
                BuiltInGameActionIds.RON,
                BuiltInGameActionIds.TSUMO,
            ),
            actual = sorted,
        )
    }

    /** 三種槓型態必須同序，才能與碰、榮和維持穩定的相對順序。 */
    @Test
    fun `every kan variant shares the same order`() {
        val orders = listOf(BuiltInGameActionIds.KAN_OPEN, BuiltInGameActionIds.KAN_CLOSED, BuiltInGameActionIds.KAN_ADDED)
            .map { texts.actionOrder(RiichiRuleModuleIds.RIICHI, it) }

        assertEquals(1, orders.distinct().size, "kan variants must share one order: $orders")
    }

    /** 日麻登記的動作排在核心動作之後，立直在九種九牌之前。 */
    @Test
    fun `riichi actions sort after the built-in ones`() {
        val tsumo = assertNotNull(
            actual = texts.actionOrder(RiichiRuleModuleIds.RIICHI, BuiltInGameActionIds.TSUMO),
            message = "expected tsumo to be registered",
        )
        val riichi = assertNotNull(
            actual = texts.actionOrder(RiichiRuleModuleIds.RIICHI, RiichiGameAction.Riichi.id),
            message = "expected riichi to be registered",
        )
        val kyuushuKyuuhai = assertNotNull(
            actual = texts.actionOrder(RiichiRuleModuleIds.RIICHI, RiichiExhaustiveDrawReason.KyuushuKyuuhai.id),
            message = "expected kyuushu kyuuhai to be registered",
        )

        assertTrue(
            actual = tsumo < riichi && riichi < kyuushuKyuuhai,
            message = "expected tsumo < riichi < kyuushu kyuuhai: $tsumo, $riichi, $kyuushuKyuuhai",
        )
    }

    /** 沒有登記順序的動作（例如第三方規則的特殊動作）由呼叫端排在最後。 */
    @Test
    fun `an unregistered action has no order`() {
        assertNull(texts.actionOrder(RiichiRuleModuleIds.RIICHI, "example:special"))
    }
}
