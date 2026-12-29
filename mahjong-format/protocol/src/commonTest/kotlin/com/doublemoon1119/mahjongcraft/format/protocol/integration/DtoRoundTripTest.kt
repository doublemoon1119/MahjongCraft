package com.doublemoon1119.mahjongcraft.format.protocol.integration
import com.doublemoon1119.mahjongcraft.flow.common.game.history.query.HistoryRuleSettings
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameCommand
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameConfig
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameFlowConfig
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RuleDecisionConfig
import com.doublemoon1119.mahjongcraft.flow.common.room.model.platform.RoomSnapshot
import com.doublemoon1119.mahjongcraft.format.protocol.api.extension.v0.DtoDefinition
import com.doublemoon1119.mahjongcraft.format.protocol.command.GameActionDto
import com.doublemoon1119.mahjongcraft.format.protocol.command.GameCommandDto
import com.doublemoon1119.mahjongcraft.format.protocol.command.toDomain
import com.doublemoon1119.mahjongcraft.format.protocol.command.toDto
import com.doublemoon1119.mahjongcraft.format.protocol.config.GameConfigDto
import com.doublemoon1119.mahjongcraft.format.protocol.config.toDomain
import com.doublemoon1119.mahjongcraft.format.protocol.config.toDto
import com.doublemoon1119.mahjongcraft.format.protocol.conversion.platform.DefaultNetworkDtoRegistries
import com.doublemoon1119.mahjongcraft.format.protocol.conversion.platform.NetworkDtoRegistries
import com.doublemoon1119.mahjongcraft.format.protocol.conversion.platform.NetworkJson
import com.doublemoon1119.mahjongcraft.format.protocol.conversion.toDomain
import com.doublemoon1119.mahjongcraft.format.protocol.conversion.toDto
import com.doublemoon1119.mahjongcraft.format.protocol.message.AutomaticControlSnapshotDto
import com.doublemoon1119.mahjongcraft.format.protocol.message.BeginEpochPayloadDto
import com.doublemoon1119.mahjongcraft.format.protocol.message.HandReadinessAnalysisDto
import com.doublemoon1119.mahjongcraft.format.protocol.message.HistoryRuleSettingsResponseDto
import com.doublemoon1119.mahjongcraft.format.protocol.message.ObserverAutomaticControlDto
import com.doublemoon1119.mahjongcraft.format.protocol.message.ObserverBaseDto
import com.doublemoon1119.mahjongcraft.format.protocol.message.ObserverViewPayloadDto
import com.doublemoon1119.mahjongcraft.format.protocol.message.SpectatorHandAnalysisDto
import com.doublemoon1119.mahjongcraft.format.protocol.message.WaitingTileAvailabilityDto
import com.doublemoon1119.mahjongcraft.format.protocol.message.decodeHistoryRuleSettingsResponse
import com.doublemoon1119.mahjongcraft.format.protocol.message.encode
import com.doublemoon1119.mahjongcraft.format.protocol.message.toDto
import com.doublemoon1119.mahjongcraft.format.protocol.model.SuitDto
import com.doublemoon1119.mahjongcraft.format.protocol.model.TileDto
import com.doublemoon1119.mahjongcraft.format.protocol.model.toDomain
import com.doublemoon1119.mahjongcraft.format.protocol.model.toDto
import com.doublemoon1119.mahjongcraft.format.protocol.rule.MahjongRuleConfigDto
import com.doublemoon1119.mahjongcraft.format.protocol.snapshot.RoomSnapshotDto
import com.doublemoon1119.mahjongcraft.format.protocol.snapshot.TableStateSnapshotDto
import com.doublemoon1119.mahjongcraft.format.protocol.snapshot.toDomain
import com.doublemoon1119.mahjongcraft.format.protocol.snapshot.toDto
import com.doublemoon1119.mahjongcraft.logic.base.GameAction
import com.doublemoon1119.mahjongcraft.logic.base.Hand
import com.doublemoon1119.mahjongcraft.logic.base.IdentifiedTile
import com.doublemoon1119.mahjongcraft.logic.base.MeldType
import com.doublemoon1119.mahjongcraft.logic.base.RelativeDirection
import com.doublemoon1119.mahjongcraft.logic.base.Tile
import com.doublemoon1119.mahjongcraft.logic.base.internal.toSnapshot
import com.doublemoon1119.mahjongcraft.logic.component.ComponentSet
import com.doublemoon1119.mahjongcraft.logic.component.ComponentViewSet
import com.doublemoon1119.mahjongcraft.logic.config.GameLength
import com.doublemoon1119.mahjongcraft.logic.config.MahjongRuleConfig
import com.doublemoon1119.mahjongcraft.logic.config.MultiRonPolicy
import com.doublemoon1119.mahjongcraft.logic.config.RonResolution
import com.doublemoon1119.mahjongcraft.logic.config.ScoreConfig
import com.doublemoon1119.mahjongcraft.logic.judgment.WaitingTileAvailabilityIds
import com.doublemoon1119.mahjongcraft.logic.table.DiscardPile
import com.doublemoon1119.mahjongcraft.logic.table.DiscardPile.DiscardEntry
import com.doublemoon1119.mahjongcraft.logic.table.PlainDiscardPile
import com.doublemoon1119.mahjongcraft.logic.table.PlayerTileAreas
import com.doublemoon1119.mahjongcraft.logic.table.TilePose
import com.doublemoon1119.mahjongcraft.logic.table.TilePoseState
import com.doublemoon1119.mahjongcraft.logic.table.TileWall
import com.doublemoon1119.mahjongcraft.logic.table.layout.TileWallPhysicalLayout
import com.doublemoon1119.mahjongcraft.logic.table.layout.TileWallPlacement
import com.doublemoon1119.mahjongcraft.logic.table.layout.TileWallPosition
import com.doublemoon1119.mahjongcraft.logic.table.toSnapshot
import com.doublemoon1119.mahjongcraft.rules.riichi.flow.RiichiGameCommand
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.action.RIICHI_GAME_ACTION
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.component.RiichiDeclaration
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.component.RiichiDeclarationKind
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.component.RiichiDiscardComponents
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.component.RiichiDiscardPile
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.component.RiichiPaoLiability
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.component.RiichiPaoYaku
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.component.RiichiPendingKanDoraReveal
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.component.RiichiPlayerComponentViews
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.component.RiichiPlayerComponents
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.component.RiichiWallProgress
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiExhaustiveDrawReason
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiRuleConfig
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.tile.RiichiTileValues
import com.doublemoon1119.mahjongcraft.rules.riichi.testing.FakeRiichiTableStateFactory
import com.doublemoon1119.mahjongcraft.rules.riichi.testing.riichiDeclarationComponents
import com.doublemoon1119.mahjongcraft.rules.riichi.testing.riichiTableComponents
import com.doublemoon1119.mahjongcraft.rules.taiwan.flow.TaiwanDeclareReadyCommand
import com.doublemoon1119.mahjongcraft.rules.taiwan.logic.config.TaiwanExhaustiveDrawReason
import com.doublemoon1119.mahjongcraft.rules.taiwan.logic.config.TaiwanRuleConfig
import com.doublemoon1119.mahjongcraft.rules.taiwan.logic.tile.TaiwanTileTypes
import com.doublemoon1119.mahjongcraft.rules.testing.registerBundledNetworkDtos
import com.doublemoon1119.mahjongcraft.testing.logic.base.FakeMeldFactory
import com.doublemoon1119.mahjongcraft.testing.logic.table.FakeMahjongPlayerFactory
import kotlinx.serialization.PolymorphicSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.jsonObject
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds
import kotlin.uuid.Uuid
/**
 * 驗證 `:mahjong-format-protocol` 的 DTO 來回（領域物件 → DTO → JSON → 解碼 → DTO → 領域物件）不失真。
 *
 * 刻意全部使用真正的 [RiichiRuleConfig]/[TaiwanRuleConfig] 等規則實作建構測試資料，不使用
 * `mahjong-logic/testing` 裡的 `FakeMahjongRuleConfig`/`FakeGameLength`/`FakeScoreConfig`/
 * `FakeDiscardPile`——那些是測試專用型別，本來就不會（也不該）註冊進正式的
 * [NetworkDtoRegistries]。
 */
