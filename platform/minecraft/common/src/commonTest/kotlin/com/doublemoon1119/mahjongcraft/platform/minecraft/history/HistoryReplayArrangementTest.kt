package com.doublemoon1119.mahjongcraft.platform.minecraft.history

import com.doublemoon1119.mahjongcraft.flow.common.error.platform.ExtensionFailurePolicy
import com.doublemoon1119.mahjongcraft.flow.common.game.history.HistoryFact
import com.doublemoon1119.mahjongcraft.flow.common.game.history.HistoryTableResult
import com.doublemoon1119.mahjongcraft.flow.common.game.history.platform.HistoryOutboxEvent
import com.doublemoon1119.mahjongcraft.flow.common.game.history.replay.HistoryRoundPosition
import com.doublemoon1119.mahjongcraft.flow.common.game.history.replay.HistoryRoundState
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameFlowConfig
import com.doublemoon1119.mahjongcraft.format.persistence.history.HistoryRecordingPersistenceMapper
import com.doublemoon1119.mahjongcraft.format.persistence.history.replay.CompactReplayCodec
import com.doublemoon1119.mahjongcraft.format.persistence.history.replay.CompactReplayRoundReader
import com.doublemoon1119.mahjongcraft.format.persistence.history.replay.ReplayReadResult
import com.doublemoon1119.mahjongcraft.format.protocol.conversion.platform.DefaultNetworkDtoRegistries
import com.doublemoon1119.mahjongcraft.format.protocol.message.HistoryRoundStateDto
import com.doublemoon1119.mahjongcraft.format.protocol.message.toDto
import com.doublemoon1119.mahjongcraft.logic.module.MahjongModuleDefinition
import com.doublemoon1119.mahjongcraft.logic.registry.ComponentRegistryImpl
import com.doublemoon1119.mahjongcraft.logic.registry.platform.MahjongModuleRegistryImpl
import com.doublemoon1119.mahjongcraft.logic.table.TableState
import com.doublemoon1119.mahjongcraft.logic.table.TilePose
import com.doublemoon1119.mahjongcraft.logic.table.setup.platform.GameInitializer
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.v0.MahjongTableFacing
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.v0.MahjongTableSeatLayout
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.tile.v0.TableDiscardArea
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.tile.v0.TableTileLayoutProfile
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.tile.v0.TableTileLayoutProfileDefinition
import com.doublemoon1119.mahjongcraft.platform.minecraft.extension.failure.ExtensionCallFailureReporter
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.info.RoundInfoLineDisplayRegistryImpl
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.prop.TablePropDescriberRegistryImpl
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.layout.MahjongTileTableLayout
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.layout.MahjongTileWallProjectionContext
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.layout.MahjongTileWallSideLayout
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.layout.TableTileArrangement
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.layout.TableTileArrangementInput
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.layout.TableTileLayoutProfileRegistryImpl
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.layout.toArrangementState
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.placement.ArrangedTile
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.placement.MahjongTileWallPlacement
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.RiichiRuleModule
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiRuleConfig
import com.doublemoon1119.mahjongcraft.rules.testing.bundledPersistenceRegistries
import com.doublemoon1119.mahjongcraft.rules.testing.registerBundledNetworkDtos
import com.doublemoon1119.mahjongcraft.testing.logic.table.testRoundRandomness
import kotlinx.coroutines.test.runTest
import kotlin.math.round
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

/** 驗證牌譜回放擺出的牌桌與對局中同一份桌況擺出的位置相同。 */
class HistoryReplayArrangementTest {
    /** 標準牌河：開局與打出一張牌後，牌譜擺出的每個位置都和對局中相同。攤開手牌只改變手牌。 */
    @Test
    fun `replay arrangement matches the live table`() = runTest {
        assertMatchesLive(TableTileLayoutProfile.STANDARD)
    }

    /** 散放牌河：牌譜保存的位置表種子讓捨牌落在與對局中相同的位置。 */
    @Test
    fun `replay arrangement matches scattered discards`() = runTest {
        assertMatchesLive(TableTileLayoutProfile(discardArea = TableDiscardArea.SCATTERED))
    }

    /** 規則沒有實體牌牆時，牌譜與對局中一樣把牌牆排在桌子中央。 */
    @Test
    fun `replay arrangement without a physical wall matches the live table`() = runTest {
        assertMatchesLive(TableTileLayoutProfile.STANDARD, physicalWall = false)
    }

    /** 正要交給其他玩家的牌：牌譜與對局中一樣背面朝上放在持有人面前的走道，不擺在副露後面。 */
    @Test
    fun `replay arrangement lays passing tiles in the lane like the live table`() = runTest {
        assertMatchesLive(TableTileLayoutProfile.STANDARD, passing = true)
    }

