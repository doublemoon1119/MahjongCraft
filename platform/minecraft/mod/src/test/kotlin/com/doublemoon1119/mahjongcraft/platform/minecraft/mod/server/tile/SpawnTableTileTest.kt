package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.tile

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.ManagedOwnership
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** [isStaleOccupant] 決定佔用同一個 UUID 的牌是否讓位的測試。 */
class SpawnTableTileTest {
    /** 受管理、擁有者已不在場地的舊牌讓位。 */
    @Test
    fun `test managed tile of a gone owner makes way`() {
        assertTrue(isStaleOccupant(managedByGame = true) { ManagedOwnership.GONE })
    }

    /** 目前場次的牌與擁有者無法判斷的牌保留。 */
    @Test
    fun `test managed tile of a current or unknown owner stays`() {
        assertFalse(isStaleOccupant(managedByGame = true) { ManagedOwnership.CURRENT })
        assertFalse(isStaleOccupant(managedByGame = true) { ManagedOwnership.UNKNOWN })
    }

    /** 自由放置的牌保留，也不判斷擁有者。 */
    @Test
    fun `test free tile stays without an ownership check`() {
        assertFalse(isStaleOccupant(managedByGame = false) { error("A free tile has no owner to judge") })
    }
}
