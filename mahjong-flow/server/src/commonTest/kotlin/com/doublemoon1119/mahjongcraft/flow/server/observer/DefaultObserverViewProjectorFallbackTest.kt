package com.doublemoon1119.mahjongcraft.flow.server.observer

import com.doublemoon1119.mahjongcraft.flow.common.error.platform.ExtensionFailurePolicy
import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameFlowConfig
import com.doublemoon1119.mahjongcraft.flow.common.observer.model.ObserverBase
import com.doublemoon1119.mahjongcraft.flow.server.game.analysis.SpectatorHandAnalysisPolicy
import com.doublemoon1119.mahjongcraft.flow.server.game.policy.GameVisibilityPolicyImpl
import com.doublemoon1119.mahjongcraft.flow.server.game.policy.HandReadinessVisibilityPolicy
import com.doublemoon1119.mahjongcraft.logic.base.MeldType
import com.doublemoon1119.mahjongcraft.logic.base.Tile
import com.doublemoon1119.mahjongcraft.logic.component.ComponentSet
import com.doublemoon1119.mahjongcraft.logic.component.ComponentViewSet
import com.doublemoon1119.mahjongcraft.logic.component.definition.ComponentProjectionContext
import com.doublemoon1119.mahjongcraft.logic.module.MahjongModuleDefinition
import com.doublemoon1119.mahjongcraft.logic.module.MahjongRuleModule
import com.doublemoon1119.mahjongcraft.logic.registry.ComponentRegistry
import com.doublemoon1119.mahjongcraft.logic.registry.platform.MahjongModuleRegistryImpl
import com.doublemoon1119.mahjongcraft.logic.table.BuiltInComponentOwners
import com.doublemoon1119.mahjongcraft.logic.table.TableState
import com.doublemoon1119.mahjongcraft.logic.table.TableStateSnapshot
import com.doublemoon1119.mahjongcraft.logic.tile.component.BuiltInTileComponents
import com.doublemoon1119.mahjongcraft.logic.tile.component.TileComponentDescription
import com.doublemoon1119.mahjongcraft.logic.tile.component.TileFaceAccess
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.RiichiRuleModule
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiRuleConfig
import com.doublemoon1119.mahjongcraft.rules.riichi.testing.FakeRiichiTableStateFactory
import com.doublemoon1119.mahjongcraft.rules.testing.bundledCoreExtensionRegistries
import com.doublemoon1119.mahjongcraft.testing.logic.base.FakeHandFactory
import com.doublemoon1119.mahjongcraft.testing.logic.base.FakeIdentifiedTileFactory
import com.doublemoon1119.mahjongcraft.testing.logic.base.FakeMeldFactory
import com.doublemoon1119.mahjongcraft.testing.logic.table.FakeMahjongPlayerFactory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

/** 以真實的裁切政策與會失敗的組件來源，驗證桌況裁切失敗時的保守桌況只公開本人牌面與既有公共證據。 */
class DefaultObserverViewProjectorFallbackTest {
    /** 保守桌況中每位觀察者只看到自己的牌面，所有組件畫面都不輸出。 */
    @Test
    fun `the conservative table shows only the observer's own faces`() {
        val broken = game()
        val failure = IllegalStateException("Projection failed")
        val fixture = Fixture(describe = { throw failure })

        broken.tableState.players.forEach { observer ->
            val restored = fixture.seatedTable(broken, observer.id)

            assertTrue(restored.componentViews.isEmpty)
            restored.players.forEach { player ->
                assertTrue(player.componentViews.isEmpty)
                val faces = player.hand.standingTiles.map { it.face }
                if (player.id == observer.id) assertTrue(faces.all { it != null }) else assertTrue(faces.all { it == null })
            }
        }
        assertSame(failure, fixture.degraded.first())
    }

    /** 無效 UUID、重複描述與描述回呼失敗，都只讓該局降級，其他對局照常裁切。 */
    @Test
    fun `invalid tile descriptions and callback failures degrade only that game`() {
        val broken = game()
        val healthy = game()
        val tileId = broken.tableState.players.last().hand.tiles.first().id
        val scenarios: List<(TableState) -> List<TileComponentDescription>> = listOf(
            { listOf(description(Uuid.random())) },
            { List(2) { description(tileId) } },
            { throw IllegalArgumentException("Invalid description") },
        )
        scenarios.forEach { describe ->
            val fixture = Fixture(describe = { table -> if (table.id == broken.id) describe(table) else emptyList() })
            val healthyObserver = healthy.tableState.players.first().id

            assertEquals(fixture.policy.snapshotFor(healthy, healthyObserver), fixture.seatedTable(healthy, healthyObserver))
            assertTrue(fixture.degraded.isEmpty())

            val restored = fixture.seatedTable(broken, broken.tableState.players.first().id)

            assertTrue(restored.players.last().hand.standingTiles.all { it.face == null })
            assertTrue(restored.publicTileIds.isEmpty())
            assertTrue(fixture.degraded.isNotEmpty())
        }
    }

