package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.support

import com.doublemoon1119.mahjongcraft.logic.base.MeldType
import com.doublemoon1119.mahjongcraft.logic.base.RelativeDirection
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.v0.MahjongTableFacing
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.v0.MahjongTableSeatLayout
import com.doublemoon1119.mahjongcraft.platform.minecraft.server.game.debug.support.DebugVirtualTableLayout
import com.doublemoon1119.mahjongcraft.platform.minecraft.server.game.debug.support.DebugVirtualTableLayoutFactory
import com.doublemoon1119.mahjongcraft.platform.minecraft.server.game.debug.support.DebugVirtualTableLayoutFactory.Companion.VIRTUAL_CONTROLLER_FORWARD_BLOCKS
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.layout.MahjongMeldTileGroup
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.layout.MahjongTileTableLayout
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.uuid.Uuid

/** 驗證 debug 虛擬桌的 controller 推算與座位 0 預設格位。 */
class DebugVirtualTableLayoutFactoryTest {
    private val factory = DebugVirtualTableLayoutFactory()

    /** 虛擬 controller 沿玩家朝向前推固定距離，高度與玩家腳下方塊相同。 */
    @Test
    fun `pushes the controller along the player facing`() {
        val expectedOffsets = mapOf(
            MahjongTableFacing.NORTH to (0 to -VIRTUAL_CONTROLLER_FORWARD_BLOCKS),
            MahjongTableFacing.EAST to (VIRTUAL_CONTROLLER_FORWARD_BLOCKS to 0),
            MahjongTableFacing.SOUTH to (0 to VIRTUAL_CONTROLLER_FORWARD_BLOCKS),
            MahjongTableFacing.WEST to (-VIRTUAL_CONTROLLER_FORWARD_BLOCKS to 0),
        )

        expectedOffsets.forEach { (facing, offsets) ->
            val (offsetX, offsetZ) = offsets
            val layout = factory.create(
                playerBlockX = 100,
                playerBlockY = 64,
                playerBlockZ = -40,
                tableFacing = facing,
                seatLayout = MahjongTableSeatLayout.FOUR_PLAYER,
            )

            assertEquals(100 + offsetX, layout.controllerX, "controller x for facing $facing")
            assertEquals(64, layout.controllerY, "controller y for facing $facing")
            assertEquals(-40 + offsetZ, layout.controllerZ, "controller z for facing $facing")
            assertEquals(facing, layout.tableFacing)
        }
    }

    /** 省略座位的手牌格位等同明確指定近側座位。 */
    @Test
    fun `defaults hand placement to the near seat`() {
        val layout = factory.create(
            playerBlockX = 0,
            playerBlockY = 64,
            playerBlockZ = 0,
            tableFacing = MahjongTableFacing.NORTH,
            seatLayout = MahjongTableSeatLayout.FOUR_PLAYER,
        )

        assertEquals(
            expected = layout.handPlacement(
                seatIndex = DebugVirtualTableLayout.DEBUG_SEAT_INDEX,
                handSize = 13,
                tileIndex = 3,
            ),
            actual = layout.handPlacement(handSize = 13, tileIndex = 3),
        )
    }

    /** 加槓格位是碰的三張加上疊在橫置鳴取牌上的第四張。 */
    @Test
    fun `stacks the added kan tile onto the claimed tile`() {
        val layout = factory.create(
            playerBlockX = 0,
            playerBlockY = 64,
            playerBlockZ = 0,
            tableFacing = MahjongTableFacing.NORTH,
            seatLayout = MahjongTableSeatLayout.FOUR_PLAYER,
        )
        val ponPlacements = layout.meldPlacements(type = MeldType.Pon, tileCount = 3)

        val addedKanPlacements = layout.addedKanMeldPlacements(tileCount = 3)

        assertEquals(ponPlacements.size + 1, addedKanPlacements.size)
        assertEquals(ponPlacements, addedKanPlacements.dropLast(1))
        val claimed = ponPlacements[MahjongTileTableLayout.SIDEWAYS_SLOT_ACROSS]
        val added = addedKanPlacements.last()
        assertEquals(claimed.yaw, added.yaw, "the added tile keeps the claimed tile's sideways yaw")
        assertEquals(claimed.x, added.x, TOLERANCE, "the added tile stays aligned along the meld row")
        assertNotEquals(claimed.z, added.z, "the added tile sits deeper than the claimed tile")
    }

