package com.doublemoon1119.mahjongcraft.logic.component.table.platform

import com.doublemoon1119.mahjongcraft.logic.base.Hand
import com.doublemoon1119.mahjongcraft.logic.base.MeldType
import com.doublemoon1119.mahjongcraft.logic.base.Tile
import com.doublemoon1119.mahjongcraft.logic.base.Wind
import com.doublemoon1119.mahjongcraft.logic.component.ComponentOwnerType
import com.doublemoon1119.mahjongcraft.logic.component.ComponentRoundTransition
import com.doublemoon1119.mahjongcraft.logic.component.ComponentSet
import com.doublemoon1119.mahjongcraft.logic.component.ComponentType
import com.doublemoon1119.mahjongcraft.logic.component.definition.ComponentLifecycleDefinition
import com.doublemoon1119.mahjongcraft.logic.registry.ComponentRegistryImpl
import com.doublemoon1119.mahjongcraft.logic.table.BuiltInComponentOwners
import com.doublemoon1119.mahjongcraft.logic.table.PlayerTileArea
import com.doublemoon1119.mahjongcraft.logic.table.PlayerTileAreas
import com.doublemoon1119.mahjongcraft.logic.table.TileWall
import com.doublemoon1119.mahjongcraft.logic.table.setup.platform.GameInitializationResult
import com.doublemoon1119.mahjongcraft.logic.tile.component.BuiltInTileComponents
import com.doublemoon1119.mahjongcraft.logic.tile.component.TileFaceAccess
import com.doublemoon1119.mahjongcraft.testing.logic.base.FakeIdentifiedTileFactory
import com.doublemoon1119.mahjongcraft.testing.logic.base.FakeMeldFactory
import com.doublemoon1119.mahjongcraft.testing.logic.table.FakeDiscardPile
import com.doublemoon1119.mahjongcraft.testing.logic.table.FakeMahjongPlayerFactory
import com.doublemoon1119.mahjongcraft.testing.logic.table.FakeTableStateFactory
import com.doublemoon1119.mahjongcraft.testing.logic.table.testRoundRandomness
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/** 驗證正式開局結果在同一候選桌況上建立與轉換各來源組件。 */
class RuleComponentInitializationTest {
    /** 可以跨局保留的測試資料。 */
    private val retained = ComponentType(
        id = "test:retained",
        valueClass = Int::class,
        copyValue = { it },
        target = BuiltInComponentOwners.TABLE,
    )

    /** 每局重建的另一擴充資料。 */
    private val reset = ComponentType(
        id = "another:round_data",
        valueClass = Int::class,
        copyValue = { it },
        target = BuiltInComponentOwners.TABLE,
    )

    /** 玩家每局重設的資料。 */
    private val playerData = ComponentType(
        id = "test:player_data",
        valueClass = Int::class,
        copyValue = { it },
        target = BuiltInComponentOwners.PLAYER,
    )

    /** 兩個來源同時建立，並保留牌組指定的逐張特性與原本牌張身分。 */
    @Test
    fun `initialization collects independent sources and preserves intrinsic tile components`() {
        val registry = registry()
        val original = candidate()
        val wall = original.tableState.tileWall.getAllTiles()
        val public = wall.first().copy(components = ComponentSet.EMPTY.with(BuiltInTileComponents.FACE_ACCESS, TileFaceAccess.Public))
        val input = original.copy(tableState = original.tableState.copy(tileWall = TileWall(listOf(public) + wall.drop(1))))
        val initialized = input.initializeRuleComponents("test:rule", registry, random = testRoundRandomness().components).tableState
        assertEquals(1, initialized.components[retained])
        assertEquals(2, initialized.components[reset])
        assertEquals(3, initialized.players.single().components[playerData])
        assertEquals(public, initialized.tileWall.getAllTiles().first())
        assertEquals(wall.map { it.id }, initialized.tileWall.getAllTiles().map { it.id })
        assertEquals(original.tableState.players.map { it.id }, initialized.players.map { it.id })
        assertEquals(ComponentSet.EMPTY, original.tableState.components)
    }

    /** 換局保留與重設分開，不依玩家列表順序猜上一局玩家。 */
    @Test
    fun `round transition retains only explicitly retained values`() {
        val registry = registry()
        val initial = candidate().initializeRuleComponents("test:rule", registry, random = testRoundRandomness().components).tableState
        val previous = initial.copy(
            components = initial.components.with(retained, 9).with(reset, 8),
            players = initial.players.map { it.copy(components = it.components.with(playerData, 7)) },
        )
        val result = GameInitializationResult(previous, null, null).initializeRuleComponents(
            ruleModuleId = "test:rule",
            registry = registry,
            previousTableState = previous,
            random = testRoundRandomness().components,
        ).tableState
        assertEquals(9, result.components[retained])
        assertEquals(2, result.components[reset])
        assertEquals(3, result.players.single().components[playerData])
        assertEquals(8, previous.components[reset])
    }

    /** 必要資料遺失時不能假裝第一次初始化，也不能補成初值。 */
    @Test
    fun `round transition rejects missing required previous components`() {
        val registry = registry()
        val previous = candidate().initializeRuleComponents("test:rule", registry, random = testRoundRandomness().components).tableState
        val missing = previous.copy(components = previous.components.without(retained))
        assertFailsWith<IllegalArgumentException> {
            GameInitializationResult(previous, null, null).initializeRuleComponents("test:rule", registry, testRoundRandomness().components, missing)
        }
    }

