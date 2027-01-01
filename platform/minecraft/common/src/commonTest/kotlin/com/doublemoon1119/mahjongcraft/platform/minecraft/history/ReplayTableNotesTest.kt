package com.doublemoon1119.mahjongcraft.platform.minecraft.history

import com.doublemoon1119.mahjongcraft.flow.common.error.platform.ExtensionFailurePolicy
import com.doublemoon1119.mahjongcraft.format.protocol.conversion.platform.DefaultNetworkDtoRegistries
import com.doublemoon1119.mahjongcraft.logic.base.FlowerTiles
import com.doublemoon1119.mahjongcraft.logic.base.Tile
import com.doublemoon1119.mahjongcraft.logic.base.TileFaceView
import com.doublemoon1119.mahjongcraft.logic.judgment.HandReadinessAnalysis
import com.doublemoon1119.mahjongcraft.logic.judgment.WaitingTileAvailability
import com.doublemoon1119.mahjongcraft.logic.judgment.WaitingTileAvailabilityIds
import com.doublemoon1119.mahjongcraft.logic.module.MahjongModuleDefinition
import com.doublemoon1119.mahjongcraft.logic.module.PublicPlayerIndicator
import com.doublemoon1119.mahjongcraft.logic.module.PublicPlayerIndicatorValue
import com.doublemoon1119.mahjongcraft.logic.registry.ComponentRegistryImpl
import com.doublemoon1119.mahjongcraft.logic.registry.platform.MahjongModuleRegistryImpl
import com.doublemoon1119.mahjongcraft.logic.table.RevealedHandSettlement
import com.doublemoon1119.mahjongcraft.logic.table.RoundConclusion
import com.doublemoon1119.mahjongcraft.logic.table.TurnPhase
import com.doublemoon1119.mahjongcraft.logic.table.layout.TileWallPlacement
import com.doublemoon1119.mahjongcraft.logic.table.layout.TileWallPlacementOffset
import com.doublemoon1119.mahjongcraft.logic.table.layout.TileWallPosition
import com.doublemoon1119.mahjongcraft.logic.table.setup.platform.GameInitializer
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.v0.RoundInfoArgument
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.v0.RoundInfoLine
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.v0.TablePropContent
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.v0.TablePropLocation
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.v0.TablePropPlacement
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.v0.TableSeatAnchor
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.v0.TableSeatOffset
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.tile.v0.TableDiscardArea
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.tile.v0.TableTileLayoutProfile
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.tile.v0.TableTileLayoutProfileDefinition
import com.doublemoon1119.mahjongcraft.platform.minecraft.extension.failure.ExtensionCallFailureReporter
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.info.RoundInfoLineCodec
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.info.RoundInfoLineDisplayRegistryImpl
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.prop.TablePropDescriberRegistryImpl
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.status.TableStatusPages
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.layout.ScatteredDiscardLayout
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.layout.TableTileLayoutProfileRegistryImpl
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.RiichiRuleModule
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiExhaustiveDrawReason
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiRuleConfig
import com.doublemoon1119.mahjongcraft.rules.testing.registerBundledNetworkDtos
import com.doublemoon1119.mahjongcraft.testing.logic.table.testRoundRandomness
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

/** 驗證牌譜保存的呈現附註。 */
class ReplayTableNotesTest {
    /** 讀寫桌上物件牌面所用的網路資料登記。 */
    private val registries = DefaultNetworkDtoRegistries().also(::registerBundledNetworkDtos)

