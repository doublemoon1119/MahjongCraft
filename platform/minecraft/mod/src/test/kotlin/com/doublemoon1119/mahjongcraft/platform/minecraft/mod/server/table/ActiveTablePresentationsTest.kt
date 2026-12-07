package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

/** 各張桌子目前的表演識別碼。 */
class ActiveTablePresentationsTest {
    /** 同一張桌子在無效之前取得同一個識別碼；不同桌子各自一個。 */
    @Test
    fun `each table keeps one key until it is invalidated`() {
        val active = ActiveTablePresentations()
        val tableId = Uuid.random()
        val otherTableId = Uuid.random()

        val key = active.current(tableId)

        assertEquals(key, active.current(tableId))
        assertNotEquals(key, active.current(otherTableId))
        assertTrue(active.isActive(tableId, key))
        assertFalse(active.isActive(otherTableId, key))
    }

    /** 無效後舊識別碼不再有效，下一次取得新的識別碼；別張桌子不受影響。 */
    @Test
    fun `invalidation replaces only that table's key`() {
        val active = ActiveTablePresentations()
        val tableId = Uuid.random()
        val otherTableId = Uuid.random()
        val key = active.current(tableId)
        val otherKey = active.current(otherTableId)

        active.invalidate(tableId)

        assertFalse(active.isActive(tableId, key))
        val renewed = active.current(tableId)
        assertNotEquals(key, renewed)
        assertTrue(active.isActive(tableId, renewed))
        assertTrue(active.isActive(otherTableId, otherKey))
    }

    /** 還沒取得識別碼的桌子沒有有效的識別碼。 */
    @Test
    fun `a table without a key has no active key`() {
        assertFalse(ActiveTablePresentations().isActive(Uuid.random(), Uuid.random()))
    }
}