    /** 從已有手牌、副露、牌河與移出牌區的桌況開始時，每張牌與每筆紀錄都套用初值，位置與身分不變；被取走的捨牌紀錄保留原本的牌。 */
    @Test
    fun `tiles and records already on the table receive initial components`() {
        val tileData = ComponentType(id = "test:tile_data", valueClass = Int::class, copyValue = { it }, target = BuiltInComponentOwners.TILE)
        val entryData = ComponentType(id = "test:entry_data", valueClass = Int::class, copyValue = { it }, target = BuiltInComponentOwners.DISCARD_ENTRY)
        val meldData = ComponentType(id = "test:meld_data", valueClass = Int::class, copyValue = { it }, target = BuiltInComponentOwners.MELD)
        val registry = registry().apply {
            listOf(tileData, entryData, meldData).forEach(::register)
            registerInitial(tileData, BuiltInComponentOwners.TILE, value = 4)
            registerInitial(entryData, BuiltInComponentOwners.DISCARD_ENTRY, value = 5)
            registerInitial(meldData, BuiltInComponentOwners.MELD, value = 6)
        }
        val tiles = (1..9).map { FakeIdentifiedTileFactory.create(Tile.Numeric(Tile.Suit.Dot, it)) }
        val meld = FakeMeldFactory.create(type = MeldType.Chi, tiles = tiles.subList(2, 5))
        val claimer = FakeMahjongPlayerFactory.create(
            hand = Hand(tiles = listOf(tiles[0]), lastDrawn = tiles[1], melds = listOf(meld)),
            discardPile = FakeDiscardPile().discardTile(tiles[5]),
            tileAreas = PlayerTileAreas(listOf(PlayerTileArea("test:aside", listOf(tiles[6])))),
        )
        val discarder = FakeMahjongPlayerFactory.create(initialSeat = Wind.SOUTH, discardPile = FakeDiscardPile().discardTile(checkNotNull(meld.sourceTile)).takeLast())
        val input = GameInitializationResult(FakeTableStateFactory.create(players = listOf(claimer, discarder)), wallStructure = null, initialPhysicalWallLayout = null)

        val (first, second) = input.initializeRuleComponents("test:rule", registry, random = testRoundRandomness().components).tableState.players

        val current = first.hand.tiles + listOfNotNull(first.hand.lastDrawn) + first.hand.melds.single().tiles + first.discardPile.entries.single().tile + first.tileAreas.allTiles
        assertEquals(tiles.take(7).map { it.id }, current.map { it.id })
        assertTrue(current.all { it.components[tileData] == 4 })
        assertEquals(4, first.hand.melds.single().sourceTile?.components?.get(tileData))
        assertEquals(6, first.hand.melds.single().components[meldData])
        assertEquals(5, first.discardPile.entries.single().components[entryData])
        val takenEntry = second.discardPile.entries.single()
        assertTrue(takenEntry.isTaken)
        assertEquals(5, takenEntry.components[entryData])
        assertEquals(meld.sourceTile, takenEntry.tile)
    }

    /**
     * 登記每局重建、一律適用的初值。
     *
     * @param O 擁有者型別。
     * @param type 組件型別。
     * @param owner 擁有者。
     * @param value 初值。
     */
    private fun <O : Any> ComponentRegistryImpl.registerInitial(type: ComponentType<Int>, owner: ComponentOwnerType<O>, value: Int) = registerLifecycle(
        definition = ComponentLifecycleDefinition(
            component = type,
            ownerType = owner,
            appliesTo = { _, _ -> true },
            required = true,
            roundTransition = ComponentRoundTransition.RESET,
            initialValue = { value },
        ),
    )

    /** 建立不含先前組件的新局候選桌況。 */
    private fun candidate(): GameInitializationResult = GameInitializationResult(
        tableState = FakeTableStateFactory.create(players = listOf(FakeMahjongPlayerFactory.create(hand = Hand()))),
        wallStructure = null,
        initialPhysicalWallLayout = null,
    )

    /** 建立由兩個來源提供的完整建立規格。 */
    private fun registry(): ComponentRegistryImpl = ComponentRegistryImpl().apply {
        BuiltInComponentOwners.ALL.forEach(::registerOwner)
        register(BuiltInTileComponents.FACE_ACCESS)
        register(retained)
        register(reset)
        register(playerData)
        registerLifecycle(
            definition = ComponentLifecycleDefinition(
                component = retained,
                ownerType = BuiltInComponentOwners.TABLE,
                appliesTo = { _, _ -> true },
                required = true,
                roundTransition = ComponentRoundTransition.RETAIN,
                initialValue = { 1 },
            ),
        )
        registerLifecycle(
            definition = ComponentLifecycleDefinition(
                component = reset,
                ownerType = BuiltInComponentOwners.TABLE,
                appliesTo = { _, _ -> true },
                required = true,
                roundTransition = ComponentRoundTransition.RESET,
                initialValue = { 2 },
            ),
        )
        registerLifecycle(
            definition = ComponentLifecycleDefinition(
                component = playerData,
                ownerType = BuiltInComponentOwners.PLAYER,
                appliesTo = { _, _ -> true },
                required = true,
                roundTransition = ComponentRoundTransition.RESET,
                initialValue = { 3 },
            ),
        )
    }
}