class DtoRoundTripTest {

    private lateinit var json: NetworkJson
    private lateinit var registries: NetworkDtoRegistries

    @BeforeTest
    fun setUp() {
        registries = DefaultNetworkDtoRegistries().apply {
            registerBundledNetworkDtos(this)
        }
        json = NetworkJson(registries)
    }

    @Test
    fun `test Json created before DTO registration observes later registrations`() {
        val lateRegistries = DefaultNetworkDtoRegistries()
        val earlyJson = NetworkJson(lateRegistries)
        registerBundledNetworkDtos(lateRegistries)
        lateRegistries.freeze()

        val config = GameConfig(RiichiRuleConfig())
        val encoded = earlyJson.encodeToString(GameConfigDto.serializer(), config.toDto(lateRegistries))
        val decoded = earlyJson.decodeFromString(GameConfigDto.serializer(), encoded).toDomain(lateRegistries)

        assertEquals(config, decoded)
    }

    @Test
    fun `test history rule settings response round-trips registered game config`() {
        val config = GameConfig(RiichiRuleConfig())
        val response = HistoryRuleSettingsResponseDto(
            requestId = "history-rules",
            config = HistoryRuleSettings(config).toDto(registries),
            errorCode = null,
        )

        val encoded = response.encode(json)
        val decoded = encoded.decodeHistoryRuleSettingsResponse(json)

        assertEquals(response, decoded)
        assertEquals(config, HistoryRuleSettings(decoded.config!!.toDomain(registries)).config)
    }

