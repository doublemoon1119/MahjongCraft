package com.doublemoon1119.mahjongcraft.flow.server.game.simulation

import com.doublemoon1119.mahjongcraft.flow.common.game.event.PublicGameActionIds
import com.doublemoon1119.mahjongcraft.flow.common.game.history.HistoryFact
import com.doublemoon1119.mahjongcraft.flow.common.game.history.platform.HistoryOutboxEvent
import com.doublemoon1119.mahjongcraft.flow.common.game.history.replay.HistoryRoundPosition
import com.doublemoon1119.mahjongcraft.flow.common.game.history.replay.HistoryRoundState
import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.flow.common.game.model.PendingGameTransition
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RuleDecisionSubmission
import com.doublemoon1119.mahjongcraft.format.persistence.core.persistenceJson
import com.doublemoon1119.mahjongcraft.format.persistence.history.HistoryOutboxEventPersistenceDto
import com.doublemoon1119.mahjongcraft.format.persistence.history.HistoryRecordingPersistenceMapper
import com.doublemoon1119.mahjongcraft.format.persistence.history.replay.CompactReplayCodec
import com.doublemoon1119.mahjongcraft.format.persistence.history.replay.CompactReplayRoundReader
import com.doublemoon1119.mahjongcraft.format.persistence.history.replay.ReplayPresentationNotes
import com.doublemoon1119.mahjongcraft.format.persistence.history.replay.ReplayReadResult
import com.doublemoon1119.mahjongcraft.format.persistence.migration.buildBuiltInHistoryEventMigrations
import com.doublemoon1119.mahjongcraft.format.persistence.state.AuthoritativeStatePersistenceCodec
import com.doublemoon1119.mahjongcraft.format.persistence.state.DecodedAuthoritativeState
import com.doublemoon1119.mahjongcraft.format.testing.FormatContractFiles
import com.doublemoon1119.mahjongcraft.logic.base.FlowerTiles
import com.doublemoon1119.mahjongcraft.logic.base.GameAction
import com.doublemoon1119.mahjongcraft.logic.base.Tile
import com.doublemoon1119.mahjongcraft.logic.table.RoundConclusion
import com.doublemoon1119.mahjongcraft.logic.table.TableState
import com.doublemoon1119.mahjongcraft.logic.table.TurnPhase
import com.doublemoon1119.mahjongcraft.rules.hongkong.flow.server.HongKongFlowerRuleDecisionResolver
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.HongKongRuleModule
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.config.HongKongRuleConfig
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.config.HongKongRuleModuleIds
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.flower.HongKongFlowerRuleDecisionIds
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.config.SichuanPlayerTileAreaIds
import com.doublemoon1119.mahjongcraft.rules.testing.bundledComponentValidator
import com.doublemoon1119.mahjongcraft.rules.testing.bundledPersistenceRegistries
import com.doublemoon1119.mahjongcraft.testing.flow.bundled.failOnSkippedHistoryEvent
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

/**
 * 已發布版本寫出的對局存檔，讀回後能以目前的流程打完。
 *
 * - 存檔由當時發布的程式寫出，放在 `samples/<版本>/`，不隨目前的格式更新。
 * - 從讀回到整場結束，模擬器觀察到的每個桌況，牌都不能多、不能少，也不能同時在兩個地方。
 */
class ReleasedSaveSimulationTest {
    /** 登記了內建規則的保存轉換。 */
    private val registries = bundledPersistenceRegistries()

    /** 讀寫對局存檔。 */
    private val codec = AuthoritativeStatePersistenceCodec(
        registries = registries,
        componentValidator = bundledComponentValidator(),
        skippedHistoryEventReporter = failOnSkippedHistoryEvent,
    )

    /** 讀寫牌譜事件。 */
    private val mapper = HistoryRecordingPersistenceMapper(registries)

    /** 0.4.0 三人日麻進行中的存檔能打完整場。 */
    @Test
    fun `a three player riichi match saved by 0_4_0 plays to its end`() = runTest {
        playToEnd(readGame("samples/v0.4.0/authoritative-state-riichi-three-player.json"))
    }

