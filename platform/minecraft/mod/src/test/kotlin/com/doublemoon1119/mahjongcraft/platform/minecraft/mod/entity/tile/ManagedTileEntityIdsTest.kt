package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.tile

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.uuid.Uuid

/** 受管理牌實體 UUID 導出規則的測試。 */
class ManagedTileEntityIdsTest {
    private val matchId = Uuid.parse("00000000-0000-0000-0000-000000000001")
    private val tileId = Uuid.parse("00000000-0000-0000-0000-000000000002")

    /** 導出規則固定：存檔裡的牌重新載入後，以同一場與同一張牌導出的 UUID 仍找得到它。 */
    @Test
    fun `entity id derivation is pinned`() {
        assertEquals(Uuid.parse("546ea367-2d87-32ba-89a8-901c1c72e87e"), ManagedTileEntityIds.entityId(matchId, tileId))
    }

    /** 不同場次使用相同邏輯牌識別碼時，實體 UUID 不同。 */
    @Test
    fun `entity id differs across matches`() {
        val otherMatch = Uuid.parse("00000000-0000-0000-0000-000000000003")

        assertNotEquals(ManagedTileEntityIds.entityId(matchId, tileId), ManagedTileEntityIds.entityId(otherMatch, tileId))
    }

    /** 實體 UUID 不等於邏輯牌識別碼，也不因場次與牌對調而相同。 */
    @Test
    fun `entity id is not the logical tile id`() {
        val entityId = ManagedTileEntityIds.entityId(matchId, tileId)

        assertNotEquals(tileId, entityId)
        assertNotEquals(entityId, ManagedTileEntityIds.entityId(tileId, matchId))
    }
}
