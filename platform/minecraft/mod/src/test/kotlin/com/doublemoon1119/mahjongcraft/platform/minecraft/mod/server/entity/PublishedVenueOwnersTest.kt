package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.entity

import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateSnapshot
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.ManagedOwnershipFixtures
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.adoption.PublishedVenueOwners
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

/** 已發布狀態中各場地擁有者的比對。 */
class PublishedVenueOwnersTest {
    private val owners = PublishedVenueOwners()

    /** 還沒記下狀態、或同一份狀態：沒有改變。 */
    @Test
    fun `no change before a reset or for the same snapshot`() {
        val snapshot = ManagedOwnershipFixtures.snapshot(game = ManagedOwnershipFixtures.game())

        assertTrue(owners.changedSince(snapshot).isEmpty())
        assertTrue(owners.changedSince(snapshot).isEmpty())
    }

    /** 換場、對局結束、開局與房間出現或消失都回報場地；別的欄位不同但擁有者相同的場地不回報。 */
    @Test
    fun `venues whose match or room changed are reported`() {
        val kept = ManagedOwnershipFixtures.game()
        val ended = ManagedOwnershipFixtures.game()
        val replaced = ManagedOwnershipFixtures.game()
        val room = ManagedOwnershipFixtures.room()
        val opened = ManagedOwnershipFixtures.game()
        owners.reset(AuthoritativeStateSnapshot(games = listOf(kept, ended, replaced).associateBy { it.id }, rooms = mapOf(room.id to room)))

        val next = AuthoritativeStateSnapshot(
            games = listOf(kept, opened, replaced.copy(matchId = Uuid.random())).associateBy { it.id },
            gameRevisions = mapOf(kept.id to 1L),
        )

        assertEquals(setOf(ended.id, replaced.id, room.id, opened.id), owners.changedSince(next))
        assertTrue(owners.changedSince(next).isEmpty())
    }
}