    /**
     * 比對開局與打出一張牌後兩份桌況的擺放。
     *
     * @param profile 這次使用的桌面牌位配置。
     * @param physicalWall 是否有實體牌牆。沒有時兩邊都不使用牌牆格位。
     * @param passing 打牌的玩家是否另外把三張牌放進正要交給其他玩家的牌區。
     */
    private suspend fun assertMatchesLive(profile: TableTileLayoutProfile, physicalWall: Boolean = true, passing: Boolean = false) {
        val module = RiichiRuleModule(RULE_MODULE_ID, RiichiRuleConfig(redDoraCount = 0))
        val modules = MahjongModuleRegistryImpl().apply {
            register(MahjongModuleDefinition(RiichiRuleConfig::class, RULE_MODULE_ID) { config, id -> RiichiRuleModule(id, config) })
        }
        val passingAreaIds = if (passing) setOf(PASSING_AREA) else emptySet()
        val profiles = TableTileLayoutProfileRegistryImpl().apply {
            register(TableTileLayoutProfileDefinition(RULE_MODULE_ID, profile, passingAreaIds = passingAreaIds))
        }
        val networkRegistries = DefaultNetworkDtoRegistries().also(::registerBundledNetworkDtos)
        val recorder = ReplayTableNotesRecorder(modules, profiles, TablePropDescriberRegistryImpl(ExtensionFailurePolicy.Default, ExtensionCallFailureReporter.NONE), RoundInfoLineDisplayRegistryImpl(ExtensionFailurePolicy.Default, ExtensionCallFailureReporter.NONE), ComponentRegistryImpl(), networkRegistries, ExtensionFailurePolicy.Default, ExtensionCallFailureReporter.NONE)
        val table = GameInitializer.initialize(Uuid.random(), List(PLAYERS) { Uuid.random() }, module, randomness = testRoundRandomness()).tableState
        val discarder = table.currentPlayer
        val discarded = discarder.hand.tiles.first()
        val changed = table.copy(
            players = table.players.map { player ->
                if (player.id != discarder.id) {
                    player
                } else {
                    val passed = if (passing) player.hand.tiles.drop(1).take(PASSED_TILES) else emptyList()
                    player.copy(
                        hand = player.hand.copy(tiles = player.hand.tiles - discarded - passed.toSet()),
                        discardPile = player.discardPile.discardTile(discarded),
                        tileAreas = if (passing) player.tileAreas.withArea(PASSING_AREA, passed) else player.tileAreas,
                    )
                }
            },
            discardOrder = listOf(discarded.id),
        )
        val matchId = Uuid.random()
        val events = listOf(
            HistoryOutboxEvent(matchId, table.id, 1, 1L, 1L, 0L, null, HistoryFact.MatchStarted(table, GameFlowConfig(), emptyMap())),
            HistoryOutboxEvent(matchId, table.id, 1, 2L, 2L, 1L, null, HistoryFact.TableChanged(HistoryTableResult.Checkpoint("test:discard", changed))),
            HistoryOutboxEvent(matchId, table.id, 1, 3L, 3L, 2L, null, HistoryFact.MatchCompleted("test:completed", changed.players.associate { it.id to it.score }, emptyMap())),
        )
        val registries = bundledPersistenceRegistries()
        val document = CompactReplayCodec.encodeCompact(events, HistoryRecordingPersistenceMapper(registries), registries, recorder)
        val reader = CompactReplayRoundReader(registries.componentViews)
        listOf(HistoryRoundPosition.Initial to table, HistoryRoundPosition.AfterTransaction(1) to changed).forEach { (position, live) ->
            val saved = assertIs<ReplayReadResult.Success<HistoryRoundState>>(reader.readState(document, matchId, 1, position)).value
            val dto = saved.toDto(DefaultNetworkDtoRegistries()).let { if (physicalWall) it else it.copy(wallPlacements = null) }
            val notes = assertNotNull(ReplayTableNotes.decode(dto.presentationNotes, networkRegistries))
            val replayed = HistoryReplayArrangement.arrange(dto, notes, module, profile, passingAreaIds = passingAreaIds) { false }

            assertEquals(placements(live(live, module, profile, physicalWall, passingAreaIds)), placements(replayed.values.map { it.placement to it.pose }))
            dto.players.flatMap { player -> player.tileAreas.flatMap { it.tiles } }.forEach { tile ->
                assertNotNull(replayed.getValue(tile).passingLane)
                assertEquals(TilePose.FACE_DOWN, replayed.getValue(tile).pose)
            }
            // 攤開手牌只改變手牌，其他牌的位置與姿態不變。
            val opened = HistoryReplayArrangement.arrange(dto, notes, module, profile, passingAreaIds = passingAreaIds, sidewaysMarker = { false }, openHands = true)
            val handTiles = dto.players.flatMap { it.handTiles + listOfNotNull(it.lastDrawn) }.toSet()
            assertTrue(handTiles.isNotEmpty() && handTiles.all { opened.getValue(it).pose == TilePose.FACE_UP })
            assertEquals(replayed.filterKeys { it !in handTiles }, opened.filterKeys { it !in handTiles })
            if (passing && position != HistoryRoundPosition.Initial) assertTakenInTilesWaitForSorting(dto, notes, module, profile, passingAreaIds, replayed)
        }
    }

