package com.doublemoon1119.mahjongcraft.flow.common.game.model.platform

import com.doublemoon1119.mahjongcraft.flow.common.game.model.PaymentReasonOutcomeDetail
import kotlin.test.Test
import kotlin.test.assertFailsWith
import kotlin.uuid.Uuid

/** [PaymentReasonContract.requireValid] 對付款者與原因 ID 的檢查。 */
class PaymentReasonContractTest {
    private val payerId = Uuid.parse("00000000-0000-0000-0000-000000000001")
    private val scoreDeltas = mapOf(payerId to -48)

    /** 沒有說明付款原因，或付款者與原因 ID 都正確時通過。 */
    @Test
    fun `accepts reasons that match the score deltas`() {
        PaymentReasonContract.requireValid(null, scoreDeltas)
        PaymentReasonContract.requireValid(detail(payerId, "example:liability"), scoreDeltas)
    }

    /** 原因不是完整 ID，或付款者沒有分數變化時拒絕。 */
    @Test
    fun `rejects unknown payers and reasons without a namespace`() {
        assertFailsWith<IllegalArgumentException> { PaymentReasonContract.requireValid(detail(payerId, "liability"), scoreDeltas) }
        assertFailsWith<IllegalArgumentException> { PaymentReasonContract.requireValid(detail(payerId, "example:liability"), emptyMap()) }
    }

    /** 建立由 [payerId] 因 [reasonId] 付款的詳情。 */
    private fun detail(payerId: Uuid, reasonId: String) = object : PaymentReasonOutcomeDetail {
        override val paymentReasonIdsByPlayerId = mapOf(payerId to reasonId)
    }
}