    /** 0.4.0 開著牌譜記錄的存檔能打完整場，尚未交給牌譜資料庫的事件也都能讀回。 */
    @Test
    fun `a riichi match with pending history saved by 0_4_0 plays to its end`() = runTest {
        val path = "samples/v0.4.0/authoritative-state-with-history.json"
        assertTrue(readState(path).historyRecordingState.pendingEvents.isNotEmpty(), "The pending history events were not read")

        playToEnd(readGame(path))
    }

    /** 0.4.0 四川麻將進行中的一般存檔能打完整場。 */
    @Test
    fun `a Sichuan match saved by 0_4_0 plays to its end`() = runTest {
        playToEnd(readGame("samples/v0.4.0/authoritative-state-sichuan.json"))
    }

    /** 0.4.0 血流成河剛自摸、停在和牌後等待的存檔能打完整場，自摸的牌移到贏家面前。 */
    @Test
    fun `a blood flow match saved by 0_4_0 right after a self draw plays to its end`() = runTest {
        val game = readGame("samples/v0.4.0/authoritative-state-sichuan-blood-flow-self-draw.json")
        val wait = assertIs<PendingGameTransition.AwaitContinuationPresentation>(game.pendingTransition)
        assertNull(wait.wonTile, "The 0.4.0 save must not name the tile to move")
        val winner = game.tableState.players.single { it.actionHistory.lastOrNull() == GameAction.Tsumo }
        val wonTile = assertNotNull(winner.hand.lastDrawn, "The self drawn tile must still be in the drawn slot")

        val firstRound = playToEnd(game).filter { it.roundSerial == game.tableState.roundSerial }

        val moved = firstRound.first { state -> state.wonTileIds(winner.id).isNotEmpty() }
        assertTrue(wonTile.id in moved.wonTileIds(winner.id), "The self drawn tile was not set aside first")
        assertTrue(firstRound.dropWhile { it !== moved }.all { wonTile.id in it.wonTileIds(winner.id) }, "The self drawn tile left the winner's area")
    }

    /** 0.4.1 台灣麻將的存檔能打完整場：一局剛結束時、剛摸到花牌等待補牌時，以及開著牌譜記錄時。 */
    @Test
    fun `Taiwan matches saved by 0_4_1 play to their end`() = runTest {
        listOf("taiwan", "taiwan-drawn-flower", "taiwan-with-history").forEach { name -> playToEnd(readGame("samples/v0.4.1/authoritative-state-$name.json")) }
        val recording = readState("samples/v0.4.1/authoritative-state-taiwan-with-history.json").historyRecordingState
        assertTrue(recording.pendingEvents.isNotEmpty(), "The pending history events were not read")
        assertTrue(recording.transfersByMatchId.values.single().lastAcceptedBatch.isNotEmpty(), "The last transferred batch was not read")
    }

    /** 0.4.0 與 0.4.1 其他一局剛結束或進行中的存檔都能打完整場。 */
    @Test
    fun `other matches saved by released versions play to their end`() = runTest {
        playToEnd(readGame("samples/v0.4.0/authoritative-state-riichi.json"))
        listOf("guobiao", "hongkong", "riichi", "riichi-three-player", "with-history").forEach { name -> playToEnd(readGame("samples/v0.4.1/authoritative-state-$name.json")) }
    }

    /** 0.4.1 台灣麻將的花牌與牌河讀回後使用目前的識別碼，重新保存時沒有留下舊的。 */
    @Test
    fun `Taiwan saves of 0_4_1 are written back with the current tiles and discard piles`() {
        listOf("taiwan", "taiwan-drawn-flower", "taiwan-with-history").forEach { name ->
            val state = readState("samples/v0.4.1/authoritative-state-$name.json")
            val table = state.games.values.single().tableState
            val tiles = table.tileWall.getAllTiles() + table.reservedWallTiles + table.players.flatMap { it.hand.allTiles + it.setAsideTiles }
            assertEquals(FlowerTiles.ALL.toSet(), tiles.mapNotNull { (it.tile as? Tile.Extension)?.typeId }.toSet(), name)

            val saved = codec.encode(state.rooms.values, state.games.values, state.historyRecordingState)

            assertTrue(FLOWER_PREFIX in saved, name)
            assertFalse(OLD_FLOWER.containsMatchIn(saved), name)
            assertFalse("taiwan/discard_pile" in saved, name)
        }
    }

