package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.tile

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

/** 驗證捨牌要等真的落到牌河才算落定。 */
class DiscardSettlementStateTest {
    private val table = Uuid.random()
    private var match = Uuid.random()
    private val earlier = Uuid.random()
    private val discarded = Uuid.random()
    private val state = DiscardSettlementState<String>()
    private val positions = mutableMapOf(earlier to "river", discarded to "hand")
    private val moving = mutableSetOf<Uuid>()

    /**
     * 以目前的位置與移動狀態更新。
     *
     * @param discards 目前在牌河紀錄中的牌。
     */
    private fun update(vararg discards: Uuid) = state.update(table, match, discards.toSet(), positions::get) { it in moving }

    /** 第一次看到這張桌子時，已經在牌河的牌都算落定，例如剛進入或重新連線。 */
    @Test
    fun `discards already in the river on first sight are settled`() {
        update(earlier)

        assertTrue(state.isSettled(table, match, earlier))
    }

    /** 還沒判斷過的牌不算落定，例如桌況剛更新、下一次更新還沒到。 */
    @Test
    fun `a discard not yet seen by an update is not settled`() {
        update(earlier)

        assertFalse(state.isSettled(table, match, discarded))
    }

    /** 剛打出、還停在手牌位置的牌不算落定。 */
    @Test
    fun `a new discard still in the hand is not settled`() {
        update(earlier)
        update(earlier, discarded)
        update(earlier, discarded)

        assertFalse(state.isSettled(table, match, discarded))
        assertTrue(state.isSettled(table, match, earlier))
    }

    /** 開始移動後仍不算落定，停下來之後才算。 */
    @Test
    fun `a new discard settles once its motion ends`() {
        update(earlier)
        update(earlier, discarded)
        positions[discarded] = "river"
        moving += discarded
        update(earlier, discarded)
        assertFalse(state.isSettled(table, match, discarded))

        moving -= discarded
        update(earlier, discarded)
        assertTrue(state.isSettled(table, match, discarded))
    }

    /** 第一次看到時已經在移動，位置不會再變。停下來後就算落定。 */
    @Test
    fun `a discard first seen while moving settles when it stops`() {
        update(earlier)
        positions[discarded] = "river"
        moving += discarded
        update(earlier, discarded)
        assertFalse(state.isSettled(table, match, discarded))

        moving -= discarded
        update(earlier, discarded)
        assertTrue(state.isSettled(table, match, discarded))
    }

    /** 沒有動畫、直接移到牌河的牌，位置改變後就算落定。 */
    @Test
    fun `a discard moved without motion settles once its position changes`() {
        update(earlier)
        update(earlier, discarded)
        positions[discarded] = "river"
        update(earlier, discarded)

        assertTrue(state.isSettled(table, match, discarded))
    }

    /** 牌實體還不在世界中時保持未落定，出現後才開始判斷。 */
    @Test
    fun `a discard without a loaded tile stays unsettled`() {
        positions.remove(discarded)
        update(earlier)
        update(earlier, discarded)

        assertFalse(state.isSettled(table, match, discarded))
    }

    /** 沒有追蹤過或已經不再有對局的桌子，牌都不算落定。 */
    @Test
    fun `untracked tables report nothing as settled`() {
        assertFalse(state.isSettled(table, match, earlier))

        update(earlier)
        state.retainTables(emptySet())

        assertFalse(state.isSettled(table, match, earlier))
    }

    /** 同一張桌子換成另一場時，比照第一次看到：新場已經在牌河的牌算落定，例如收到已有捨牌的新場。 */
    @Test
    fun `a replacement match is treated as first sight`() {
        update(earlier)
        match = Uuid.random()
        assertFalse(state.isSettled(table, match, earlier))
        update(earlier, discarded)

        assertTrue(state.isSettled(table, match, earlier))
        assertTrue(state.isSettled(table, match, discarded))
    }

    /** 舊場還沒落定的牌不帶到新場：新場之後才打出、識別碼相同的牌，以新場看到的位置重新判斷。 */
    @Test
    fun `a replacement match does not inherit pending discards`() {
        update(earlier)
        update(earlier, discarded)
        assertFalse(state.isSettled(table, match, discarded))
        val oldMatch = match

        match = Uuid.random()
        update()
        positions[discarded] = "new hand"
        update(discarded)

        assertFalse(state.isSettled(table, match, discarded))
        assertFalse(state.isSettled(table, oldMatch, discarded))
        positions[discarded] = "river"
        update(discarded)
        assertTrue(state.isSettled(table, match, discarded))
    }
}