    /** 多組副露中的加槓：前三張照碰排，補上的第四張疊在橫置鳴取牌靠桌子中心的一側。 */
    @Test
    fun `places the added kan tile within a list of melds`() {
        val layout = factory.create(
            playerBlockX = 0,
            playerBlockY = 64,
            playerBlockZ = 0,
            tableFacing = MahjongTableFacing.NORTH,
            seatLayout = MahjongTableSeatLayout.FOUR_PLAYER,
        )
        val ponIds = List(3) { Uuid.random() }
        val addedId = Uuid.random()
        val pon = MahjongMeldTileGroup(MeldType.Pon, ponIds, ponIds.first(), RelativeDirection.Across, allTilesFaceDown = false, faceDownTileIds = emptySet())
        val addedKan = pon.copy(type = MeldType.AddedKan, tileIds = ponIds + addedId)

        val ponPlacements = layout.meldPlacements(listOf(pon))
        val addedKanPlacements = layout.meldPlacements(listOf(addedKan))

        assertEquals(ponPlacements, addedKanPlacements - addedId)
        val claimed = ponPlacements.getValue(ponIds.first())
        val added = addedKanPlacements.getValue(addedId)
        assertEquals(claimed.yaw, added.yaw)
        assertEquals(claimed.x, added.x, TOLERANCE)
        assertNotEquals(claimed.z, added.z)
    }

    /** 多組副露的格位依指定座位轉向，與該座位的正面朝向一致。 */
    @Test
    fun `places melds for the requested seat`() {
        val layout = factory.create(
            playerBlockX = 0,
            playerBlockY = 64,
            playerBlockZ = 0,
            tableFacing = MahjongTableFacing.NORTH,
            seatLayout = MahjongTableSeatLayout.FOUR_PLAYER,
        )
        val tileIds = List(3) { Uuid.random() }
        val chi = MahjongMeldTileGroup(MeldType.Chi, tileIds, null, RelativeDirection.Self, allTilesFaceDown = false, faceDownTileIds = emptySet())

        val nearSeat = layout.meldPlacements(listOf(chi))
        val otherSeat = layout.meldPlacements(listOf(chi), seatIndex = 2)

        assertEquals(nearSeat, layout.meldPlacements(listOf(chi), seatIndex = DebugVirtualTableLayout.DEBUG_SEAT_INDEX))
        assertNotEquals(nearSeat, otherSeat)
        otherSeat.values.forEach {
            assertEquals(
                expected = MahjongTileTableLayout.seatYaw(MahjongTableFacing.NORTH, MahjongTableSeatLayout.FOUR_PLAYER, 2),
                actual = it.yaw,
            )
        }
    }

    /** 手牌格位沿牌列前進，相鄰格位不會重疊。 */
    @Test
    fun `spaces adjacent hand tiles apart`() {
        val layout = factory.create(
            playerBlockX = 0,
            playerBlockY = 64,
            playerBlockZ = 0,
            tableFacing = MahjongTableFacing.NORTH,
            seatLayout = MahjongTableSeatLayout.FOUR_PLAYER,
        )

        assertNotEquals(
            illegal = layout.handPlacement(handSize = 13, tileIndex = 0),
            actual = layout.handPlacement(handSize = 13, tileIndex = 1),
        )
    }

    /** 單組副露的格位數量等於該副露的牌數，且彼此不重疊。 */
    @Test
    fun `builds one placement per meld tile`() {
        val layout = factory.create(
            playerBlockX = 0,
            playerBlockY = 64,
            playerBlockZ = 0,
            tableFacing = MahjongTableFacing.SOUTH,
            seatLayout = MahjongTableSeatLayout.FOUR_PLAYER,
        )

        val placements = layout.meldPlacements(type = MeldType.OpenKan, tileCount = 4)

        assertEquals(4, placements.size)
        assertEquals(4, placements.distinct().size)
    }

    private companion object {
        /** 世界座標比對容差。 */
        const val TOLERANCE = 1.0e-6
    }
}