    /**
     * 同一筆 0.4.1 事件可能同時留在世界存檔與牌譜資料庫，也可能是轉移時最近接收的批次。兩邊各自升級後要是同一筆事件，
     * 重送時才不會當成內容不同的事件。
     */
    @Test
    fun `history events of 0_4_1 are the same when read from the save and on their own`() {
        val path = "samples/v0.4.1/authoritative-state-taiwan-with-history.json"
        val recording = readState(path).historyRecordingState
        val saved = Json.parseToJsonElement(FormatContractFiles.read(path).decodeToString()).jsonObject.getValue("state").jsonObject.getValue("historyRecordingState").jsonObject
        val savedTransfer = saved.getValue("transfersByMatchId").jsonObject.values.single().jsonObject
        val migrations = buildBuiltInHistoryEventMigrations()
        fun readAlone(events: JsonElement): List<HistoryOutboxEvent> = events.jsonArray.map { event ->
            mapper.decodePendingEvent(persistenceJson.decodeFromJsonElement(HistoryOutboxEventPersistenceDto.serializer(), migrations.migrate(version = 1, value = event.jsonObject)))
        }

        assertEquals(recording.pendingEvents, readAlone(saved.getValue("pendingEvents")))
        assertEquals(recording.transfersByMatchId.values.single().lastAcceptedBatch, readAlone(savedTransfer.getValue("lastAcceptedBatch")))
    }

    /** 以舊花牌識別碼封存的牌譜，回放內容與目前識別碼的相同。 */
    @Test
    fun `an archived replay with the old flower tiles replays the same`() = runTest {
        val events = readState("samples/v0.4.1/authoritative-state-taiwan-with-history.json").historyRecordingState.pendingEvents
        val last = events.last()
        val matchId = last.matchId
        val completed = last.copy(
            sequence = last.sequence + 1,
            transactionFirstSequence = last.sequence + 1,
            fact = HistoryFact.MatchCompleted(reasonId = "test:completed", finalScoresByPlayerId = emptyMap(), finalRanksByPlayerId = emptyMap()),
        )
        val current = CompactReplayCodec.encodeCompact(
            events = events + completed,
            mapper = mapper,
            registries = registries,
            presentationNotes = ReplayPresentationNotes.NONE,
        )
        assertTrue(FLOWER_PREFIX in current.toString())
        val old = Json.parseToJsonElement(current.toString().replace(FLOWER_PREFIX, OLD_FLOWER_PREFIX)).jsonObject
        val reader = CompactReplayRoundReader(registries.componentViews)
        listOf(HistoryRoundPosition.Initial, HistoryRoundPosition.AfterTransaction(1), HistoryRoundPosition.AfterTransaction(5)).forEach { position ->
            val expected = assertIs<ReplayReadResult.Success<HistoryRoundState>>(reader.readState(current, matchId, 1, position)).value
            assertTrue(expected.tileCatalog.tiles.any { FlowerTiles.isFlower(it.tile) })
            assertEquals(expected, assertIs<ReplayReadResult.Success<HistoryRoundState>>(reader.readState(old, matchId, 1, position)).value)
        }
    }

    /** 0.4.1 四川麻將的存檔能打完整場，牌河中被鳴走的牌仍是被鳴走。 */
    @Test
    fun `a Sichuan match saved by 0_4_1 plays to its end`() = runTest {
        val game = readGame("samples/v0.4.1/authoritative-state-sichuan.json")
        assertEquals(2, game.tableState.players.sumOf { player -> player.discardPile.entries.count { it.isTaken } })

        playToEnd(game)
    }

