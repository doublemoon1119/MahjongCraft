package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

/** 各張桌子各場次的表演識別碼。 */
class ActiveTablePresentationsTest {
    private val matches = mutableMapOf<Uuid, Uuid>()
    private val active = ActiveTablePresentations { tableId -> matches[tableId] }
    private val tableId = Uuid.random()
    private val otherTableId = Uuid.random()

    /** 同一場在無效之前取得同一個識別碼；不同桌子各自一個。 */
    @Test
    fun `each match keeps one key until it is invalidated`() {
        val match = Uuid.random().also { matches[tableId] = it }
        matches[otherTableId] = Uuid.random()

        val key = assertNotNull(active.admit(tableId, match))

        assertEquals(key, active.admit(tableId, match))
        assertEquals(key, active.current(tableId))
        assertNotEquals(key, active.current(otherTableId))
        assertTrue(active.isActive(tableId, key))
        assertFalse(active.isActive(otherTableId, key))
    }

    /** 場地目前不是這一場時不發識別碼：晚到的舊場工作不生成表演，也不影響新的一場。 */
    @Test
    fun `a match that is not current is not admitted`() {
        val current = Uuid.random().also { matches[tableId] = it }
        val currentKey = assertNotNull(active.admit(tableId, current))

        assertNull(active.admit(tableId, Uuid.random()))
        assertTrue(active.isActive(tableId, currentKey))
        matches.remove(tableId)
        assertNull(active.admit(tableId, current))
        assertNull(active.current(tableId))
    }

    /** 換場後舊場的識別碼立即無效，不必等修剪；新的一場取得自己的識別碼。 */
    @Test
    fun `a replaced match's key is inactive at once`() {
        val first = Uuid.random().also { matches[tableId] = it }
        val firstKey = assertNotNull(active.admit(tableId, first))

        val second = Uuid.random().also { matches[tableId] = it }

        assertFalse(active.isActive(tableId, firstKey))
        val secondKey = assertNotNull(active.admit(tableId, second))
        assertNotEquals(firstKey, secondKey)
        assertTrue(active.isActive(tableId, secondKey))
        matches[tableId] = first
        assertFalse(active.isActive(tableId, firstKey), "the replaced match's record is pruned when the next match is admitted")
    }

    /** 作廢只換掉那一場的識別碼；別張桌子不受影響。 */
    @Test
    fun `invalidation replaces only that match's key`() {
        val match = Uuid.random().also { matches[tableId] = it }
        val otherMatch = Uuid.random().also { matches[otherTableId] = it }
        val key = assertNotNull(active.admit(tableId, match))
        val otherKey = assertNotNull(active.admit(otherTableId, otherMatch))

        active.invalidate(tableId, match)

        assertFalse(active.isActive(tableId, key))
        val renewed = assertNotNull(active.admit(tableId, match))
        assertNotEquals(key, renewed)
        assertTrue(active.isActive(tableId, renewed))
        assertTrue(active.isActive(otherTableId, otherKey))
    }

    /** 修剪只移除不屬於目前場次的紀錄；目前這一場的識別碼不變。 */
    @Test
    fun `pruning keeps the current match's key`() {
        val match = Uuid.random().also { matches[tableId] = it }
        val key = assertNotNull(active.admit(tableId, match))

        active.prune(tableId)

        assertTrue(active.isActive(tableId, key))
        matches.remove(tableId)
        active.prune(tableId)
        matches[tableId] = match
        assertFalse(active.isActive(tableId, key), "a room has no match, so pruning removes every record")
    }

    /** 桌子消失時移除全部紀錄，包括目前這一場與預覽的。 */
    @Test
    fun `removing a venue drops its current and preview keys`() {
        val match = Uuid.random().also { matches[tableId] = it }
        val key = assertNotNull(active.admit(tableId, match))
        val preview = active.previewKey(otherTableId)

        active.removeVenue(tableId)
        active.removeVenue(otherTableId)

        assertFalse(active.isActive(tableId, key))
        assertFalse(active.isActive(otherTableId, preview))
    }

