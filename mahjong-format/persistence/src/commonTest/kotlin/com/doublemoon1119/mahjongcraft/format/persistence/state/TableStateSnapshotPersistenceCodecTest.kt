package com.doublemoon1119.mahjongcraft.format.persistence.state

import com.doublemoon1119.mahjongcraft.rules.riichi.logic.component.RiichiDiscardPile
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiRuleConfig
import com.doublemoon1119.mahjongcraft.rules.riichi.testing.FakeRiichiTableStateFactory
import com.doublemoon1119.mahjongcraft.rules.testing.bundledPersistenceRegistries
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals

/** 一份桌況的保存內容。 */
class TableStateSnapshotPersistenceCodecTest {
    private val codec = TableStateSnapshotPersistenceCodec(bundledPersistenceRegistries())

    private fun state() = FakeRiichiTableStateFactory.create(config = RiichiRuleConfig()).let { initial ->
        initial.copy(players = initial.players.map { it.copy(discardPile = RiichiDiscardPile()) })
    }

    /** 同一份桌況每次寫出的內容相同，讀檔後可以直接比較內容。 */
    @Test
    fun `the same state always encodes to the same content`() {
        val state = state()

        assertEquals(codec.encode(state), codec.encode(state))
        assertEquals(codec.encode(state), codec.encode(state.copy()))
    }

    /** 不同的桌況寫出不同的內容。 */
    @Test
    fun `a different state encodes to different content`() {
        val state = state()

        assertNotEquals(codec.encode(state), codec.encode(state.copy(roundSerial = state.roundSerial + 1)))
    }
}
