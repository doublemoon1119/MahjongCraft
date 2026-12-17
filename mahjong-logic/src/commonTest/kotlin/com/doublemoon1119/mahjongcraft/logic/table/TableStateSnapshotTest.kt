package com.doublemoon1119.mahjongcraft.logic.table

import com.doublemoon1119.mahjongcraft.logic.base.Hand
import com.doublemoon1119.mahjongcraft.logic.base.Meld
import com.doublemoon1119.mahjongcraft.logic.base.MeldType
import com.doublemoon1119.mahjongcraft.logic.base.RelativeDirection
import com.doublemoon1119.mahjongcraft.logic.base.Tile
import com.doublemoon1119.mahjongcraft.logic.base.TileFaceView
import com.doublemoon1119.mahjongcraft.logic.base.Wind
import com.doublemoon1119.mahjongcraft.logic.component.ComponentViewSet
import com.doublemoon1119.mahjongcraft.logic.tile.TileInterpretationPolicy
import com.doublemoon1119.mahjongcraft.logic.tile.internal.IdentityTileInterpretationPolicy
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.component.RiichiTableComponents
import com.doublemoon1119.mahjongcraft.rules.riichi.testing.FakeRiichiTableStateFactory
import com.doublemoon1119.mahjongcraft.rules.riichi.testing.riichiTableComponents
import com.doublemoon1119.mahjongcraft.testing.logic.base.FakeIdentifiedTileFactory
import com.doublemoon1119.mahjongcraft.testing.logic.config.FakeMahjongRuleConfig
import com.doublemoon1119.mahjongcraft.testing.logic.table.FakeDiscardPile
import com.doublemoon1119.mahjongcraft.testing.logic.table.FakeMahjongPlayerFactory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

/**
 * 針對 [TableStateSnapshot] 與 [TableState.toSnapshot] 進行單元測試。
 *
 * 驗證桌局快照的觀察者可見性計算、牌山揭露邏輯與屬性傳遞。
 */
class TableStateSnapshotTest {

    /** 最後打出的牌還在牌河、本局還沒結束時，快照帶出這張牌。被鳴走或本局結束後不帶。 */
    @Test
    fun `latest discard is exposed only while it stays in the river during the round`() {
        val earlier = FakeIdentifiedTileFactory.create(Tile.Numeric(Tile.Suit.Dot, 1))
        val latest = FakeIdentifiedTileFactory.create(Tile.Numeric(Tile.Suit.Dot, 2))
        val discarder = FakeMahjongPlayerFactory.create(
            initialSeat = Wind.EAST,
            discardPile = FakeDiscardPile().discardTile(earlier).discardTile(latest),
        )
        val table = FakeRiichiTableStateFactory.create(players = listOf(discarder, FakeMahjongPlayerFactory.create(initialSeat = Wind.SOUTH)))
        val taken = table.copy(players = listOf(discarder.copy(discardPile = discarder.discardPile.takeLast())) + table.players.drop(1))
        val roundOver = table.copy(turnPhase = TurnPhase.RoundOver(RoundConclusion.Win(setOf(table.players[1].id))))

        assertEquals(latest.id, table.toSnapshot(emptySet()).latestDiscardTileId)
        assertNull(FakeRiichiTableStateFactory.create().toSnapshot(emptySet()).latestDiscardTileId)
        assertNull(taken.toSnapshot(emptySet()).latestDiscardTileId)
        assertNull(roundOver.toSnapshot(emptySet()).latestDiscardTileId)
    }

    /**
     * 驗證觀察者能看到自己的手牌，但看不到其他玩家的手牌。
     */
    @Test
    fun `test observer sees own hand but not others`() {
        val observerId = Uuid.random()
        val otherId = Uuid.random()

        val observerTile = FakeIdentifiedTileFactory.create(Tile.Numeric(Tile.Suit.Dot, 1))
        val otherTile = FakeIdentifiedTileFactory.create(Tile.Numeric(Tile.Suit.Dot, 2))

        val observer = FakeMahjongPlayerFactory.create(
            id = observerId,
            initialSeat = Wind.EAST,
            hand = Hand(mutableListOf(observerTile)),
        )
        val other = FakeMahjongPlayerFactory.create(
            id = otherId,
            initialSeat = Wind.SOUTH,
            hand = Hand(mutableListOf(otherTile)),
        )

        val table = FakeRiichiTableStateFactory.create(
            players = listOf(observer, other),
        )

        val snapshot = table.toSnapshot(setOf(observerId))

        val observerSnapshot = snapshot.players.find { it.id == observerId }!!
        val otherSnapshot = snapshot.players.find { it.id == otherId }!!

        assertEquals(observerTile.tile, observerSnapshot.hand.standingTiles[0].tile)
        assertNull(otherSnapshot.hand.standingTiles[0].tile, "Observer should not see other player's tile info.")
        assertEquals(otherTile.id, otherSnapshot.hand.standingTiles[0].id)
    }