    /** 0.4.1 香港麻將停在閒家第一次摸牌前詢問花糊的存檔：能打完整場，花糊、放棄與逾時都照原本的選擇處理。 */
    @Test
    fun `a Hong Kong match saved by 0_4_1 while asking for the opening flower win goes on`() = runTest {
        val game = readGame("samples/v0.4.1/authoritative-state-hongkong-opening-flower-win.json")
        val decision = assertNotNull(game.pendingRuleDecision)
        val asked = decision.participantPlayerIds.single()
        val module = HongKongRuleModule(HongKongRuleModuleIds.HONG_KONG, game.tableState.config as HongKongRuleConfig)
        fun answer(submission: RuleDecisionSubmission) = HongKongFlowerRuleDecisionResolver.resolve(
            tableState = game.tableState,
            decision = decision.copy(submissionsByPlayerId = mapOf(asked to submission)),
            ruleModule = module,
        )

        val won = answer(RuleDecisionSubmission.Choice(PublicGameActionIds.TSUMO))
        assertEquals(setOf(asked), assertIs<RoundConclusion.Win>(assertIs<TurnPhase.RoundOver>(won.tableState.turnPhase).conclusion).winnerPlayerIds)
        val timedOut = HongKongFlowerRuleDecisionResolver.fallbackSubmission(game.tableState, decision, asked, module)
        assertEquals(RuleDecisionSubmission.Choice(HongKongFlowerRuleDecisionIds.PASS_FLOWER_WIN), timedOut)
        val passed = answer(timedOut)
        assertNull(passed.nextStep)
        assertEquals(TurnPhase.AwaitingDraw, passed.tableState.turnPhase)
        playToEnd(game)
    }

    /**
     * 讀回指定存檔中唯一的一場對局。
     *
     * @param path 存檔相對於格式檔資料夾的路徑。
     * @return 讀回的對局。
     */
    private fun readGame(path: String): Game = readState(path).games.values.single()

    /**
     * 讀回指定存檔的全部內容。
     *
     * @param path 存檔相對於格式檔資料夾的路徑。
     * @return 房間、對局與牌譜記錄進度。
     */
    private fun readState(path: String): DecodedAuthoritativeState = codec.decode(FormatContractFiles.read(path).decodeToString())

    /**
     * 從 [game] 打到整場結束，檢查沒有中止，而且觀察到的每個桌況的牌都完整。
     *
     * @param game 讀回的對局。
     * @return 模擬器觀察到的桌況，依寫入順序排列。
     */
    private suspend fun playToEnd(game: Game): List<TableState> {
        val states = mutableListOf<TableState>()
        val result = MatchSimulator(config = game.tableState.config, onGameWritten = { states += it.tableState }).resume(game, seed = SEED)
        assertNull(result.failure, result.failure?.describe())

        val tileCount = game.tableState.tileIds().size
        states.groupBy { it.roundSerial }.values.forEach { round ->
            val expected = round.first().tileIds().toSet()
            round.forEach { state ->
                val tiles = state.tileIds()
                assertEquals(tileCount, tiles.size, "The number of tiles changed in round ${state.roundSerial}")
                assertEquals(tiles.size, tiles.toSet().size, "A tile is in two places in round ${state.roundSerial}")
                assertEquals(expected, tiles.toSet(), "The tiles changed in round ${state.roundSerial}")
            }
        }
        return states
    }

    /**
     * 桌上每個地方的牌。牌河只算還在牌河裡的牌。
     *
     * @receiver 要檢查的桌況。
     * @return 所有牌的識別碼。同一張牌在兩個地方時會出現兩次。
     */
    private fun TableState.tileIds(): List<Uuid> = (
        tileWall.getAllTiles() + reservedWallTiles + players.flatMap { player ->
            player.hand.allTiles + player.setAsideTiles + player.discardPile.entries.filterNot { it.isTaken }.map { it.tile }
        }
        ).map { it.id }

    /**
     * 指定玩家面前的和牌張。
     *
     * @receiver 要檢查的桌況。
     * @param playerId 玩家。
     * @return 和牌張的識別碼。
     */
    private fun TableState.wonTileIds(playerId: Uuid): List<Uuid> = players.first { it.id == playerId }.tileAreas[SichuanPlayerTileAreaIds.WON_TILES]?.tiles.orEmpty().map { it.id }

    private companion object {
        /** 決定隨機選擇的數字。 */
        const val SEED: Int = 1

        /** 目前花牌識別碼的開頭。 */
        const val FLOWER_PREFIX: String = "mahjongcraft:flower/"

        /** 0.4.x 台灣麻將花牌識別碼的開頭。 */
        const val OLD_FLOWER_PREFIX: String = "mahjongcraft:taiwan/"

        /** 0.4.x 台灣麻將的花牌識別碼。 */
        val OLD_FLOWER: Regex = Regex("$OLD_FLOWER_PREFIX(spring|summer|autumn|winter|plum|orchid|chrysanthemum|bamboo)\"")
    }
}
