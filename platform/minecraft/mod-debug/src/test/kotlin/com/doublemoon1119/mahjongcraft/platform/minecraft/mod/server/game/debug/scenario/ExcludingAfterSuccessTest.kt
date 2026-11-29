package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.scenario

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.GameEventExclusions
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

/** 驗證除錯情境只在建立成功後才把原對局排除在事件派送之外。 */
class ExcludingAfterSuccessTest {
    /** 建立失敗時原對局不被排除，後續事件照常派送。 */
    @Test
    fun `a failed build leaves the match dispatching events`() {
        val exclusions = GameEventExclusions()
        val matchId = Uuid.random()

        assertFailsWith<IllegalArgumentException> {
            excludingAfterSuccess(matchId = matchId, exclusions = exclusions) { throw IllegalArgumentException("roundSerial out of range") }
        }

        assertFalse(exclusions.contains(matchId))
    }

    /** 建立成功時回傳結果，並排除原對局。 */
    @Test
    fun `a successful build excludes the match`() {
        val exclusions = GameEventExclusions()
        val matchId = Uuid.random()

        assertEquals("built", excludingAfterSuccess(matchId = matchId, exclusions = exclusions) { "built" })
        assertTrue(exclusions.contains(matchId))
    }
}