    /**
     * 走道上的牌收回立牌後與對局中一樣算還沒理過；整理手牌的那一段才排進去。
     *
     * @param passing 牌放在走道上的桌況。
     * @param notes 擺放附註。
     * @param module 規則模組。
     * @param profile 桌面牌位配置。
     * @param passingAreaIds 正要交給其他玩家的牌所在的牌區。
     * @param previous 牌放在走道上時的擺放。
     */
    private fun assertTakenInTilesWaitForSorting(
        passing: HistoryRoundStateDto,
        notes: ReplayTableNotes,
        module: RiichiRuleModule,
        profile: TableTileLayoutProfile,
        passingAreaIds: Set<String>,
        previous: Map<Int, ArrangedTile>,
    ) {
        val owner = passing.players.first { player -> player.tileAreas.isNotEmpty() }
        val lane = owner.tileAreas.flatMap { it.tiles }
        val takenIn = passing.copy(
            players = passing.players.map { player ->
                if (player != owner) player else player.copy(handTiles = lane + player.handTiles, tileAreas = emptyList())
            },
        )

        val unsorted = HistoryReplayArrangement.unsortedAfter(previous, takenIn, notes, sortedSeats = emptySet())
        val arranged = HistoryReplayArrangement.arrange(takenIn, notes, module, profile, passingAreaIds = passingAreaIds, sidewaysMarker = { false }, unsortedTiles = unsorted)

        assertEquals(lane.toSet(), unsorted.toSet())
        assertTrue(lane.all { arranged.getValue(it).unsorted })
        val standing = arranged.entries.filter { (index, _) -> index in owner.handTiles || index in lane }.sortedBy { it.value.orderInRow }.map { it.key }
        assertEquals(owner.handTiles + unsorted, standing, "The tiles taken in wait at the right end of the hand.")
        assertEquals(emptyList(), HistoryReplayArrangement.unsortedAfter(previous, takenIn, notes, sortedSeats = setOf(owner.initialSeatIndex)))
    }

    /**
     * 對局中擺出同一份桌況。
     *
     * @param state 權威桌況。
     * @param module 規則模組。
     * @param profile 桌面牌位配置。
     * @param physicalWall 是否有實體牌牆。
     * @param passingAreaIds 正要交給其他玩家的牌所在的牌區。
     * @return 每張牌的位置與姿態。
     */
    private fun live(
        state: TableState,
        module: RiichiRuleModule,
        profile: TableTileLayoutProfile,
        physicalWall: Boolean,
        passingAreaIds: Set<String>,
    ): List<Pair<MahjongTileWallPlacement, TilePose>> {
        val projection = MahjongTileWallProjectionContext(
            controllerX = 0,
            controllerY = 0,
            controllerZ = 0,
            tableFacing = MahjongTableFacing.NORTH,
            sideLayout = assertNotNull(MahjongTileWallSideLayout.forRule(module, PLAYERS, state.dealerIndex)),
            tileLayout = profile,
            sideStacks = assertNotNull(MahjongTileTableLayout.wallSideStacks(module, PLAYERS)),
        )
        return TableTileArrangement.arrange(
            input = TableTileArrangementInput(
                controllerX = 0,
                controllerY = 0,
                controllerZ = 0,
                tableFacing = MahjongTableFacing.NORTH,
                seatLayout = MahjongTableSeatLayout.forPlayerCount(PLAYERS),
                table = state.toArrangementState().let { if (physicalWall) it else it.copy(wallPlacements = null) },
                tileLayout = profile,
                handPoseStates = emptyList(),
                wallProjection = projection.takeIf { physicalWall },
                wallClearance = projection.clearance(assertNotNull(module.createPhysicalWallLayoutPolicy()).roundReach(state)).takeIf { physicalWall },
                faceUpWallTileIds = emptySet(),
                passingAreaIds = passingAreaIds,
            ),
        ).values.map { it.placement to it.pose }
    }

    /**
     * 把位置與姿態排成可比較的清單，與牌的識別碼無關。
     *
     * @param tiles 每張牌的位置與姿態。
     * @return 依座標排序的清單。
     */
    private fun placements(tiles: Collection<Pair<MahjongTileWallPlacement, TilePose>>): List<String> = tiles.map { (placement, pose) ->
        "${placement.x.round()},${placement.y.round()},${placement.z.round()},${placement.yaw},$pose"
    }.sorted()

    /**
     * 去掉浮點誤差。
     *
     * @return 四捨五入到小數第六位的字串。
     */
    private fun Double.round(): String = (round(this * ROUNDING) / ROUNDING).toString()

    /** 共用常數。 */
    private companion object {
        /** 規則模組識別碼。 */
        const val RULE_MODULE_ID = "mahjongcraft:riichi"

        /** 玩家人數。 */
        const val PLAYERS = 4

        /** 正要交給其他玩家的牌所在的牌區。 */
        const val PASSING_AREA = "test:passing"

        /** 放進 [PASSING_AREA] 的牌數。 */
        const val PASSED_TILES = 3

        /** 座標比對的精度。 */
        const val ROUNDING = 1_000_000.0
    }
}