    /** 附註寫成 JSON 後讀回內容相同。沒有標記的座位不寫。 */
    @Test
    fun `notes round trip through saved text`() {
        val notes = ReplayTableNotes(
            extraWallReach = setOf(
                TileWallPlacement(TileWallPosition(1, 3, 0)),
                TileWallPlacement(TileWallPosition(1, 4, 1), TileWallPlacementOffset(towardTableCenterTiles = 0.5)),
            ),
            scatterPatternSeed = 42,
            roundInfo = listOf(RoundInfoLine("mahjongcraft:test/title"), RoundInfoLine("mahjongcraft:test/remaining", listOf(RoundInfoArgument.Number(70)))),
            tableInfo = listOf(RoundInfoLine("mahjongcraft:test/short_title")),
            playerIndicators = mapOf(
                0 to emptyList(),
                1 to listOf(
                    PublicPlayerIndicator("mahjongcraft:test/marker"),
                    PublicPlayerIndicator("mahjongcraft:test/count", PublicPlayerIndicatorValue.Count(2)),
                    PublicPlayerIndicator("mahjongcraft:test/option", PublicPlayerIndicatorValue.Option("mahjongcraft:test/choice")),
                ),
            ),
            tableProps = listOf(
                TablePropPlacement(
                    id = "mahjongcraft:test/stick",
                    kind = "mahjongcraft:test/stick_kind",
                    content = TablePropContent.CustomVariant("thousand"),
                    location = TablePropLocation.Seat(seatIndex = 2, anchor = TableSeatAnchor.MELD_CORNER, offset = TableSeatOffset(x = 0.1, y = 0.0, z = -0.2), yawOffset = 90f),
                ),
                TablePropPlacement(
                    id = "mahjongcraft:test/indicator",
                    kind = "mahjongcraft:test/tile_kind",
                    content = TablePropContent.FaceUpTile(TileFaceView(Tile.Numeric(Tile.Suit.Character, 3))),
                    location = TablePropLocation.Center(order = 1, yaw = 180f),
                ),
            ),
            drawHandReveals = mapOf(0 to true, 1 to false),
            handAnalysis = ReplayHandAnalysis(
                readiness = mapOf(
                    2 to HandReadinessAnalysis(
                        waitingTiles = listOf(
                            WaitingTileAvailability(Tile.Numeric(Tile.Suit.Dot, 5), remainingCount = 0, winAvailability = WaitingTileAvailabilityIds.WIN_AVAILABLE),
                            WaitingTileAvailability(Tile.Honor.East, remainingCount = 3, winAvailability = "mahjongcraft:test/limited"),
                        ),
                        statusIndicatorId = "mahjongcraft:test/status",
                    ),
                    3 to HandReadinessAnalysis(waitingTiles = emptyList(), statusIndicatorId = null),
                ),
                dealInTiles = setOf(7, 30),
            ),
        )

        val decoded = ReplayTableNotes.decode(assertNotNull(notes.encode(registries)).toString(), registries)

        assertEquals(notes.copy(playerIndicators = notes.playerIndicators.filterValues { it.isNotEmpty() }), decoded)
    }

    /** 桌面中央的文字與本局資訊相同時不重複寫。沒有記錄的舊牌譜以本局資訊代替。 */
    @Test
    fun `table info falls back to the round info`() {
        val lines = listOf(RoundInfoLine("mahjongcraft:test/title"))
        val text = assertNotNull(ReplayTableNotes.EMPTY.copy(roundInfo = lines, tableInfo = lines).encode(registries)).toString()

        assertFalse("tableInfo" in text)
        assertEquals(lines, assertNotNull(ReplayTableNotes.decode(text, registries)).tableInfo)
    }

    /** 0.4.0 的日麻牌譜以自己的 key 記下剩餘張數，桌面局況面板仍認得，本局資訊維持原樣。 */
    @Test
    fun `earlier riichi replays keep their recorded remaining count`() {
        val lines = listOf("round_title", "stick_pot", "wall_remaining").map { RoundInfoLine("mahjongcraft:riichi/$it", listOf(RoundInfoArgument.Number(52))) }
        val text = """{"roundInfo":${RoundInfoLineCodec.encode(lines)}}"""
        val notes = assertNotNull(ReplayTableNotes.decode(text, registries))

        assertEquals(lines, notes.roundInfo)
        assertEquals(52, TableStatusPages.of(notes.tableInfo, hasObjects = false).remainingCount)
    }