    /**
     * 驗證桌局快照應正確傳遞場風、局數、連莊次數與當前玩家索引。
     */
    @Test
    fun `test snapshot preserves table metadata`() {
        val player = FakeMahjongPlayerFactory.create(initialSeat = Wind.EAST)
        val table = FakeRiichiTableStateFactory.create(
            players = listOf(player),
            prevalentWind = Wind.SOUTH,
            roundNumber = 3,
            comboCount = 2,
            currentPlayerIndex = 0,
        )

        val snapshot = table.toSnapshot(setOf(player.id))

        assertEquals(Wind.SOUTH, snapshot.prevalentWind)
        assertEquals(3, snapshot.roundNumber)
        assertEquals(2, snapshot.comboCount)
        assertEquals(0, snapshot.currentPlayerIndex)
    }

    /**
     * 驗證桌局快照應保留規則配置引用。
     */
    @Test
    fun `test snapshot retains config reference`() {
        val config = FakeMahjongRuleConfig(
            initialHandSize = 16,
            reservedTileCount = 16,
            minimumWinConstraint = 0,
        )
        val player = FakeMahjongPlayerFactory.create(initialSeat = Wind.EAST)
        val table = FakeRiichiTableStateFactory.create(
            players = listOf(player),
            config = config,
        )

        val snapshot = table.toSnapshot(setOf(player.id))

        assertEquals(config, snapshot.config)
        assertEquals(16, snapshot.config.initialHandSize)
        assertEquals(0, snapshot.config.minimumWinConstraint)
    }

    /** 低階快照不攜帶權威組件，也不自行建立規則的公開投影。 */
    @Test
    fun `low level snapshot does not copy authoritative rule components`() {
        val player = FakeMahjongPlayerFactory.create(initialSeat = Wind.EAST)
        val table = FakeRiichiTableStateFactory.create(
            players = listOf(player),
            components = riichiTableComponents(potPoints = 2000),
        )
        val snapshot = table.toSnapshot(setOf(player.id))

        assertEquals(ComponentViewSet.EMPTY, snapshot.componentViews)
        assertEquals(2000, table.components[RiichiTableComponents.POT_POINTS])
    }

    /**
     * 驗證 TableState.toSnapshot 的 ID 應與原始 TableState 一致。
     */
    @Test
    fun `test snapshot retains table id`() {
        val tableId = Uuid.random()
        val player = FakeMahjongPlayerFactory.create(initialSeat = Wind.EAST)
        val table = FakeRiichiTableStateFactory.create(
            id = tableId,
            players = listOf(player),
        )

        val snapshot = table.toSnapshot(setOf(player.id))

        assertEquals(tableId, snapshot.id)
    }

    /**
     * 驗證快照正確傳遞 [TableState.finishedPlayerIds]，供 HUD、牌面與觀戰呈現使用。
     */
    @Test
    fun `test snapshot preserves finishedPlayerIds`() {
        val finishedPlayer = FakeMahjongPlayerFactory.create(initialSeat = Wind.EAST)
        val activePlayer = FakeMahjongPlayerFactory.create(initialSeat = Wind.SOUTH)
        val table = FakeRiichiTableStateFactory.create(
            players = listOf(finishedPlayer, activePlayer),
            currentPlayerIndex = 1,
            finishedPlayerIds = setOf(finishedPlayer.id),
        )

        val snapshot = table.toSnapshot(setOf(finishedPlayer.id, activePlayer.id))

        assertEquals(setOf(finishedPlayer.id), snapshot.finishedPlayerIds)
    }

