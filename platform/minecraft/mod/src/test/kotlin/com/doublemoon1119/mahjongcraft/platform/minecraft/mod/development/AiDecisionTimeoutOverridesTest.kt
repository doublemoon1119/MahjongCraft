package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.development

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlin.uuid.Uuid

/** [AiDecisionTimeoutOverrides]：依對局的上限優先，其次是對所有對局的上限，關閉登記之後改回。 */
class AiDecisionTimeoutOverridesTest {
    private val overrides = AiDecisionTimeoutOverrides()
    private val game = Uuid.random()
    private val other = Uuid.random()
    private val default = 5.seconds

    /** 對所有對局的上限用在沒有自己上限的對局；關閉之後改回執行器的上限。 */
    @Test
    fun `an override for every game applies until closed`() {
        val registration = overrides.overrideAll(Duration.INFINITE)
        overrides.override(game, 1.seconds).use {
            assertEquals(expected = 1.seconds, actual = overrides.timeout(game, default))
            assertEquals(expected = Duration.INFINITE, actual = overrides.timeout(other, default))
        }
        registration.close()
        assertEquals(expected = default, actual = overrides.timeout(other, default))
    }

    /** 同時只能有一個對所有對局的上限；舊的登記關閉不影響新的登記。 */
    @Test
    fun `only one override for every game is active`() {
        val first = overrides.overrideAll(Duration.INFINITE)
        assertFailsWith<IllegalStateException> { overrides.overrideAll(Duration.INFINITE) }
        first.close()
        val second = overrides.overrideAll(2.seconds)
        first.close()
        assertEquals(expected = 2.seconds, actual = overrides.timeout(other, default))
        second.close()
    }
}