    /** 0.4.x 台灣麻將的花牌，在桌上展示牌與聽牌分析中都讀成目前的花牌。 */
    @Test
    fun `earlier Taiwan replays show the current flower tiles`() {
        val old = """{"type":"extension","typeId":"mahjongcraft:taiwan/spring"}"""
        val prop = """["test:a","test:b",["t",{"tile":$old,"views":[],"appearanceId":null}],["c",0,0.0]]"""
        val notes = assertNotNull(ReplayTableNotes.decode("""{"props":[$prop],"hands":{"w":{"0":[null,[$old,1]]}}}""", registries))

        val spring = Tile.Extension(FlowerTiles.SPRING)
        assertEquals(TablePropContent.FaceUpTile(TileFaceView(spring)), notes.tableProps.single().content)
        assertEquals(listOf(spring), assertNotNull(notes.handAnalysis).readiness.getValue(0).waitingTiles.map { it.tile })
    }

    /** 沒有內容的附註不寫，讀回沒有附註時得到空附註。 */
    @Test
    fun `empty notes are omitted`() {
        assertNull(ReplayTableNotes.EMPTY.encode(registries))
        val nobodyWaits = ReplayTableNotes.EMPTY.copy(handAnalysis = ReplayHandAnalysis(readiness = emptyMap(), dealInTiles = emptySet()))
        assertEquals(nobodyWaits, ReplayTableNotes.decode(assertNotNull(nobodyWaits.encode(registries)).toString(), registries))
        assertEquals(ReplayTableNotes.EMPTY, ReplayTableNotes.decode(null, registries))
    }

    /** 格式不符的附註不使用。 */
    @Test
    fun `malformed notes are rejected`() {
        listOf(
            "[]",
            """{"unknown":1}""",
            """{"scatterSeed":"1"}""",
            """{"wallReach":[-1]}""",
            """{"drawHands":{"0":"yes"}}""",
            """{"indicators":{"0":[["mahjongcraft:test/count","c",-1]]}}""",
            """{"indicators":{"x":[]}}""",
            """{"props":[["mahjongcraft:test/a","mahjongcraft:test/b",["v","x"],["s",0,"NOWHERE",0,0,0,0]]]}""",
            """{"props":[["mahjongcraft:test/a","mahjongcraft:test/b",["v","x"]]]}""",
        ).forEach { text -> assertNull(ReplayTableNotes.decode(text, registries), text) }
    }

    /** 讀不出各家聽的牌時，其他附註仍可使用。 */
    @Test
    fun `malformed hand analysis leaves the other notes`() {
        listOf(
            """{"scatterSeed":1,"hands":{"x":[]}}""",
            """{"scatterSeed":1,"hands":{"d":[-1]}}""",
            """{"scatterSeed":1,"hands":{"w":{"0":[]}}}""",
            """{"scatterSeed":1,"hands":{"w":{"0":[null,["x",1]]}}}""",
        ).forEach { text ->
            val notes = assertNotNull(ReplayTableNotes.decode(text, registries), text)
            assertEquals(ReplayTableNotes.EMPTY.copy(scatterPatternSeed = 1), notes, text)
        }
    }

