package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.table

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

/** [ActiveDiceRolls] 的登記、無效與 session 範圍。 */
class ActiveDiceRollsTest {
    private val venue = Uuid.random()
    private val match = Uuid.random()
    private val matches = mutableMapOf(venue to match)

    /** 登記後有效，改為無效後不再有效；正式與預覽的投擲各自登記。 */
    @Test
    fun `registered rolls stay active until invalidated`() {
        val rolls = ActiveDiceRolls { matches[it] }
        val formal = Uuid.random()
        val preview = rolls.registerPreview { it }

        rolls.registerFormal(formal, venue, match)
        assertTrue(rolls.isActive(formal))
        assertTrue(rolls.isActive(preview))

        rolls.invalidate(formal)
        rolls.invalidate(preview)
        assertFalse(rolls.isActive(formal))
        assertFalse(rolls.isActive(preview))
    }

    /** 清除開局狀態時正式投擲全部無效，預覽的投擲不受影響。 */
    @Test
    fun `invalidating formal rolls spares previews`() {
        val rolls = ActiveDiceRolls { matches[it] }
        val formal = List(2) { Uuid.random() }.onEach { rolls.registerFormal(it, venue, match) }
        val preview = rolls.registerPreview { it }

        rolls.invalidateFormal()

        assertTrue(formal.none(rolls::isActive))
        assertTrue(rolls.isActive(preview))
    }

    /** 預覽設定失敗時移除這次登記；別次預覽的登記不受影響。 */
    @Test
    fun `a failed preview setup undoes only its own registration`() {
        val rolls = ActiveDiceRolls { matches[it] }
        val first = rolls.registerPreview { it }
        var failed: Uuid? = null

        val failure = assertFailsWith<IllegalStateException> {
            rolls.registerPreview { rollKey ->
                failed = rollKey
                error("spawn failed")
            }
        }

        assertEquals("spawn failed", failure.message)
        assertFalse(rolls.isActive(checkNotNull(failed)))
        assertTrue(rolls.isActive(first))
    }

    /** 新的 session 是新的一份：舊 session 的投擲在新 session 一律無效，即使新 session 已登記其他投擲。 */
    @Test
    fun `a new session does not know rolls of the previous one`() {
        val oldSession = ActiveDiceRolls { matches[it] }
        val oldRoll = Uuid.random().also { oldSession.registerFormal(it, venue, match) }
        val newSession = ActiveDiceRolls { matches[it] }
        val newRoll = Uuid.random().also { newSession.registerFormal(it, venue, match) }

        assertFalse(newSession.isActive(oldRoll))
        assertTrue(newSession.isActive(newRoll))
    }

    /** 正式投擲只在所屬場次仍是場地目前的場次時有效：換場或回到等待室後立即無效；預覽不受影響。 */
    @Test
    fun `a formal roll is active only while its match is current`() {
        val rolls = ActiveDiceRolls { matches[it] }
        val roll = Uuid.random().also { rolls.registerFormal(it, venue, match) }
        val preview = rolls.registerPreview { it }

        matches[venue] = Uuid.random()
        assertFalse(rolls.isActive(roll))
        assertTrue(rolls.isActive(preview))
        matches.remove(venue)
        assertFalse(rolls.isActive(roll))
        matches[venue] = match
        assertTrue(rolls.isActive(roll))
    }

    /** 明確作廢正式投擲時記下場地，取出一次後清空；預覽與沒有登記的投擲不記。 */
    @Test
    fun `explicit formal retirements are drained once`() {
        val rolls = ActiveDiceRolls { matches[it] }
        val other = Uuid.random()
        val roll = Uuid.random().also { rolls.registerFormal(it, venue, match) }
        Uuid.random().also { rolls.registerFormal(it, other, Uuid.random()) }
        rolls.invalidate(rolls.registerPreview { it })
        rolls.invalidate(Uuid.random())
        assertEquals(emptySet(), rolls.drainRetiredVenues())

        rolls.invalidate(roll)
        assertEquals(setOf(venue), rolls.drainRetiredVenues())
        rolls.invalidateFormal()
        assertEquals(setOf(other), rolls.drainRetiredVenues())
        assertEquals(emptySet(), rolls.drainRetiredVenues())
    }
}
