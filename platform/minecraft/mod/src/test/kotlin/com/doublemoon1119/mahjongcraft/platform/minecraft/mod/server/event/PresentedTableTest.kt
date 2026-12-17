package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.state.PresentedTable
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiRuleConfig
import com.doublemoon1119.mahjongcraft.rules.riichi.testing.FakeRiichiTableStateFactory
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

/** 已呈現桌況的先後比較：先比開局世代，同一個開局再比局序。 */
class PresentedTableTest {
    /** 已呈現較新的開局時，舊開局的步驟不論局序多大都算較早。 */
    @Test
    fun `a later opening outranks any round of an earlier opening`() {
        val presented = presented(openingGeneration = 2L, roundSerial = 0)

        assertTrue(presented.isLaterThan(openingGeneration = 1L, roundSerial = 9))
        assertFalse(presented.isLaterThan(openingGeneration = 3L, roundSerial = 0))
    }

    /** 同一個開局只看局序，相同局序不算較晚。 */
    @Test
    fun `within one opening the round decides and an equal round is not later`() {
        val presented = presented(openingGeneration = 2L, roundSerial = 4)

        assertTrue(presented.isLaterThan(openingGeneration = 2L, roundSerial = 3))
        assertFalse(presented.isLaterThan(openingGeneration = 2L, roundSerial = 4))
        assertFalse(presented.isLaterThan(openingGeneration = 2L, roundSerial = 5))
    }

    /**
     * 建立一份已呈現的桌況。
     *
     * @param openingGeneration 呈現所屬的開局世代。
     * @param roundSerial 呈現桌況的局序。
     * @return 沒有擺放的已呈現桌況。
     */
    private fun presented(openingGeneration: Long, roundSerial: Int) = PresentedTable(
        matchId = Uuid.random(),
        openingGeneration = openingGeneration,
        tableState = FakeRiichiTableStateFactory.create(config = RiichiRuleConfig()).copy(roundSerial = roundSerial),
        arrangement = null,
    )
}
