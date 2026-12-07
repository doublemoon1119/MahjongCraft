package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.opening

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

/** [RetirementObligation] 的逐步履行與重試測試。 */
class RetirementObligationTest {
    /** 失敗的步驟留著重試，其他步驟照常執行；完成的步驟不再執行。 */
    @Test
    fun `a failing step is retried later without repeating finished steps`() {
        val runs = mutableListOf<String>()
        var failing = true
        val obligation = RetirementObligation(
            name = "reset",
            matchId = Uuid.random(),
            steps = listOf(
                "first" to { runs += "first" },
                "flaky" to {
                    runs += "flaky"
                    if (failing) error("not yet")
                },
                "last" to { runs += "last" },
            ),
        )
        val failures = mutableListOf<String>()

        assertFalse(obligation.fulfil { step, _ -> failures += step })
        failing = false
        assertTrue(obligation.fulfil { step, _ -> failures += step })
        assertTrue(obligation.fulfil { step, _ -> failures += step })

        assertEquals(listOf("first", "flaky", "last", "flaky"), runs)
        assertEquals(listOf("flaky"), failures)
        assertTrue(obligation.isFulfilled)
    }
}