    /** 已公開的牌只要還在手牌中，其他觀察者也看得到。已經離開手牌的不列入，其他手牌照舊隱藏。 */
    @Test
    fun `revealed hand tiles lists revealed tiles still held in hands`() {
        val revealed = FakeIdentifiedTileFactory.create(Tile.Honor.North)
        val hidden = FakeIdentifiedTileFactory.create(Tile.Numeric(Tile.Suit.Dot, 1))
        val alreadyPlaced = Uuid.random()
        val declarer = FakeMahjongPlayerFactory.create(hand = Hand(tiles = listOf(hidden), lastDrawn = revealed))
        val observer = FakeMahjongPlayerFactory.create()
        val table = FakeRiichiTableStateFactory.create(players = listOf(declarer, observer))
            .copy(publicTileEvidenceIds = setOf(revealed.id, alreadyPlaced))

        val snapshot = table.toSnapshot(setOf(observer.id))

        assertTrue(revealed.id in snapshot.publicTileIds)
        assertNull(snapshot.players.first { it.id == declarer.id }.hand.standingTiles.first { it.id == hidden.id }.tile)
    }

    /** 沒有公開的手牌時不列出任何牌。 */
    @Test
    fun `no revealed hand tiles lists nothing`() {
        val snapshot = FakeRiichiTableStateFactory.create(players = listOf(FakeMahjongPlayerFactory.create()))
            .toSnapshot(emptySet())

        assertTrue(snapshot.publicTileIds.isEmpty())
        assertEquals(emptyList(), snapshot.tilePoseStates)
    }

    /**
     * 看得到的牌包含自己的手牌、他家副露、牌河中未被鳴走的牌、移出手牌的牌、牌山已公開的牌與已公開的手牌。
     * 他家立牌與牌山中未公開的牌不列入，被鳴走的捨牌只隨副露計一次。
     */
    @Test
    fun `visible tiles collect every public source once`() {
        val ownTile = FakeIdentifiedTileFactory.create(Tile.Numeric(Tile.Suit.Dot, 1))
        val ownDrawn = FakeIdentifiedTileFactory.create(Tile.Numeric(Tile.Suit.Dot, 2))
        val hiddenTile = FakeIdentifiedTileFactory.create(Tile.Numeric(Tile.Suit.Dot, 3))
        val revealedTile = FakeIdentifiedTileFactory.create(Tile.Honor.North)
        val claimedTile = FakeIdentifiedTileFactory.create(Tile.Honor.White)
        val meldTiles = listOf(claimedTile) + List(2) { FakeIdentifiedTileFactory.create(Tile.Honor.White) }
        val riverTile = FakeIdentifiedTileFactory.create(Tile.Honor.East)
        val setAsideTile = FakeIdentifiedTileFactory.create(Tile.Honor.North)
        val revealedWallTile = FakeIdentifiedTileFactory.create(Tile.Honor.Red)
        val hiddenWallTile = FakeIdentifiedTileFactory.create(Tile.Honor.Green)
        val observer = FakeMahjongPlayerFactory.create(
            initialSeat = Wind.EAST,
            hand = Hand(tiles = listOf(ownTile), lastDrawn = ownDrawn),
            discardPile = FakeDiscardPile().discardTile(riverTile).discardTile(claimedTile).takeLast(),
        )
        val other = FakeMahjongPlayerFactory.create(
            initialSeat = Wind.SOUTH,
            hand = Hand(
                tiles = listOf(hiddenTile, revealedTile),
                melds = listOf(
                    element = Meld(
                        type = MeldType.Pon,
                        tiles = meldTiles,
                        sourceTile = claimedTile,
                        sourceDirection = RelativeDirection.Right,
                        publiclyRevealedTileIds = meldTiles.map { it.id }.toSet(),
                        faceDownTileIds = emptySet(),
                    ),
                ),
            ),
        )
        val table = FakeRiichiTableStateFactory.create(
            players = listOf(observer, other.copy(tileAreas = PlayerTileAreas.EMPTY.withArea("test:aside", listOf(setAsideTile)))),
            tileWall = TileWall(listOf(revealedWallTile, hiddenWallTile)),
        ).copy(publicTileEvidenceIds = setOf(revealedTile.id, revealedWallTile.id))

        val snapshot = table.toSnapshot(setOf(observer.id))

        assertEquals(
            expected = (listOf(ownTile, ownDrawn, riverTile, setAsideTile, revealedWallTile, revealedTile) + meldTiles).map { it.id }.toSet(),
            actual = snapshot.visibleTiles(IdentityTileInterpretationPolicy).map { it.id }.toSet(),
        )
        assertEquals(snapshot.visibleTiles(IdentityTileInterpretationPolicy).size, snapshot.visibleTiles(IdentityTileInterpretationPolicy).map { it.id }.distinct().size)
    }

