package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.game

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.uuid.Uuid

/** 決策提示以邏輯牌識別碼加場地與場次對應牌的規則。 */
class DecisionPromptTileIdsTest {
    private val venue = Uuid.random()
    private val match = Uuid.random()
    private val logical = Uuid.random()
    private val entity = Uuid.random()

    private fun managed(tableId: Uuid = venue, matchId: Uuid? = match, venueMatchId: Uuid? = match) = promptTileIdOf(
        venueId = venue,
        venueMatchId = venueMatchId,
        managedByGame = true,
        tableId = tableId,
        matchId = matchId,
        logicalTileId = logical,
        entityId = entity,
    )

    /** 提示所在桌子這一場的牌，以邏輯牌識別碼對應，不用實體 UUID。 */
    @Test
    fun `a tile of the prompt's table and match maps to its logical id`() {
        assertEquals(logical.toString(), managed())
    }

    /** 隔壁桌同一個邏輯牌識別碼的牌不對應提示。 */
    @Test
    fun `a neighbouring table's tile does not map`() {
        assertNull(managed(tableId = Uuid.random()))
    }

    /** 同一張桌子上一場留下的牌不對應提示。 */
    @Test
    fun `a previous match's tile does not map`() {
        assertNull(managed(matchId = Uuid.random()))
        assertNull(managed(venueMatchId = null))
    }

    /** debug 決策預覽的場地沒有對局，自由放置的牌以實體 UUID 對應；場地有對局時自由放置的牌不對應。 */
    @Test
    fun `a free tile maps by entity id only without a match`() {
        fun free(venueMatchId: Uuid?) = promptTileIdOf(venue, venueMatchId, managedByGame = false, tableId = null, matchId = null, logicalTileId = null, entityId = entity)

        assertEquals(entity.toString(), free(venueMatchId = null))
        assertNull(free(venueMatchId = match))
    }
}
