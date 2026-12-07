package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.dice

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

/** [ActiveDiceRolls] 的登記、無效與 session 範圍。 */
class ActiveDiceRollsTest {
    /** 登記後有效，改為無效後不再有效；正式與預覽的投擲各自登記。 */
    @Test
    fun `registered rolls stay active until invalidated`() {
        val rolls = ActiveDiceRolls()
        val formal = Uuid.random()
        val preview = rolls.registerPreview { it }

        rolls.registerFormal(formal)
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
        val rolls = ActiveDiceRolls()
        val formal = List(2) { Uuid.random() }.onEach(rolls::registerFormal)
        val preview = rolls.registerPreview { it }

        rolls.invalidateFormal()

        assertTrue(formal.none(rolls::isActive))
        assertTrue(rolls.isActive(preview))
    }

    /** 預覽設定失敗時移除這次登記；別次預覽的登記不受影響。 */
    @Test
    fun `a failed preview setup undoes only its own registration`() {
        val rolls = ActiveDiceRolls()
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
        val oldSession = ActiveDiceRolls()
        val oldRoll = Uuid.random().also(oldSession::registerFormal)
        val newSession = ActiveDiceRolls()
        val newRoll = Uuid.random().also(newSession::registerFormal)

        assertFalse(newSession.isActive(oldRoll))
        assertTrue(newSession.isActive(newRoll))
    }
}
