package com.doublemoon1119.mahjongcraft.format.protocol.model

import com.doublemoon1119.mahjongcraft.format.protocol.command.toDomain
import com.doublemoon1119.mahjongcraft.format.protocol.command.toDto
import com.doublemoon1119.mahjongcraft.format.protocol.conversion.toDomain
import com.doublemoon1119.mahjongcraft.format.protocol.conversion.toDto
import com.doublemoon1119.mahjongcraft.format.protocol.snapshot.toDomain
import com.doublemoon1119.mahjongcraft.format.protocol.snapshot.toDto
import com.doublemoon1119.mahjongcraft.logic.base.GameAction
import com.doublemoon1119.mahjongcraft.logic.base.IdentifiedTile
import com.doublemoon1119.mahjongcraft.logic.base.MeldType
import com.doublemoon1119.mahjongcraft.logic.base.MeldTypeId
import com.doublemoon1119.mahjongcraft.logic.base.RelativeDirection
import com.doublemoon1119.mahjongcraft.logic.base.Tile
import com.doublemoon1119.mahjongcraft.logic.base.TileTypeId
import com.doublemoon1119.mahjongcraft.logic.config.MultiRonPolicy
import com.doublemoon1119.mahjongcraft.logic.config.RonResolution
import com.doublemoon1119.mahjongcraft.logic.table.TilePose
import com.doublemoon1119.mahjongcraft.logic.table.TilePoseState
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.uuid.Uuid

/** 每一種內建的基本值轉成網路資料再還原後都不變，而且不同的值不會轉成同一份網路資料。 */
class BuiltInValueMapperTest {
    /** 三門數牌、七種字牌與擴充牌。 */
    @Test
    fun `every kind of tile survives the round trip`() {
        val tiles = listOf(Tile.Suit.Character, Tile.Suit.Dot, Tile.Suit.Bamboo).flatMap { suit -> (1..9).map { Tile.Numeric(suit, it) } } +
            listOf(Tile.Honor.East, Tile.Honor.South, Tile.Honor.West, Tile.Honor.North, Tile.Honor.Red, Tile.Honor.Green, Tile.Honor.White) +
            Tile.Extension(TileTypeId("example", "custom_tile"))

        assertRoundTrips(tiles, Tile::toDto, TileDto::toDomain)
    }

    /** 牌面與它的識別碼一起還原。 */
    @Test
    fun `an identified tile keeps its id and face`() {
        val tile = IdentifiedTile(Uuid.random(), Tile.Honor.White)

        assertEquals(tile, tile.toDto().toDomain())
    }

    /** 五種內建面子與擴充面子。 */
    @Test
    fun `every kind of meld survives the round trip`() {
        val melds = listOf(MeldType.Chi, MeldType.Pon, MeldType.OpenKan, MeldType.ClosedKan, MeldType.AddedKan, MeldType.Extension(MeldTypeId("example", "custom_meld")))

        assertRoundTrips(melds, MeldType::toDto, MeldTypeDto::toDomain)
    }

    /** 三種槓、四個相對方向、三種牌的姿態。 */
    @Test
    fun `every kan, direction and pose survives the round trip`() {
        assertRoundTrips(GameAction.KanType.entries, { it.toDto() }, { it.toDomain() })
        assertRoundTrips(
            values = listOf(RelativeDirection.Left, RelativeDirection.Across, RelativeDirection.Right, RelativeDirection.Self),
            toDto = { it.toDto() },
            toDomain = { it.toDomain() },
        )
        assertRoundTrips(TilePose.entries.map { TilePoseState(Uuid.random(), it) }, { it.toDto() }, { it.toDomain() })
    }

    /** 雙響與三響各自的處理方式的所有組合。 */
    @Test
    fun `every multi-ron policy survives the round trip`() {
        val policies = RonResolution.entries.flatMap { double -> RonResolution.entries.map { triple -> MultiRonPolicy(double, triple) } }

        assertRoundTrips(policies, MultiRonPolicy::toDto) { it.toDomain() }
    }

    /**
     * 確認每個值都能還原，而且各自轉成不同的網路資料。
     *
     * @param D 領域型別。
     * @param T 網路資料型別。
     * @param values 要檢查的值。
     * @param toDto 轉成網路資料。
     * @param toDomain 還原成領域值。
     */
    private fun <D, T> assertRoundTrips(values: List<D>, toDto: (D) -> T, toDomain: (T) -> D) {
        val dtos = values.map(toDto)

        assertEquals(values, dtos.map(toDomain))
        assertEquals(values.size, dtos.toSet().size)
    }
}