    /** 保守桌況只使用既有公共證據，且不讓來源組件或外觀跟著輸出。 */
    @Test
    fun `the conservative table exposes only explicit public evidence`() {
        val original = game()
        val publicTile = original.tableState.players.last().hand.tiles.first()
        val broken = original.copy(tableState = original.tableState.copy(publicTileEvidenceIds = setOf(publicTile.id)))
        val fixture = Fixture(describe = { throw IllegalStateException("Projection failed") })

        val restored = fixture.seatedTable(broken, broken.tableState.players.first().id)

        val otherHand = restored.players.last().hand
        assertEquals(publicTile.tile, otherHand.standingTiles.single { it.id == publicTile.id }.tile)
        assertNull(otherHand.lastDrawn?.face)
        assertEquals(setOf(publicTile.id), restored.publicTileIds)
        assertTrue(restored.tilePoseStates.isEmpty())
        assertNull(otherHand.standingTiles.single { it.id == publicTile.id }.face!!.appearanceId)
        assertTrue(otherHand.standingTiles.single { it.id == publicTile.id }.face!!.views.isEmpty)
    }

    /** 牌、玩家、副露與桌子的組件投影失敗，都經過同一個降級邊界，不只保護逐張牌描述。 */
    @Test
    fun `tile player meld and table projection failures all fall back conservatively`() {
        val original = game()
        val first = original.tableState.players.first()
        val meld = FakeMeldFactory.create(MeldType.Pon, List(3) { FakeIdentifiedTileFactory.create(Tile.Honor.Green) })
        val broken = original.copy(
            tableState = original.tableState.copy(
                players = original.tableState.players.map { player ->
                    if (player.id == first.id) player.copy(hand = player.hand.copy(melds = listOf(meld))) else player
                },
            ),
        )
        val healthy = game()
        listOf(BuiltInComponentOwners.TILE, BuiltInComponentOwners.PLAYER, BuiltInComponentOwners.MELD, BuiltInComponentOwners.TABLE).forEach { owner ->
            val failure = IllegalStateException("Projection failed for ${owner.id}")
            val delegate = bundledCoreExtensionRegistries().componentRegistry
            val failingRegistry = object : ComponentRegistry by delegate {
                override fun project(context: ComponentProjectionContext<*>, components: ComponentSet): ComponentViewSet {
                    if (context.tableState.id == broken.id && context.ownerType == owner) throw failure
                    return delegate.project(context, components)
                }
            }
            val fixture = Fixture(componentRegistry = failingRegistry)

            val restored = fixture.seatedTable(broken, first.id)

            assertSame(failure, fixture.degraded.first())
            assertTrue(restored.componentViews.isEmpty)
            assertTrue(restored.players.all { it.componentViews.isEmpty && it.hand.melds.all { meldView -> meldView.componentViews.isEmpty } })
            assertTrue(restored.players.last().hand.standingTiles.all { it.face == null })
            assertEquals(fixture.policy.snapshotFor(healthy, healthy.hostId), fixture.seatedTable(healthy, healthy.hostId))
        }
    }

    /** 建立各有兩張手牌、尚未攤牌的兩人對局。 */
    private fun game(): Game = Game(
        tableState = FakeRiichiTableStateFactory.create(
            players = List(2) { FakeMahjongPlayerFactory.create(hand = FakeHandFactory.create(listOf(Tile.Honor.East), lastDrawn = Tile.Honor.South)) },
            config = RiichiRuleConfig(),
        ),
        flowConfig = GameFlowConfig(),
    )

    /** 建立要求公開牌面的描述，供無效 ID 與重複描述案例使用。 */
    private fun description(id: Uuid): TileComponentDescription = TileComponentDescription(id, ComponentSet.EMPTY.with(BuiltInTileComponents.FACE_ACCESS, TileFaceAccess.Public))

    /**
     * 以真實裁切政策與可注入失敗的規則與組件來源建立投影。
     *
     * @param describe 規則提供的逐張描述。
     * @param componentRegistry 使用正式登記或可在投影失敗的登記包裝。
     */
    private class Fixture(
        describe: (TableState) -> List<TileComponentDescription> = { emptyList() },
        componentRegistry: ComponentRegistry = bundledCoreExtensionRegistries().componentRegistry,
    ) {
        private val registry = MahjongModuleRegistryImpl().apply {
            register(
                definition = MahjongModuleDefinition(RiichiRuleConfig::class, "test:fallback") { config, id ->
                    object : MahjongRuleModule<RiichiRuleConfig> by RiichiRuleModule(id, config) {
                        override fun describeTileComponents(tableState: TableState): List<TileComponentDescription> = describe(tableState)
                    }
                },
            )
            freeze()
        }

        /** 真實的裁切政策。 */
        val policy = GameVisibilityPolicyImpl(registry, componentRegistry)

        /** 投影降級時收到的失敗，依發生順序。 */
        val degraded = mutableListOf<Throwable>()

        private val projector = DefaultObserverViewProjector(
            visibilityPolicy = policy,
            handReadinessVisibilityPolicy = HandReadinessVisibilityPolicy(moduleRegistry = registry, visibilityPolicy = policy),
            spectatorHandAnalysisPolicy = SpectatorHandAnalysisPolicy(
                moduleRegistry = registry,
                visibilityPolicy = policy,
                componentRegistry = componentRegistry,
            ),
            moduleRegistry = registry,
            failurePolicy = ExtensionFailurePolicy.Default,
            failureListener = { _, _, failure -> degraded += failure },
        )

        /** 以入座身分投影 [game]，回傳觀察者看到的桌況。 */
        fun seatedTable(game: Game, observerId: Uuid): TableStateSnapshot = assertIs<ObserverBase.Game>(projector.project(game, gameRevision = 1L, observerId = observerId, role = ObserverRole.SEATED).base).game
    }
}
