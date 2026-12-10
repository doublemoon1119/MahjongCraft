package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.character

import net.minecraft.world.phys.Vec3
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

/** 驗證短暫公開注視在換局、鳴走及到期時失效。 */
class AiCharacterDiscardLookTest {
    /** 牌河不再有該牌時，不能繼續注視原本的位置。 */
    @Test
    fun `discard removed by a claim or new round invalidates its look target`() {
        val matchId = Uuid.random()
        val tileId = Uuid.random()
        val look = AiCharacterDiscardLook(matchId, tileId, Vec3(1.0, 2.0, 3.0), 16L)
        assertTrue(look.isCurrent(5L, matchId, setOf(tileId)))
        assertFalse(look.isCurrent(5L, matchId, emptySet()))
        assertFalse(look.isCurrent(5L, matchId, setOf(Uuid.random())))
    }

    /** 牌仍在牌河時，也只短暫注視，不永久搶占目前行動者的目標。 */
    @Test
    fun `discard look expires even while the public tile remains`() {
        val matchId = Uuid.random()
        val tileId = Uuid.random()
        val look = AiCharacterDiscardLook(matchId, tileId, Vec3(1.0, 2.0, 3.0), 16L)
        assertTrue(look.isCurrent(16L, matchId, setOf(tileId)))
        assertFalse(look.isCurrent(17L, matchId, setOf(tileId)))
    }

    /** 同一個種子開的新場有相同的牌張 UUID，舊場的注視目標不沿用。 */
    @Test
    fun `discard look of another match is not current`() {
        val tileId = Uuid.random()
        val look = AiCharacterDiscardLook(Uuid.random(), tileId, Vec3(1.0, 2.0, 3.0), 16L)
        assertFalse(look.isCurrent(5L, Uuid.random(), setOf(tileId)))
    }
}
