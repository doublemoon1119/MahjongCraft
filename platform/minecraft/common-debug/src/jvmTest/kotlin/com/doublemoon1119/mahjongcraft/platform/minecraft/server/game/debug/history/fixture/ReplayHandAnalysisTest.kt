package com.doublemoon1119.mahjongcraft.platform.minecraft.server.game.debug.history.fixture

import com.doublemoon1119.mahjongcraft.flow.common.error.platform.ExtensionFailurePolicy
import com.doublemoon1119.mahjongcraft.flow.common.game.history.HistoryFact
import com.doublemoon1119.mahjongcraft.flow.common.game.history.platform.HistoryOutboxEvent
import com.doublemoon1119.mahjongcraft.flow.common.game.history.replay.HistoryRoundPosition
import com.doublemoon1119.mahjongcraft.flow.common.game.history.replay.HistoryRoundState
import com.doublemoon1119.mahjongcraft.format.persistence.history.HistoryRecordingPersistenceMapper
import com.doublemoon1119.mahjongcraft.format.persistence.history.replay.CompactReplayCodec
import com.doublemoon1119.mahjongcraft.format.persistence.history.replay.CompactReplayRoundReader
import com.doublemoon1119.mahjongcraft.format.persistence.history.replay.ReplayReadResult
import com.doublemoon1119.mahjongcraft.format.protocol.conversion.platform.DefaultNetworkDtoRegistries
import com.doublemoon1119.mahjongcraft.format.protocol.conversion.registerBuiltInComponentViewNetworkDtos
import com.doublemoon1119.mahjongcraft.format.protocol.message.HistoryRoundStateDto
import com.doublemoon1119.mahjongcraft.format.protocol.message.toDto
import com.doublemoon1119.mahjongcraft.format.protocol.model.toDomain
import com.doublemoon1119.mahjongcraft.logic.module.PublicPlayerIndicatorValue
import com.doublemoon1119.mahjongcraft.logic.registry.platform.MahjongModuleRegistryImpl
import com.doublemoon1119.mahjongcraft.platform.minecraft.extension.failure.ExtensionCallFailureReporter
import com.doublemoon1119.mahjongcraft.platform.minecraft.history.HistoryReplayWaits
import com.doublemoon1119.mahjongcraft.platform.minecraft.history.ReplayHandAnalysis
import com.doublemoon1119.mahjongcraft.platform.minecraft.history.ReplayTableNotes
import com.doublemoon1119.mahjongcraft.platform.minecraft.history.ReplayTableNotesRecorder
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.info.RoundInfoLineDisplayRegistryImpl
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.prop.TablePropDescriberRegistryImpl
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.layout.TableTileLayoutProfileRegistryImpl
import com.doublemoon1119.mahjongcraft.rules.testing.bundledHeadlessFlowRegistries
import com.doublemoon1119.mahjongcraft.rules.testing.bundledPersistenceRegistries
import com.doublemoon1119.mahjongcraft.rules.testing.registerBundledNetworkDtos
import com.doublemoon1119.mahjongcraft.rules.testing.registerBundledRuleModules
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

/** 驗證牌譜記下的各家聽的牌與會放銃的牌。 */
class ReplayHandAnalysisTest {
    /** 用於轉換內建規則資料的 persistence registries。 */
    private val registries = bundledPersistenceRegistries()

    /** 內建規則模組。 */
    private val moduleRegistry = MahjongModuleRegistryImpl().also(::registerBundledRuleModules)

    /** 讀寫牌面所用的網路資料登記。 */
    private val networkRegistries = DefaultNetworkDtoRegistries().apply {
        registerBundledNetworkDtos(this)
        registerBuiltInComponentViewNetworkDtos(componentViews)
    }

    /** 與遊戲中相同的呈現附註來源。 */
    private val recorder = ReplayTableNotesRecorder(
        moduleRegistry = moduleRegistry,
        tileLayoutProfiles = TableTileLayoutProfileRegistryImpl(),
        tablePropDescribers = TablePropDescriberRegistryImpl(ExtensionFailurePolicy.Default, ExtensionCallFailureReporter.NONE),
        roundInfoLines = RoundInfoLineDisplayRegistryImpl(ExtensionFailurePolicy.Default, ExtensionCallFailureReporter.NONE),
        componentRegistry = bundledHeadlessFlowRegistries().componentRegistry,
        networkRegistries = networkRegistries,
        failurePolicy = ExtensionFailurePolicy.Default,
        failureReporter = { _, _, cause -> throw AssertionError("The hand analysis failed", cause) },
    )

