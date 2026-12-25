package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.adoption

import com.doublemoon1119.mahjongcraft.logic.table.TilePose
import com.doublemoon1119.mahjongcraft.logic.tile.component.TileRegion
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.ManagedOwnershipFixtures
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.tile.ManagedTileEntityIds
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.placement.ArrangedTile
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.placement.MahjongTileWallPlacement
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.placement.TileRowKey
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.uuid.Uuid

/** [TableAdoption.mismatch]：存檔時桌上呈現的內容與目前的對局不一致的原因。 */
class TableAdoptionMatchTest {
    private val game = ManagedOwnershipFixtures.game()
    private val tiles = List(3) { index ->
        ArrangedTile(Uuid.random(), TileRowKey(TileRegion.WALL, null, null), index, MahjongTileWallPlacement(0.0, 0.0, 0.0, 0f), TilePose.FACE_DOWN)
    }
    private val cohort = tiles.mapTo(HashSet()) { ManagedTileEntityIds.entityId(game.matchId, it.tileId) }
    private val presented = PresentedTableRecord(game.matchId, game.openingGeneration, "saved", tiles, presentationKey = null)

    /** 同一場、同一開局、桌況的保存內容相同、每張牌的實體都在名單內時一致。 */
    @Test
    fun `the same presented table matches`() {
        assertNull(TableAdoption.mismatch(presented, game, "saved", cohort))
    }

    /** 存檔時與現在都沒有對局時一致；只有一邊有對局時不一致。 */
    @Test
    fun `presence of a game must agree`() {
        assertNull(TableAdoption.mismatch(null, null, null, emptySet()))
        assertNotNull(TableAdoption.mismatch(presented, null, null, cohort))
        assertNotNull(TableAdoption.mismatch(null, game, "saved", cohort))
    }

    /** 換了場次、開局或桌況時不一致。 */
    @Test
    fun `another match, opening or table state does not match`() {
        assertNotNull(TableAdoption.mismatch(presented.copy(matchId = Uuid.random()), game, "saved", cohort))
        assertNotNull(TableAdoption.mismatch(presented.copy(openingGeneration = game.openingGeneration + 1), game, "saved", cohort))
        assertEquals(TableAdoption.TABLE_STATE_DIFFERS, TableAdoption.mismatch(presented, game, "current", cohort))
    }

    /** 重擺桌面時只沿用同一場同一開局的擺放。桌況不同或缺少牌的實體不影響。 */
    @Test
    fun `a rebuilt table reuses the saved arrangement of the same opening only`() {
        assertEquals(tiles.associateBy { it.tileId }, presented.arrangementFor(game))
        assertNull(presented.copy(matchId = Uuid.random()).arrangementFor(game))
        assertNull(presented.copy(openingGeneration = game.openingGeneration + 1).arrangementFor(game))
        assertNull(presented.copy(arrangement = null).arrangementFor(game))
    }

    /** 缺少擺放，或有牌的實體不在保存名單內時不一致。 */
    @Test
    fun `missing arrangement or tile entities do not match`() {
        assertNotNull(TableAdoption.mismatch(presented.copy(arrangement = null), game, "saved", cohort))
        assertNotNull(TableAdoption.mismatch(presented, game, "saved", cohort - cohort.first()))
    }
}
