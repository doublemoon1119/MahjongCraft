package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.tile.SyncedUuidCache
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.uuid.Uuid

/** [SyncedUuidCache] 解析同步字串的測試。 */
class SyncedUuidCacheTest {
    /** 同步字串改變時跟著改變，空字串與格式錯誤時為 null。 */
    @Test
    fun `test cache follows the synced string`() {
        val cache = SyncedUuidCache()
        val first = Uuid.random()
        val second = Uuid.random()

        assertNull(cache.of(""))
        assertEquals(first, cache.of(first.toString()))
        assertEquals(first, cache.of(first.toString()))
        assertEquals(second, cache.of(second.toString()))
        assertNull(cache.of("not-a-uuid"))
        assertNull(cache.of(""))
        assertEquals(first, cache.of(first.toString()))
    }
}
