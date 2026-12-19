package com.doublemoon1119.mahjongcraft.logic.module

import com.doublemoon1119.mahjongcraft.logic.component.ComponentPatch
import com.doublemoon1119.mahjongcraft.logic.component.ComponentSet
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.uuid.Uuid

/** 驗證動作即時收付與宣告費用都帶著合法的收付原因。 */
class PaymentReasonValidationTest {
    /** 動作即時收付的原因必須是完整的 namespaced ID。 */
    @Test
    fun `action scoring requires a namespaced reason`() {
        val deltas = mapOf(Uuid.random() to -2, Uuid.random() to 2)

        assertEquals("test:rain", ActionScoring("test:rain", deltas, potDeposit = 0, tableComponents = ComponentPatch()).reasonId)
        assertFailsWith<IllegalArgumentException> { ActionScoring("rain", deltas, potDeposit = 0, tableComponents = ComponentPatch()) }
    }

    /** 有宣告費用時必須帶原因，沒有費用時不可帶原因。 */
    @Test
    fun `declaration cost and its reason come together`() {
        assertEquals("test:stick", declaration(cost = 1000, reasonId = "test:stick").costReasonId)
        assertEquals(null, declaration(cost = 0, reasonId = null).costReasonId)
        assertFailsWith<IllegalArgumentException> { declaration(cost = 1000, reasonId = null) }
        assertFailsWith<IllegalArgumentException> { declaration(cost = 0, reasonId = "test:stick") }
        assertFailsWith<IllegalArgumentException> { declaration(cost = 1000, reasonId = "stick") }
    }

    /**
     * 只帶費用與原因的宣告效果。
     *
     * @param cost 宣告費用。
     * @param reasonId 費用原因。
     * @return 宣告效果。
     */
    private fun declaration(cost: Int, reasonId: String?): DeclarationDiscardEffect = DeclarationDiscardEffect(
        playerComponents = ComponentPatch(),
        discardComponents = ComponentSet.EMPTY,
        tableComponents = ComponentPatch(),
        cost = cost,
        costReasonId = reasonId,
    )
}