    /**
     * 各種規則的每一步記下的聽牌都與只從牌面算出的相同，會放銃的牌都在別家聽牌時的手牌中。每一局結束後沒有內容。
     *
     * 只從牌面算時不列出選了定缺的玩家。一局的最後兩步是分出結果與結算，分出結果後就沒有分析，因此不比較。
     */
    @Test
    fun `recorded waits match the hands of every step`() = runTest {
        HistoryFixtures.ALL.forEach { fixture ->
            val events = playFixtureEvents(fixture)
            val module = moduleRegistry.getModule(events.firstNotNullOf { (it.fact as? HistoryFact.MatchStarted)?.tableState }.config)
            val interpretation = module.createTileInterpretationPolicy()
            var waiting = 0
            allRounds(events).forEach { states ->
                val notes = states.map { assertNotNull(ReplayTableNotes.decode(it.presentationNotes, networkRegistries)) }
                val analyses = notes.map { assertNotNull(it.handAnalysis) }
                assertEquals(expected = ReplayHandAnalysis(readiness = emptyMap(), dealInTiles = emptySet()), actual = analyses.last(), message = fixture.id)
                states.dropLast(2).forEachIndexed { step, state ->
                    val recorded = analyses[step].readiness.mapValues { (_, hand) -> hand.waitingTiles.map { interpretation.canonicalize(it.tile) }.toSet() }
                    val restricted = notes[step].playerIndicators.filterValues { indicators -> indicators.any { it.indicatorValue is PublicPlayerIndicatorValue.Option } }.keys
                    val derived = HistoryReplayWaits.of(state = state, module = module, indicators = notes[step].playerIndicators)
                    if (state.outcome == null) {
                        assertEquals(
                            expected = recorded - restricted,
                            actual = derived.mapValues { (_, tiles) -> tiles.map(interpretation::canonicalize).toSet() },
                            message = "${fixture.id}, round ${state.roundNumber}, step $step",
                        )
                    }
                    analyses[step].dealInTiles.forEach { tile ->
                        val holder = state.players.indexOfFirst { player -> tile in player.handTiles + listOfNotNull(player.lastDrawn) }
                        assertTrue(holder >= 0, "${fixture.id}: tile $tile is in no hand")
                        assertTrue(recorded.keys.any { it != holder }, "${fixture.id}: nobody else waits")
                    }
                    waiting += recorded.size
                }
            }
            assertTrue(waiting > 0, "${fixture.id} has no waiting hand")
        }
    }

    /** 宣傳截圖停下的那一步，莊家剛摸到西，莊家、南家與西家聽牌，莊家手上的二萬與七筒會放銃。 */
    @Test
    fun `the showcase step shows the waits and the marked tiles`() = runTest {
        val fixture = ShowcaseHistoryFixture.of(dealer = Uuid.fromLongs(0L, 1L), guest = Uuid.fromLongs(0L, 2L))
        val state = allRounds(playFixtureEvents(fixture)).first()[ShowcaseHistoryFixture.SHOT_STEP]
        val analysis = assertNotNull(assertNotNull(ReplayTableNotes.decode(state.presentationNotes, networkRegistries)).handAnalysis)

        /** 牌的寫法對應的牌面。 */
        fun faces(notation: String) = HistoryFixtureTile.parse(notation).map { it.tile }

        /** 局內牌索引對應的牌面。 */
        fun face(index: Int) = state.tileCatalog[index].tile.toDomain()
        assertEquals(faces("3z").single(), state.players.first().lastDrawn?.let(::face))
        assertEquals(
            expected = mapOf(0 to faces("25s").toSet(), 1 to faces("47p").toSet(), 2 to faces("258m").toSet()),
            actual = analysis.readiness.mapValues { (_, hand) -> hand.waitingTiles.map { it.tile }.toSet() },
        )
        assertTrue(analysis.dealInTiles.map(::face).toSet().containsAll(faces("2m7p")))
    }

    /**
     * 一場對局每一局的每一步牌面。
     *
     * @param events 一場對局的事件。
     * @return 每一局依順序的牌面。
     */
    private suspend fun allRounds(events: List<HistoryOutboxEvent>): List<List<HistoryRoundStateDto>> {
        val document = CompactReplayCodec.encodeCompact(events, HistoryRecordingPersistenceMapper(registries), registries, recorder)
        val reader = CompactReplayRoundReader(registries.componentViews)
        return (1..events.maxOf { it.roundNumber }).map { round ->
            buildList {
                var position: HistoryRoundPosition = HistoryRoundPosition.Initial
                while (true) {
                    val read = reader.readState(document, events.first().matchId, round, position)
                    val state = (read as? ReplayReadResult.Success<HistoryRoundState>)?.value ?: break
                    add(state.toDto(networkRegistries))
                    position = HistoryRoundPosition.AfterTransaction(size - 1)
                }
            }
        }
    }
}
