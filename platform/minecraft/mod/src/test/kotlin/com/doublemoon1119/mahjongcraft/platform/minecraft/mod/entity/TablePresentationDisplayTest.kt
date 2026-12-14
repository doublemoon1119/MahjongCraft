package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.ActiveTablePresentations
import net.minecraft.nbt.CompoundTag
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.uuid.Uuid

/** 一次性桌上表演的確認規則與存檔欄位。 */
class TablePresentationDisplayTest {
    /** 識別碼仍是桌子目前的識別碼且未到截止時間：確認。 */
    @Test
    fun `a current key before its deadline is confirmed`() {
        val active = ActiveTablePresentations { null }
        val tableId = Uuid.random()
        val key = active.previewKey(tableId)

        assertEquals(DisplayVerdict.Confirm, verdict(tableId, key, deadline = 100L, gameTime = 99L, active = active))
    }

    /** 識別碼已無效、屬於別張桌子、剛好到截止時間或已過截止時間：移除。 */
    @Test
    fun `an invalid or expired key is discarded`() {
        val active = ActiveTablePresentations { null }
        val tableId = Uuid.random()
        val otherTableId = Uuid.random()
        val key = active.previewKey(tableId)
        active.previewKey(otherTableId)

        assertEquals(DisplayVerdict.Discard, verdict(otherTableId, key, deadline = 100L, gameTime = 0L, active = active))
        assertEquals(DisplayVerdict.Discard, verdict(tableId, key, deadline = 100L, gameTime = 100L, active = active))
        assertEquals(DisplayVerdict.Discard, verdict(tableId, key, deadline = 100L, gameTime = 150L, active = active))
        active.endPreview(tableId)
        assertEquals(DisplayVerdict.Discard, verdict(tableId, key, deadline = 100L, gameTime = 0L, active = active))
    }

    /** 新的 session 是空的：舊存檔裡的識別碼一律移除，即使之後同一張桌子取得了新的識別碼。 */
    @Test
    fun `a key loaded into a new session is discarded`() {
        val tableId = Uuid.random()
        val savedKey = ActiveTablePresentations { null }.previewKey(tableId)
        val newSession = ActiveTablePresentations { null }

        assertEquals(DisplayVerdict.Discard, verdict(tableId, savedKey, deadline = 100L, gameTime = 0L, active = newSession))
        newSession.previewKey(tableId)
        assertEquals(DisplayVerdict.Discard, verdict(tableId, savedKey, deadline = 100L, gameTime = 0L, active = newSession))
    }

    /** 缺少桌子、識別碼或截止時間時一律移除。 */
    @Test
    fun `missing data is discarded`() {
        val active = ActiveTablePresentations { null }
        val tableId = Uuid.random()
        val key = active.previewKey(tableId)

        assertEquals(DisplayVerdict.Discard, verdict(null, key, deadline = 100L, gameTime = 0L, active = active))
        assertEquals(DisplayVerdict.Discard, verdict(tableId, null, deadline = 100L, gameTime = 0L, active = active))
        assertEquals(DisplayVerdict.Discard, verdict(tableId, key, deadline = null, gameTime = 0L, active = active))
    }

    /** 世界服務無法取得時等待；到了截止時間照樣移除。 */
    @Test
    fun `without world services the entity waits until its deadline`() {
        val tableId = Uuid.random()
        val key = Uuid.random()

        assertEquals(DisplayVerdict.Wait, verdict(tableId, key, deadline = 100L, gameTime = 99L, active = null))
        assertEquals(DisplayVerdict.Discard, verdict(tableId, key, deadline = 100L, gameTime = 100L, active = null))
    }

    /** 識別碼寫入後讀回同一個；沒有、清除或損壞時讀到 null。 */
    @Test
    fun `the presentation key round-trips through the save data`() {
        val key = Uuid.random()
        val nbt = CompoundTag()

        assertNull(TablePresentationDisplay.readKey(nbt))
        TablePresentationDisplay.writeKey(nbt, key)
        assertEquals(key, TablePresentationDisplay.readKey(nbt))
        TablePresentationDisplay.writeKey(nbt, null)
        assertNull(TablePresentationDisplay.readKey(nbt))
        nbt.putString("TablePresentationKey", "not-a-uuid")
        assertNull(TablePresentationDisplay.readKey(nbt))
        nbt.putInt("TablePresentationKey", 1)
        assertNull(TablePresentationDisplay.readKey(nbt))
    }

    /** 讀檔後等待接手判斷的識別碼，截止時間到了也等待；接手後照截止時間移除，捨棄後移除。 */
    @Test
    fun `a candidate key waits past its deadline until the decision`() {
        val tableId = Uuid.random()
        val matchId = Uuid.random()
        val key = Uuid.random()
        val active = ActiveTablePresentations { matchId }
        active.importCandidate(tableId, matchId, key)

        assertEquals(DisplayVerdict.Wait, verdict(tableId, key, deadline = 10, gameTime = 20, active = active))
        assertEquals(DisplayVerdict.Wait, verdict(tableId, key, deadline = 30, gameTime = 20, active = active))
        active.adoptCandidate(tableId)
        assertEquals(DisplayVerdict.Discard, verdict(tableId, key, deadline = 10, gameTime = 20, active = active))
        assertEquals(DisplayVerdict.Confirm, verdict(tableId, key, deadline = 30, gameTime = 20, active = active))
    }

    private fun verdict(tableId: Uuid?, key: Uuid?, deadline: Long?, gameTime: Long, active: ActiveTablePresentations?): DisplayVerdict = TablePresentationDisplay.verdict(tableId = tableId, key = key, deadlineGameTime = deadline, gameTime = gameTime, active = active)
}