    /** 封包寫出的型別名稱是明確指定的名稱，不是類別全名；開放註冊的規則型別帶有規則的命名空間。 */
    @Test
    fun `encoded type names are the declared serial names`() {
        val config = json.encodeToString(GameConfigDto.serializer(), GameConfig(RiichiRuleConfig()).toDto(registries))
        val draw = json.encodeToString(GameCommandDto.serializer(), GameCommand.Draw.toDto(registries))
        val exhaustiveDraw = json.encodeToString(
            serializer = GameCommandDto.serializer(),
            value = GameCommand.DeclareExhaustiveDraw(RiichiExhaustiveDrawReason.KyuushuKyuuhai).toDto(registries),
        )

        assertTrue(""""type":"mahjongcraft:riichi/rule_config"""" in config, config)
        assertTrue(""""type":"mahjongcraft:riichi/game_length/one_game"""" in config, config)
        assertTrue(""""type":"draw"""" in draw, draw)
        assertTrue(""""type":"mahjongcraft:riichi/exhaustive_draw_reason/kyuushu_kyuuhai"""" in exhaustiveDraw, exhaustiveDraw)
        listOf(config, draw, exhaustiveDraw).forEach { encoded -> assertFalse("com.doublemoon1119" in encoded, encoded) }
    }

    @Test
    fun `test GameCommand round-trips through every variant`() {
        val tileId = Uuid.random()
        val selectedTileIds = listOf(Uuid.random(), Uuid.random())
        val commands = listOf(
            GameCommand.Draw,
            GameCommand.Discard(tileId),
            GameCommand.Extension(RiichiGameCommand(tileId)),
            GameCommand.Tsumo,
            GameCommand.Kan(GameAction.KanType.CLOSED_KAN, tileId),
            GameCommand.RespondToDiscard(GameAction.Ron(tileId), tileId),
            GameCommand.RespondToDiscard(GameAction.Pon(tileId, selectedTileIds), Uuid.random(), selectedTileIds),
            GameCommand.RespondToDiscard(RIICHI_GAME_ACTION, Uuid.random(), selectedTileIds),
            GameCommand.RespondToRobbing(GameAction.Pass, Uuid.random()),
            GameCommand.DeclareExhaustiveDraw(RiichiExhaustiveDrawReason.KyuushuKyuuhai),
        )

        commands.forEach { command ->
            val encoded = json.encodeToString(GameCommandDto.serializer(), command.toDto(registries))
            val decoded = json.decodeFromString(GameCommandDto.serializer(), encoded).toDomain(registries)
            assertEquals(command, decoded, "GameCommand round-trip failed for $command")
        }
    }

    /** 內建規則的立直與台麻聽牌指令只接受標準寫法的牌 ID，大寫或沒有連字號的寫法會被拒絕。 */
    @Test
    fun `test bundled extension commands reject non-canonical tile IDs`() {
        val tileId = Uuid.parse("0f8e9d7c-6b5a-4c3d-8e2f-1a0b9c8d7e6f")
        listOf(GameCommand.Extension(RiichiGameCommand(tileId)), GameCommand.Extension(TaiwanDeclareReadyCommand(tileId))).forEach { command ->
            val encoded = json.encodeToString(GameCommandDto.serializer(), command.toDto(registries))
            assertEquals(command, json.decodeFromString(GameCommandDto.serializer(), encoded).toDomain(registries))
            listOf(tileId.toString().uppercase(), tileId.toHexString()).forEach { alias ->
                val aliased = json.decodeFromString(GameCommandDto.serializer(), encoded.replace(tileId.toString(), alias))
                assertFailsWith<IllegalArgumentException>("$command with $alias") { aliased.toDomain(registries) }
            }
        }
    }

    @Test
    fun `test GameAction round-trips through every variant including each RiichiExhaustiveDrawReason leaf`() {
        val tileId = Uuid.random()
        val withTiles = listOf(Uuid.random(), Uuid.random())
        val actions = listOf(
            GameAction.GameStarted,
            GameAction.RoundStarted,
            GameAction.Draw,
            GameAction.Discard(tileId),
            GameAction.Chi(tileId, withTiles),
            GameAction.Pon(tileId, withTiles),
            GameAction.Kan(GameAction.KanType.OPEN_KAN, tileId, withTiles),
            GameAction.Ron(tileId),
            GameAction.Tsumo,
            RIICHI_GAME_ACTION,
            GameAction.Pass,
            GameAction.ExhaustiveDraw(RiichiExhaustiveDrawReason.Normal),
            GameAction.ExhaustiveDraw(RiichiExhaustiveDrawReason.KyuushuKyuuhai),
            GameAction.ExhaustiveDraw(RiichiExhaustiveDrawReason.SuufonRenda),
            GameAction.ExhaustiveDraw(RiichiExhaustiveDrawReason.SuukanNagare),
            GameAction.ExhaustiveDraw(RiichiExhaustiveDrawReason.SuuchaRiichi),
            GameAction.ExhaustiveDraw(RiichiExhaustiveDrawReason.SanchaHou),
            GameAction.ExhaustiveDraw(TaiwanExhaustiveDrawReason.Normal),
            GameAction.ExhaustiveDraw(TaiwanExhaustiveDrawReason.NoSupplementalTile),
            GameAction.ExhaustiveDraw(TaiwanExhaustiveDrawReason.FourKans),
            GameAction.ExhaustiveDraw(TaiwanExhaustiveDrawReason.FourWinds),
        )

        actions.forEach { action ->
            val encoded = json.encodeToString(GameActionDto.serializer(), action.toDto(registries))
            val decoded = json.decodeFromString(GameActionDto.serializer(), encoded).toDomain(registries)
            assertEquals(action, decoded, "GameAction round-trip failed for $action")
        }
    }

    @Test
    fun `test TableStateSnapshot round-trips with a real RiichiRuleConfig`() {
        val riichiPlayer = FakeMahjongPlayerFactory.create(
            hand = Hand(tiles = listOf(redFive(Tile.Suit.Character))),
            discardPile = RiichiDiscardPile(
                _entries = listOf(DiscardEntry(tile = IdentifiedTile(Uuid.random(), Tile.Honor.East), components = RiichiDiscardComponents.declaration())),
            ),
            components = ComponentSet.EMPTY.with(RiichiPlayerComponents.PAO_LIABILITY, RiichiPaoLiability(RiichiPaoYaku.Daisuushii, RelativeDirection.Across)).merge(
                higher = riichiDeclarationComponents(
                    declarationTile = IdentifiedTile(Uuid.random(), Tile.Honor.East),
                    isIppatsu = true,
                ),
            ),
        )
        val wallTile = IdentifiedTile(Uuid.random(), Tile.Honor.White)
        val tableState = FakeRiichiTableStateFactory.create(
            players = listOf(riichiPlayer),
            config = RiichiRuleConfig(),
            tileWall = TileWall(listOf(wallTile)),
            physicalWallLayout = TileWallPhysicalLayout(
                placements = mapOf(wallTile.id to TileWallPlacement(TileWallPosition(2, 4, 1))),
            ),
            components = riichiTableComponents(
                potPoints = 2000,
                wallProgress = RiichiWallProgress(
                    completedSupplementalDrawCount = 3,
                    revealedKanDoraCount = 1,
                    pendingKanDoraReveals = listOf(
                        RiichiPendingKanDoraReveal(riichiPlayer.id, GameAction.KanType.ADDED_KAN, 2),
                        RiichiPendingKanDoraReveal(riichiPlayer.id, GameAction.KanType.OPEN_KAN, 3),
                    ),
                ),
            ),
        )
        val setAsideTile = IdentifiedTile(Uuid.random(), Tile.Honor.North)
        val snapshot = tableState.copy(players = listOf(riichiPlayer.copy(tileAreas = PlayerTileAreas.EMPTY.withArea("test:aside", listOf(setAsideTile))))).toSnapshot(setOf(riichiPlayer.id))
        val snapshotDto = snapshot.toDto(registries)

        val encoded = json.encodeToString(TableStateSnapshotDto.serializer(), snapshotDto)
        val decodedDto = json.decodeFromString(TableStateSnapshotDto.serializer(), encoded)
        // DiscardPile.DiscardEntry/DiscardEntry 沒有 equals()，改比對來回前後的 DTO
        // （DTO 都是 data class，有結構化相等），不比對還原後的領域物件。
        assertEquals(snapshotDto, decodedDto)
        assertEquals(snapshot.physicalWallLayout, decodedDto.toDomain(registries).physicalWallLayout)
        assertEquals(listOf(setAsideTile.toSnapshot(true)), decodedDto.toDomain(registries).players.single().setAsideTiles)
    }

    /** 副露的朝下牌張在網路編解碼後保留，暗槓仍是兩端朝下。 */
    @Test
    fun `test meld face down tiles round-trip through network DTOs`() {
        val kanTiles = List(4) { IdentifiedTile(Uuid.random(), Tile.Honor.Green) }
        val player = FakeMahjongPlayerFactory.create(
            hand = Hand(melds = listOf(FakeMeldFactory.create(type = MeldType.ClosedKan, tiles = kanTiles))),
            discardPile = RiichiDiscardPile(emptyList()),
        )
        val snapshot = FakeRiichiTableStateFactory.create(players = listOf(player), config = RiichiRuleConfig())
            .toSnapshot(setOf(player.id))
        val encoded = json.encodeToString(TableStateSnapshotDto.serializer(), snapshot.toDto(registries))
        val decoded = json.decodeFromString(TableStateSnapshotDto.serializer(), encoded).toDomain(registries)

        assertEquals(setOf(kanTiles.first().id, kanTiles.last().id), decoded.players.single().hand.melds.single().faceDownTileIds)
    }

    /** 公開宣告可經網路往返，未交付的私人組件仍不存在。 */
    @Test
    fun `public declaration views round trip without private furiten`() {
        val declaration = RiichiDeclaration(RiichiDeclarationKind.RIICHI, Uuid.random(), true)
        val player = FakeMahjongPlayerFactory.create(discardPile = RiichiDiscardPile(emptyList()))
        val tableSnapshot = FakeRiichiTableStateFactory.create(players = listOf(player), config = RiichiRuleConfig())
            .toSnapshot(setOf(player.id)).let { snapshot ->
                snapshot.copy(
                    players = snapshot.players.map {
                        it.copy(componentViews = ComponentViewSet.EMPTY.with(RiichiPlayerComponentViews.DECLARATION, declaration))
                    },
                )
            }
        val encoded = json.encodeToString(TableStateSnapshotDto.serializer(), tableSnapshot.toDto(registries))
        val decoded = json.decodeFromString(TableStateSnapshotDto.serializer(), encoded).toDomain(registries)
        assertEquals(declaration, decoded.players.single().componentViews[RiichiPlayerComponentViews.DECLARATION])
        assertNull(decoded.players.single().componentViews[RiichiPlayerComponentViews.PERMANENT_FURITEN])
    }

    /** 公開的手牌與平放姿態分別通過網路格式往返，不依動作名稱重建。 */
    @Test
    fun `revealed hand tiles and per tile poses round trip independently`() {
        val tile = IdentifiedTile(Uuid.random(), Tile.Honor.East)
        val player = FakeMahjongPlayerFactory.create(hand = Hand(tiles = listOf(tile)), discardPile = RiichiDiscardPile(emptyList()))
        val snapshot = FakeRiichiTableStateFactory.create(
            players = listOf(player),
            config = RiichiRuleConfig(),
        ).toSnapshot(emptySet()).copy(
            publicTileIds = setOf(tile.id),
            tilePoseStates = listOf(TilePoseState(tile.id, TilePose.FACE_UP)),
        )
        val encoded = json.encodeToString(TableStateSnapshotDto.serializer(), snapshot.toDto(registries))
        val decoded = json.decodeFromString(TableStateSnapshotDto.serializer(), encoded).toDomain(registries)

        assertEquals(snapshot, decoded)
        val upright = snapshot.copy(tilePoseStates = emptyList())
        assertEquals(upright, upright.toDto(registries).toDomain(registries))
    }

    @Test
    @Suppress("DEPRECATION") // 台灣麻將在 0.5.0 改用 FlowerTiles 之前仍使用這些花牌。
    fun `test TableStateSnapshot round-trips with a real TaiwanRuleConfig`() {
        val taiwanPlayer = FakeMahjongPlayerFactory.create(
            hand = Hand(tiles = TaiwanTileTypes.createAll().map { IdentifiedTile(Uuid.random(), it) }),
            discardPile = PlainDiscardPile(
                entries = listOf(DiscardPile.DiscardEntry(IdentifiedTile(Uuid.random(), Tile.Numeric(Tile.Suit.Dot, 3)))),
            ),
        )
        val tableState = FakeRiichiTableStateFactory.create(
            players = listOf(taiwanPlayer),
            config = TaiwanRuleConfig(kanClearsPassedWin = true, generalReadyDeclaration = true, paoLiability = true),
        )
        val snapshot = tableState.toSnapshot(setOf(taiwanPlayer.id))
        val snapshotDto = snapshot.toDto(registries)

        val encoded = json.encodeToString(TableStateSnapshotDto.serializer(), snapshotDto)
        val decodedDto = json.decodeFromString(TableStateSnapshotDto.serializer(), encoded)
        assertEquals(snapshotDto, decodedDto)
    }

    /** 驗證八張台灣花牌皆以穩定 Extension ID 通過網路 DTO 往返。 */
    @Test
    @Suppress("DEPRECATION") // 台灣麻將在 0.5.0 改用 FlowerTiles 之前仍使用這些花牌。
    fun `test Taiwanese flower extensions round-trip through network DTOs`() {
        TaiwanTileTypes.createAll().forEach { flower ->
            val encoded = json.encodeToString(TileDto.serializer(), flower.toDto())
            val restored = json.decodeFromString(TileDto.serializer(), encoded).toDomain()

            assertEquals(flower, restored)
        }
    }

    @Test
    fun `test RoomSnapshot round-trips`() {
        val hostId = Uuid.random()
        val snapshot = RoomSnapshot(
            id = Uuid.random(),
            hostId = hostId,
            gameConfig = GameConfig(RiichiRuleConfig()),
            playerIds = listOf(hostId, Uuid.random()),
            readyPlayerIds = listOf(hostId),
            aiPlayerIds = emptyList(),
            canStart = false,
            isHost = true,
            isInRoom = true,
        )

        val encoded = json.encodeToString(RoomSnapshotDto.serializer(), snapshot.toDto(registries))
        val decoded = json.decodeFromString(RoomSnapshotDto.serializer(), encoded).toDomain(registries)
        assertEquals(snapshot, decoded)
    }

    @Test
    fun `test observer view payloads round-trip for every base`() {
        val player = FakeMahjongPlayerFactory.create(discardPile = RiichiDiscardPile())
        val gameSnapshot = FakeRiichiTableStateFactory.create(players = listOf(player), config = RiichiRuleConfig())
            .toSnapshot(setOf(player.id))
        val roomSnapshot = RoomSnapshot(
            id = Uuid.random(),
            hostId = player.id,
            gameConfig = GameConfig(RiichiRuleConfig()),
            playerIds = listOf(player.id),
            readyPlayerIds = emptyList(),
            aiPlayerIds = emptyList(),
            canStart = false,
            isHost = true,
            isInRoom = true,
        )
        val bases = listOf(
            ObserverBaseDto.Hidden,
            ObserverBaseDto.Vacant,
            ObserverBaseDto.Room(roomSnapshot.toDto(registries)),
            ObserverBaseDto.Game(
                matchId = Uuid.random().toString(),
                openingGeneration = 2L,
                revision = 43L,
                config = GameConfig(RiichiRuleConfig()).toDto(registries),
                snapshot = gameSnapshot.toDto(registries),
                aiPlayerIds = listOf(Uuid.random().toString()),
                ruleDecision = null,
                handReadinessAnalysis = HandReadinessAnalysisDto(
                    ruleModuleId = "mahjongcraft:riichi",
                    waitingTiles = listOf(
                        element = WaitingTileAvailabilityDto(
                            tile = TileDto.Numeric(SuitDto.CHARACTER, 1),
                            remainingCount = 2,
                            winAvailability = WaitingTileAvailabilityIds.WIN_AVAILABLE,
                        ),
                    ),
                    statusIndicatorId = "mahjongcraft:riichi/discard_furiten",
                ),
                spectatorHandAnalysis = SpectatorHandAnalysisDto(
                    readiness = mapOf(
                        pair = player.id.toString() to HandReadinessAnalysisDto(ruleModuleId = "mahjongcraft:riichi", waitingTiles = emptyList(), statusIndicatorId = null),
                    ),
                    dealInTileIds = listOf(Uuid.random().toString()),
                ),
            ),
        )
        val automaticControl = ObserverAutomaticControlDto.Active(
            snapshot = AutomaticControlSnapshotDto(
                gameId = Uuid.random().toString(),
                matchId = Uuid.random().toString(),
                ruleModuleId = "mahjongcraft:riichi",
                revision = 3L,
                supportedControlIds = setOf("example:auto_one"),
                enabledControlIds = setOf("example:auto_one"),
                forcedControlIds = setOf("example:auto_one"),
            ),
        )
        val payloads = bases.map { base -> ObserverViewPayloadDto(venueId = Uuid.random().toString(), epoch = 7L, base = base, automaticControl = ObserverAutomaticControlDto.None) } +
            ObserverViewPayloadDto(venueId = Uuid.random().toString(), epoch = 7L, base = null, automaticControl = automaticControl) +
            ObserverViewPayloadDto(venueId = Uuid.random().toString(), epoch = 7L, base = ObserverBaseDto.Vacant, automaticControl = null) +
            ObserverViewPayloadDto(venueId = Uuid.random().toString(), epoch = null, base = ObserverBaseDto.Removed, automaticControl = null)
        payloads.forEach { payload ->
            val encoded = json.encodeToString(ObserverViewPayloadDto.serializer(), payload)
            assertEquals(payload, json.decodeFromString(ObserverViewPayloadDto.serializer(), encoded))
        }
        val epoch = BeginEpochPayloadDto(epoch = 8L)
        assertEquals(epoch, json.decodeFromString(BeginEpochPayloadDto.serializer(), json.encodeToString(BeginEpochPayloadDto.serializer(), epoch)))
    }

    /** 場地移除不帶同步輪次與自動操作；一般視圖一定帶同步輪次。違反的內容建構與解碼都會被拒絕。 */
    @Test
    fun `observer view epochs follow the removed venue contract`() {
        val venueId = Uuid.random().toString()
        val removed = json.decodeFromString(
            deserializer = ObserverViewPayloadDto.serializer(),
            string = """{"venueId":"$venueId","epoch":null,"base":{"type":"${ObserverBaseDto.Removed.serializer().descriptor.serialName}"},"automaticControl":null}""",
        )

        assertEquals(ObserverViewPayloadDto(venueId, epoch = null, base = ObserverBaseDto.Removed, automaticControl = null), removed)
        assertFailsWith<IllegalArgumentException> { ObserverViewPayloadDto(venueId, epoch = 1L, base = ObserverBaseDto.Removed, automaticControl = null) }
        assertFailsWith<IllegalArgumentException> {
            ObserverViewPayloadDto(venueId, epoch = null, base = ObserverBaseDto.Removed, automaticControl = ObserverAutomaticControlDto.None)
        }
        assertFailsWith<IllegalArgumentException> { ObserverViewPayloadDto(venueId, epoch = null, base = ObserverBaseDto.Vacant, automaticControl = null) }
        assertFailsWith<IllegalArgumentException> { ObserverViewPayloadDto(venueId, epoch = null, base = null, automaticControl = ObserverAutomaticControlDto.None) }
        assertFailsWith<IllegalArgumentException> {
            json.decodeFromString(ObserverViewPayloadDto.serializer(), """{"venueId":"$venueId","epoch":null,"base":null,"automaticControl":null}""")
        }
    }

    /** 送出的場地移除明確寫出值為 `null` 的同步輪次；缺少輪次欄位或輪次與自動操作組合不合法的內容解碼時都被拒絕。 */
    @Test
    fun `observer view epoch is always written and required on decode`() {
        val venueId = Uuid.random().toString()
        val removedType = ObserverBaseDto.Removed.serializer().descriptor.serialName
        val vacantType = ObserverBaseDto.Vacant.serializer().descriptor.serialName
        val encoded = json.encodeToString(
            serializer = ObserverViewPayloadDto.serializer(),
            value = ObserverViewPayloadDto(venueId, epoch = null, base = ObserverBaseDto.Removed, automaticControl = null),
        )

        val fields = Json.parseToJsonElement(encoded).jsonObject
        assertEquals(JsonNull, fields["epoch"])
        assertEquals(JsonNull, fields["automaticControl"])
        listOf(
            """{"venueId":"$venueId","base":{"type":"$removedType"},"automaticControl":null}""",
            """{"venueId":"$venueId","base":{"type":"$vacantType"},"automaticControl":null}""",
            """{"venueId":"$venueId","epoch":3,"base":{"type":"$removedType"},"automaticControl":null}""",
            """{"venueId":"$venueId","epoch":null,"base":{"type":"$removedType"},"automaticControl":{"type":"${ObserverAutomaticControlDto.None.serializer().descriptor.serialName}"}}""",
            """{"venueId":"$venueId","epoch":null,"base":{"type":"$vacantType"},"automaticControl":null}""",
        ).forEach { string ->
            assertFailsWith<IllegalArgumentException>(message = string) { json.decodeFromString(ObserverViewPayloadDto.serializer(), string) }
        }
    }

    @Test
    fun `test a third-party MahjongRuleConfig can register itself and round-trip without touching this module`() {
        registries.ruleConfig.register(
            definition = DtoDefinition(
                domainClass = ThirdPartyRuleConfig::class,
                dtoClass = ThirdPartyRuleConfigDto::class,
                serializer = ThirdPartyRuleConfigDto.serializer(),
                toDto = { it.toThirdPartyDto() },
                toDomain = { it.toThirdPartyDomain() },
            ),
        )

        val thirdPartyJson = NetworkJson(registries)
        val config: MahjongRuleConfig = ThirdPartyRuleConfig()
        val configDto = config.toDto(registries)

        // ThirdPartyRuleConfig.scoreConfig/gameLength 預設為匿名物件（沒有 equals()），改比對
        // 來回前後的 DTO，不比對還原後的領域物件。
        val configSerializer = PolymorphicSerializer(MahjongRuleConfigDto::class)
        val encoded = thirdPartyJson.encodeToString(configSerializer, configDto)
        val decodedDto = thirdPartyJson.decodeFromString(configSerializer, encoded)
        assertEquals(configDto, decodedDto)
    }

    /** 規則選擇設定為 null 或明確秒數時，都可經網路 JSON 完整往返。 */
    @Test
    fun `game flow rule decision is optional in network round trip`() {
        val configs = listOf(
            GameConfig(
                ruleConfig = RiichiRuleConfig(),
                flowConfig = GameFlowConfig(),
            ),
            GameConfig(
                ruleConfig = RiichiRuleConfig(),
                flowConfig = GameFlowConfig(ruleDecision = RuleDecisionConfig(47.seconds)),
            ),
        )

        configs.forEach { config ->
            val dto = config.toDto(registries)
            val encoded = json.encodeToString(GameConfigDto.serializer(), dto)
            val decoded = json.decodeFromString(GameConfigDto.serializer(), encoded)
            assertEquals(config.flowConfig, decoded.toDomain(registries).flowConfig)
        }
    }
}

/**
 * 假裝是第三方規則模組的最小 [MahjongRuleConfig] 實作，只用於驗證 [NetworkDtoRegistries] 真的
 * 對外開放，不是名義上開放、實際上寫死日麻/台麻兩種。
 *
 * @property initialHandSize 每位玩家的起始手牌張數。
 * @property reservedTileCount 規則保留區的牌張數。
 * @property scoreConfig 測試用分數配置。
 * @property gameLength 測試用對局長度。
 * @property minimumWinConstraint 和牌所需的最低限制值。
 * @property minPlayers 允許的最少玩家數。
 * @property maxPlayers 允許的最多玩家數。
 * @property multiRonPolicy 多家同時和牌時的處理方式。
 * @property revealsClosedKanTiles 是否公開暗槓相關牌張。
 */
private data class ThirdPartyRuleConfig(
    override val initialHandSize: Int = 13,
    override val reservedTileCount: Int = 14,
    override val scoreConfig: ScoreConfig = object : ScoreConfig {
        override val initialScore: Int = 1000
        override val bustThreshold: Int? = null
    },
    override val gameLength: GameLength = object : GameLength {
        override val totalRounds: Int = 1
    },
    override val minimumWinConstraint: Int = 0,
    override val minPlayers: Int = 2,
    override val maxPlayers: Int = 2,
    override val multiRonPolicy: MultiRonPolicy = MultiRonPolicy(RonResolution.ALL_WINNERS, RonResolution.ALL_WINNERS),
    override val revealsClosedKanTiles: Boolean = true,
) : MahjongRuleConfig

/**
 * 第三方規則配置的最小網路 DTO，只保留 round-trip 測試需要的配置欄位。
 *
 * @property initialHandSize 每位玩家的起始手牌張數。
 * @property reservedTileCount 規則保留區的牌張數。
 * @property minimumWinConstraint 和牌所需的最低限制值。
 * @property minPlayers 允許的最少玩家數。
 * @property maxPlayers 允許的最多玩家數。
 */
@Serializable
private data class ThirdPartyRuleConfigDto(
    val initialHandSize: Int,
    val reservedTileCount: Int,
    val minimumWinConstraint: Int,
    val minPlayers: Int,
    val maxPlayers: Int,
) : MahjongRuleConfigDto

/**
 * 將第三方規則配置轉為測試用網路 DTO。
 *
 * @receiver 要轉換的第三方規則配置。
 * @return 對應的測試用網路 DTO。
 */
private fun ThirdPartyRuleConfig.toThirdPartyDto() = ThirdPartyRuleConfigDto(
    initialHandSize = initialHandSize,
    reservedTileCount = reservedTileCount,
    minimumWinConstraint = minimumWinConstraint,
    minPlayers = minPlayers,
    maxPlayers = maxPlayers,
)

/**
 * 將測試用網路 DTO 還原為第三方規則配置。
 *
 * @receiver 要還原的測試用網路 DTO。
 * @return 對應的第三方規則配置。
 */
private fun ThirdPartyRuleConfigDto.toThirdPartyDomain() = ThirdPartyRuleConfig(
    initialHandSize = initialHandSize,
    reservedTileCount = reservedTileCount,
    minimumWinConstraint = minimumWinConstraint,
    minPlayers = minPlayers,
    maxPlayers = maxPlayers,
)

/**
 * 建立帶赤寶牌特性與赤五外觀的牌張。
 *
 * @param suit 赤五的花色。
 * @return 新的赤五牌張。
 */
private fun redFive(suit: Tile.Suit): IdentifiedTile = RiichiTileValues.redFive(suit).let { IdentifiedTile(Uuid.random(), it.tile, it.components) }
