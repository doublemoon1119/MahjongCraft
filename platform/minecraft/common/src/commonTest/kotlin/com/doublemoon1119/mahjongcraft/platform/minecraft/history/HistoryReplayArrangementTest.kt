package com.doublemoon1119.mahjongcraft.platform.minecraft.history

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
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.info.RoundInfoLineDisplayRegistryImpl
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.prop.TablePropDescriberRegistryImpl
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.layout.MahjongTileTableLayout
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.layout.MahjongTileWallProjectionContext
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.layout.MahjongTileWallSideLayout
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.layout.TableTileArrangement
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.layout.TableTileArrangementInput
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.layout.TableTileLayoutProfileRegistryImpl
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.layout.toArrangementState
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

    /**
     * 比對開局與打出一張牌後兩份桌況的擺放。
     *
     * @param profile 這次使用的桌面牌位配置。
     * @param physicalWall 是否有實體牌牆。沒有時兩邊都不使用牌牆格位。
     */
    private suspend fun assertMatchesLive(profile: TableTileLayoutProfile, physicalWall: Boolean = true) {
        val module = RiichiRuleModule(RULE_MODULE_ID, RiichiRuleConfig(redDoraCount = 0))
        val modules = MahjongModuleRegistryImpl().apply {
            register(MahjongModuleDefinition(RiichiRuleConfig::class, RULE_MODULE_ID) { config, id -> RiichiRuleModule(id, config) })
        }
        val profiles = TableTileLayoutProfileRegistryImpl().apply { register(TableTileLayoutProfileDefinition(RULE_MODULE_ID, profile)) }
        val networkRegistries = DefaultNetworkDtoRegistries().also(::registerBundledNetworkDtos)
        val recorder = ReplayTableNotesRecorder(modules, profiles, TablePropDescriberRegistryImpl(), RoundInfoLineDisplayRegistryImpl(), ComponentRegistryImpl(), networkRegistries)
        val table = GameInitializer.initialize(Uuid.random(), List(PLAYERS) { Uuid.random() }, module, randomness = testRoundRandomness()).tableState
        val discarder = table.currentPlayer
        val discarded = discarder.hand.tiles.first()
        val changed = table.copy(
            players = table.players.map { player ->
                if (player.id != discarder.id) {
                    player
                } else {
                    player.copy(hand = player.hand.copy(tiles = player.hand.tiles - discarded), discardPile = player.discardPile.discardTile(discarded))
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
            val replayed = HistoryReplayArrangement.arrange(dto, notes, module, profile) { false }

            assertEquals(placements(live(live, module, profile, physicalWall)), placements(replayed.values.map { it.placement to it.pose }))
            // 攤開手牌只改變手牌，其他牌的位置與姿態不變。
            val opened = HistoryReplayArrangement.arrange(dto, notes, module, profile, sidewaysMarker = { false }, openHands = true)
            val handTiles = dto.players.flatMap { it.handTiles + listOfNotNull(it.lastDrawn) }.toSet()
            assertTrue(handTiles.isNotEmpty() && handTiles.all { opened.getValue(it).pose == TilePose.FACE_UP })
            assertEquals(replayed.filterKeys { it !in handTiles }, opened.filterKeys { it !in handTiles })
        }
    }

    /**
     * 對局中擺出同一份桌況。
     *
     * @param state 權威桌況。
     * @param module 規則模組。
     * @param profile 桌面牌位配置。
     * @param physicalWall 是否有實體牌牆。
     * @return 每張牌的位置與姿態。
     */
    private fun live(state: TableState, module: RiichiRuleModule, profile: TableTileLayoutProfile, physicalWall: Boolean): List<Pair<MahjongTileWallPlacement, TilePose>> {
        val projection = MahjongTileWallProjectionContext(
            controllerX = 0,
            controllerY = 0,
            controllerZ = 0,
            tableFacing = MahjongTableFacing.NORTH,
            sideLayout = assertNotNull(MahjongTileWallSideLayout.forRule(module, PLAYERS, state.dealerIndex)),
            tileLayout = profile,
            stacksPerSide = assertNotNull(MahjongTileTableLayout.wallStacksPerSide(module, PLAYERS)),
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
                cornerWidthBySeat = emptyMap(),
                handPoseStates = emptyList(),
                wallProjection = projection.takeIf { physicalWall },
                wallClearance = projection.clearance(assertNotNull(module.createPhysicalWallLayoutPolicy()).roundReach(state)).takeIf { physicalWall },
                faceUpWallTileIds = emptySet(),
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

        /** 座標比對的精度。 */
        const val ROUNDING = 1_000_000.0
    }
}