    /** 記錄的讓位範圍只包含目前沒有牌牆牌的格位，與規則回報的範圍合起來相同。散放牌河記下這一局的位置表種子。 */
    @Test
    fun `recorder saves reach beyond the wall and the scatter seed`() {
        val modules = riichiModules()
        val module = RiichiRuleModule(RULE_MODULE_ID, RiichiRuleConfig())
        val state = GameInitializer.initialize(Uuid.random(), List(4) { Uuid.random() }, module, randomness = testRoundRandomness()).tableState
        val standard = recorder(modules, TableTileLayoutProfileRegistryImpl()).notes(state)
        val scatteredProfiles = TableTileLayoutProfileRegistryImpl().apply {
            register(TableTileLayoutProfileDefinition(RULE_MODULE_ID, TableTileLayoutProfile(discardArea = TableDiscardArea.SCATTERED)))
        }
        val scattered = recorder(modules, scatteredProfiles).notes(state)

        val current = assertNotNull(state.physicalWallLayout).placements.values.toSet()
        val reach = assertNotNull(module.createPhysicalWallLayoutPolicy()).roundReach(state)
        assertTrue(standard.extraWallReach.none(current::contains))
        assertEquals(reach, current + standard.extraWallReach)
        assertNull(standard.scatterPatternSeed)
        assertEquals(ScatteredDiscardLayout.roundPatternSeed(state.id, state.roundSerial), scattered.scatterPatternSeed)
    }

    /** 牌摸完的流局與途中流局都記下各座位的手牌要公開或蓋起來。胡牌結束與還沒結束的桌況不記。 */
    @Test
    fun `recorder saves which hands show at every kind of draw`() {
        val module = RiichiRuleModule(RULE_MODULE_ID, RiichiRuleConfig())
        val playing = GameInitializer.initialize(Uuid.random(), List(4) { Uuid.random() }, module, randomness = testRoundRandomness()).tableState
        val shown = playing.players[1]
        val settled = playing.copy(
            publicTileEvidenceIds = shown.hand.standingTiles.mapTo(mutableSetOf()) { it.id },
            revealedHandSettlements = listOf(RevealedHandSettlement(playerId = shown.id, waitingTiles = emptySet())),
        )
        val recorder = recorder(riichiModules(), TableTileLayoutProfileRegistryImpl())
        fun hands(conclusion: RoundConclusion) = recorder.notes(settled.copy(turnPhase = TurnPhase.RoundOver(conclusion))).drawHandReveals

        val expected = mapOf(0 to false, 1 to true, 2 to false, 3 to false)
        assertEquals(expected, hands(RoundConclusion.ExhaustiveDraw(RiichiExhaustiveDrawReason.Normal, tenpaiPlayerIds = setOf(shown.id))))
        assertEquals(expected, hands(RoundConclusion.AbortiveDraw(RiichiExhaustiveDrawReason.Normal)))
        assertEquals(emptyMap(), hands(RoundConclusion.Win(setOf(shown.id))))
        assertEquals(emptyMap(), recorder.notes(playing).drawHandReveals)
    }

    /**
     * 建立只登記日麻的規則模組登記。
     *
     * @return 規則模組登記。
     */
    private fun riichiModules(): MahjongModuleRegistryImpl = MahjongModuleRegistryImpl().apply {
        register(MahjongModuleDefinition(RiichiRuleConfig::class, RULE_MODULE_ID) { config, id -> RiichiRuleModule(id, config) })
    }

    /**
     * 建立沒有本局資訊與桌上物件登記的附註來源。
     *
     * @param modules 規則模組登記。
     * @param profiles 桌面牌位配置登記。
     * @return 附註來源。
     */
    private fun recorder(modules: MahjongModuleRegistryImpl, profiles: TableTileLayoutProfileRegistryImpl): ReplayTableNotesRecorder = ReplayTableNotesRecorder(modules, profiles, TablePropDescriberRegistryImpl(ExtensionFailurePolicy.Default, ExtensionCallFailureReporter.NONE), RoundInfoLineDisplayRegistryImpl(ExtensionFailurePolicy.Default, ExtensionCallFailureReporter.NONE), ComponentRegistryImpl(), registries, ExtensionFailurePolicy.Default, ExtensionCallFailureReporter.NONE)

    /** 測試用的規則模組 ID。 */
    private companion object {
        /** 測試用的規則模組 ID。 */
        const val RULE_MODULE_ID = "mahjongcraft:riichi"
    }
}