    /** 玩家手上的牌包含看得到的立牌、剛摸到的牌、副露與移出手牌的牌。看不到牌面的他家立牌不列入。 */
    @Test
    fun `held tiles include melds and set aside tiles but not hidden standing tiles`() {
        val standing = FakeIdentifiedTileFactory.create(Tile.Numeric(Tile.Suit.Dot, 1))
        val meldTiles = List(3) { FakeIdentifiedTileFactory.create(Tile.Honor.White) }
        val setAsideTile = FakeIdentifiedTileFactory.create(Tile.Honor.North)
        val player = FakeMahjongPlayerFactory.create(
            hand = Hand(
                tiles = listOf(standing),
                melds = listOf(Meld(type = MeldType.Pon, tiles = meldTiles, sourceTile = meldTiles.first(), sourceDirection = RelativeDirection.Left, publiclyRevealedTileIds = meldTiles.map { it.id }.toSet(), faceDownTileIds = emptySet())),
            ),
        )
        val table = FakeRiichiTableStateFactory.create(players = listOf(player.copy(tileAreas = PlayerTileAreas.EMPTY.withArea("test:aside", listOf(setAsideTile))), FakeMahjongPlayerFactory.create(Wind.SOUTH)))

        val ownView = table.toSnapshot(setOf(player.id)).players.first { it.id == player.id }
        val otherView = table.toSnapshot(emptySet()).players.first { it.id == player.id }

        assertEquals((listOf(standing, setAsideTile) + meldTiles).map { it.id }.toSet(), ownView.heldTiles(IdentityTileInterpretationPolicy).map { it.id }.toSet())
        assertEquals((listOf(setAsideTile) + meldTiles).map { it.id }.toSet(), otherView.heldTiles(IdentityTileInterpretationPolicy).map { it.id }.toSet())
    }

    /** 扣除的可見牌包含玩家區域的牌與規則表明不能摸的公開牌山牌，不包含仍可能摸到的公開牌山牌與看不到牌面的牌。 */
    @Test
    fun `tiles outside the draw pool skip revealed wall tiles that can still be drawn`() {
        val ownTile = FakeIdentifiedTileFactory.create(Tile.Numeric(Tile.Suit.Dot, 1))
        val riverTile = FakeIdentifiedTileFactory.create(Tile.Honor.East)
        val undrawableWallTile = FakeIdentifiedTileFactory.create(Tile.Honor.Red)
        val drawableWallTile = FakeIdentifiedTileFactory.create(Tile.Honor.West)
        val hiddenWallTile = FakeIdentifiedTileFactory.create(Tile.Honor.Green)
        val observer = FakeMahjongPlayerFactory.create(
            initialSeat = Wind.EAST,
            hand = Hand(tiles = listOf(ownTile)),
            discardPile = FakeDiscardPile().discardTile(riverTile),
        )
        val table = FakeRiichiTableStateFactory.create(
            players = listOf(observer, FakeMahjongPlayerFactory.create(Wind.SOUTH)),
            tileWall = TileWall(listOf(undrawableWallTile, drawableWallTile, hiddenWallTile)),
        ).copy(publicTileEvidenceIds = setOf(undrawableWallTile.id, drawableWallTile.id))
        val interpretation = object : TileInterpretationPolicy {
            override fun canonicalize(tile: Tile): Tile = tile

            override fun isUnavailableForDraw(face: TileFaceView): Boolean = face.tile == Tile.Honor.Red
        }

        val snapshot = table.toSnapshot(setOf(observer.id))

        assertEquals(
            expected = setOf(ownTile.id, riverTile.id, undrawableWallTile.id),
            actual = snapshot.visibleTilesOutsideDrawPool(interpretation).map { it.id }.toSet(),
        )
        assertTrue(drawableWallTile.id in snapshot.visibleTiles(interpretation).map { it.id })
    }
}