    /** 沒有對局的展示桌以預覽識別碼顯示，直到預覽結束。 */
    @Test
    fun `a preview key is active until the preview ends`() {
        val key = active.previewKey(tableId)

        assertEquals(key, active.previewKey(tableId))
        assertTrue(active.isActive(tableId, key))
        active.endPreview(tableId)
        assertFalse(active.isActive(tableId, key))
    }

    /** 只有預覽尚未結束的展示桌算是預覽；有對局的桌子不算。 */
    @Test
    fun `only a table with an ongoing preview is a preview`() {
        matches[otherTableId] = Uuid.random()
        assertNotNull(active.current(otherTableId))
        assertFalse(active.isPreview(tableId))

        active.previewKey(tableId)
        assertTrue(active.isPreview(tableId))
        assertFalse(active.isPreview(otherTableId))
        active.endPreview(tableId)
        assertFalse(active.isPreview(tableId))
    }

    /** 明確作廢、移除桌子或結束預覽時記下桌子，取出一次後清空；修剪與沒有紀錄的作廢不記。 */
    @Test
    fun `explicit retirements are drained once`() {
        val match = Uuid.random().also { matches[tableId] = it }
        assertNotNull(active.admit(tableId, match))
        val previewTable = Uuid.random()
        active.previewKey(previewTable)
        active.prune(tableId)
        active.invalidate(otherTableId, Uuid.random())
        assertEquals(emptySet(), active.drainRetiredVenues())

        active.invalidate(tableId, match)
        active.endPreview(previewTable)

        assertEquals(setOf(tableId, previewTable), active.drainRetiredVenues())
        assertEquals(emptySet(), active.drainRetiredVenues())
        assertNotNull(active.admit(tableId, match))
        active.removeVenue(tableId)
        active.removeVenue(otherTableId)
        assertEquals(setOf(tableId), active.drainRetiredVenues())
    }

    /** 還沒取得識別碼的桌子沒有有效的識別碼。 */
    @Test
    fun `a table without a key has no active key`() {
        matches[tableId] = Uuid.random()

        assertFalse(active.isActive(tableId, Uuid.random()))
    }

    /** 讀檔得到的識別碼在接手判斷之前只是候選：等待，不算有效；接手且仍是同一場時生效。 */
    @Test
    fun `an imported key waits and becomes active once adopted`() {
        val match = Uuid.random().also { matches[tableId] = it }
        val key = Uuid.random()

        active.importCandidate(tableId, match, key)

        assertTrue(active.isCandidate(tableId, key))
        assertFalse(active.isActive(tableId, key))
        assertTrue(active.adoptCandidate(tableId))
        assertFalse(active.isCandidate(tableId, key))
        assertTrue(active.isActive(tableId, key))
        assertEquals(key, active.existing(tableId, match))
        assertEquals(key, active.admit(tableId, match))
    }

    /** 改為重建時捨棄候選；接手時已換場也不生效。兩者都排入場地的重新判斷。 */
    @Test
    fun `a dropped or outdated candidate never becomes active`() {
        val match = Uuid.random().also { matches[tableId] = it }
        val dropped = Uuid.random()
        active.importCandidate(tableId, match, dropped)

        active.dropCandidate(tableId)

        assertFalse(active.isCandidate(tableId, dropped))
        assertFalse(active.isActive(tableId, dropped))
        assertEquals(setOf(tableId), active.drainRetiredVenues())

        val outdated = Uuid.random()
        active.importCandidate(tableId, Uuid.random(), outdated)
        assertFalse(active.adoptCandidate(tableId))
        assertFalse(active.isActive(tableId, outdated))
        assertEquals(setOf(tableId), active.drainRetiredVenues())
    }
}
