package com.doublemoon1119.mahjongcraft.format.persistence.history.replay

import com.doublemoon1119.mahjongcraft.flow.common.game.history.HistoryFact
import com.doublemoon1119.mahjongcraft.flow.common.game.history.HistoryStepFrame
import com.doublemoon1119.mahjongcraft.flow.common.game.history.HistoryTableChange
import com.doublemoon1119.mahjongcraft.flow.common.game.history.HistoryTableResult
import com.doublemoon1119.mahjongcraft.flow.common.game.history.platform.HistoryOutboxEvent
import com.doublemoon1119.mahjongcraft.flow.common.game.history.replay.HistoryRoundPosition
import com.doublemoon1119.mahjongcraft.flow.common.game.history.replay.HistoryRoundState
import com.doublemoon1119.mahjongcraft.flow.common.game.history.replay.HistoryRoundStepFrame
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameFlowConfig
import com.doublemoon1119.mahjongcraft.format.persistence.history.HistoryRecordingPersistenceMapper
import com.doublemoon1119.mahjongcraft.logic.base.DiceRollResult
import com.doublemoon1119.mahjongcraft.logic.base.GameAction
import com.doublemoon1119.mahjongcraft.logic.base.Hand
import com.doublemoon1119.mahjongcraft.logic.base.IdentifiedTile
import com.doublemoon1119.mahjongcraft.logic.base.Meld
import com.doublemoon1119.mahjongcraft.logic.base.MeldType
import com.doublemoon1119.mahjongcraft.logic.base.RelativeDirection
import com.doublemoon1119.mahjongcraft.logic.base.Tile
import com.doublemoon1119.mahjongcraft.logic.table.DiceRollSource
import com.doublemoon1119.mahjongcraft.logic.table.PendingRobbingReaction
import com.doublemoon1119.mahjongcraft.logic.table.TableState
import com.doublemoon1119.mahjongcraft.logic.table.TurnPhase
import com.doublemoon1119.mahjongcraft.logic.table.setup.platform.GameInitializer
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.RiichiRuleModule
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiRuleConfig
import com.doublemoon1119.mahjongcraft.rules.testing.bundledPersistenceRegistries
import com.doublemoon1119.mahjongcraft.testing.logic.table.testRoundRandomness
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

/** 驗證牌譜保存交易中依序呈現的中間段落。 */
class CompactReplayStepFramesTest {
    /** 中間段落寫入後能依序讀回每一段的桌況，最後一段與交易後的位置相同，整理手牌的座位也一併保存。 */
    @Test
    fun `step frames round trip in order`() = runTest {
        val fixture = fixture()
        val document = fixture.encode(includeStepFrames = true)

        val decoded = CompactReplayCodec.decodeCompact(document).single()
        assertEquals(2, decoded[STEP_TRANSACTION].frames.size)
        val reader = CompactReplayRoundReader(bundledPersistenceRegistries().componentViews)
        val frames = assertIs<ReplayReadResult.Success<List<HistoryRoundStepFrame>>>(
            value = reader.readFrames(document, fixture.matchId, 1, STEP_TRANSACTION),
        ).value
        val after = assertIs<ReplayReadResult.Success<HistoryRoundState>>(
            value = reader.readState(document, fixture.matchId, 1, HistoryRoundPosition.AfterTransaction(STEP_TRANSACTION)),
        ).value

        assertEquals(listOf(HAND_SIZE - 1, HAND_SIZE - 2), frames.map { frame -> frame.state.players.first { it.initialSeatIndex == 0 }.handTiles.size })
        assertEquals(after.players, frames.last().state.players)
        assertEquals(listOf(emptySet(), setOf(0)), frames.map { it.sortedSeats })
        assertTrue(frames.all { it.state.position == HistoryRoundPosition.AfterTransaction(STEP_TRANSACTION) })
    }

    /** 連續位置查詢要求中間段落時，交易後的位置帶著那筆交易的段落；沒有要求時不帶。 */
    @Test
    fun `consecutive states carry step frames only when asked`() = runTest {
        val fixture = fixture()
        val document = fixture.encode(includeStepFrames = true)
        val reader = CompactReplayRoundReader(bundledPersistenceRegistries().componentViews)

        val withFrames = assertIs<ReplayReadResult.Success<List<HistoryRoundState>>>(
            value = reader.readStates(document, fixture.matchId, 1, HistoryRoundPosition.Initial, 3, includeStepFrames = true),
        ).value
        val withoutFrames = assertIs<ReplayReadResult.Success<List<HistoryRoundState>>>(
            value = reader.readStates(document, fixture.matchId, 1, HistoryRoundPosition.Initial, 3),
        ).value

        assertEquals(listOf(0, 0, 2), withFrames.map { it.stepFrames.size })
        assertTrue(withoutFrames.all { it.stepFrames.isEmpty() })
        assertEquals(withoutFrames, withFrames.map { it.copy(stepFrames = emptyList()) })
    }

    /** 被搶的槓在等待、被搶和與之後的位置都留在副露；牌移走後，沒有成立的槓恢復成碰。查詢有沒有要求中間段落都一樣。 */
    @Test
    fun `a robbed kan stays in the meld until its tile moves`() = runTest {
        val fixture = robbedKanFixture()
        val document = fixture.encode(includeStepFrames = true)
        val reader = CompactReplayRoundReader(bundledPersistenceRegistries().componentViews)

        listOf(true, false).forEach { includeStepFrames ->
            val declarers = assertIs<ReplayReadResult.Success<List<HistoryRoundState>>>(
                value = reader.readStates(document, fixture.matchId, 1, HistoryRoundPosition.Initial, 6, includeStepFrames),
            ).value.map { state -> state.players.first { it.initialSeatIndex == 0 } }

            assertEquals(listOf(MeldType.Pon, MeldType.Pon, MeldType.AddedKan, MeldType.AddedKan, MeldType.AddedKan, MeldType.Pon), declarers.map { it.melds.single().type })
            assertEquals(listOf(true, true, false, false, false, false), declarers.map { it.lastDrawn != null })
        }
        assertIs<ReplayReadResult.Success<Unit>>(reader.readAll(document, fixture.matchId))
    }

    /** 不保存中間段落時文件沒有段落，讀取得到空清單，交易後的桌況不受影響。 */
    @Test
    fun `step frames can be left out`() = runTest {
        val fixture = fixture()
        val document = fixture.encode(includeStepFrames = false)

        assertTrue(CompactReplayCodec.decodeCompact(document).flatten().all { it.frames.isEmpty() })
        val reader = CompactReplayRoundReader(bundledPersistenceRegistries().componentViews)
        assertEquals(emptyList(), assertIs<ReplayReadResult.Success<List<HistoryRoundStepFrame>>>(reader.readFrames(document, fixture.matchId, 1, STEP_TRANSACTION)).value)
        val withFrames = assertIs<ReplayReadResult.Success<HistoryRoundState>>(
            value = reader.readState(fixture.encode(includeStepFrames = true), fixture.matchId, 1, HistoryRoundPosition.AfterTransaction(STEP_TRANSACTION)),
        ).value
        val withoutFrames = assertIs<ReplayReadResult.Success<HistoryRoundState>>(
            value = reader.readState(document, fixture.matchId, 1, HistoryRoundPosition.AfterTransaction(STEP_TRANSACTION)),
        ).value
        assertEquals(withFrames, withoutFrames)
    }

    /** 交易繞一圈回到原本的桌況時沒有結果補丁，中間段落仍然保存，讀回的最後一段與交易前相同。 */
    @Test
    fun `step frames of a transaction that returns to its starting table are kept`() = runTest {
        val opening = opening()
        val moved = opening.discardFromSeatZero()
        val frames = listOf(
            HistoryStepFrame(HistoryTableResult.Change(assertNotNull(HistoryTableChange.between(opening, moved)))),
            HistoryStepFrame(HistoryTableResult.Checkpoint("test:take_back", opening)),
        )
        val matchId = Uuid.random()
        val fixture = Fixture(
            matchId = matchId,
            events = listOf(
                HistoryOutboxEvent(matchId, opening.id, 1, 1, 1, 100, null, HistoryFact.MatchStarted(opening, GameFlowConfig(), emptyMap())),
                HistoryOutboxEvent(matchId, opening.id, 1, 2, 2, 200, null, HistoryFact.TableStepsPresented(frames)),
                HistoryOutboxEvent(matchId, opening.id, 1, 3, 3, 300, null, HistoryFact.MatchCompleted("test:complete", opening.players.associate { it.id to it.score }, emptyMap())),
                HistoryOutboxEvent(matchId, opening.id, 1, 4, 4, 400, null, HistoryFact.ReturnedToRoom),
            ),
        )
        val document = fixture.encode(includeStepFrames = true)

        val reader = CompactReplayRoundReader(bundledPersistenceRegistries().componentViews)
        val read = assertIs<ReplayReadResult.Success<List<HistoryRoundStepFrame>>>(reader.readFrames(document, matchId, 1, STEP_TRANSACTION)).value
        val before = assertIs<ReplayReadResult.Success<HistoryRoundState>>(reader.readState(document, matchId, 1, HistoryRoundPosition.Initial)).value

        assertEquals(listOf(HAND_SIZE - 1, HAND_SIZE), read.map { frame -> frame.state.players.first { it.initialSeatIndex == 0 }.handTiles.size })
        assertEquals(before.players, read.last().state.players)
    }

    /** 段落含有未知欄位時整份文件拒絕。 */
    @Test
    fun `step frame with an unknown field is rejected`() {
        val fixture = fixture()
        val broken = fixture.encode(includeStepFrames = true).tampered { it.replace("\"${ReplayFormatKeys.FRAME_SORTED_SEATS}\":", "\"unknown\":") }

        assertTrue(runCatching { CompactReplayCodec.decodeCompact(broken) }.isFailure)
    }

    /** 段落整理手牌的座位超出玩家數時，結構解碼、封存前的完整讀取與查詢時的段落讀取都拒絕。 */
    @Test
    fun `a step frame with a seat out of range is rejected by every reader`() = runTest {
        val fixture = fixture()
        val sortedSeats = "\"${ReplayFormatKeys.FRAME_SORTED_SEATS}\":[0]"
        val broken = fixture.encode(includeStepFrames = true).tampered { content ->
            assertTrue(sortedSeats in content, "The fixture lost its sorted seat")
            content.replace(sortedSeats, "\"${ReplayFormatKeys.FRAME_SORTED_SEATS}\":[9]")
        }

        assertTrue(runCatching { CompactReplayCodec.decodeCompact(broken) }.isFailure)
        val reader = CompactReplayRoundReader(bundledPersistenceRegistries().componentViews)
        assertEquals(ReplayReadResult.Failure(ReplayReadError.INVALID_DOCUMENT), reader.readFrames(broken, fixture.matchId, 1, STEP_TRANSACTION))
        assertEquals(ReplayReadResult.Failure(ReplayReadError.INVALID_DOCUMENT), reader.readAll(broken, fixture.matchId))
    }

    /** 完整讀取走過每個位置與段落，正常的牌譜整份讀得回來。 */
    @Test
    fun `a whole replay with step frames reads back`() = runTest {
        val fixture = fixture()
        val reader = CompactReplayRoundReader(bundledPersistenceRegistries().componentViews)

        assertIs<ReplayReadResult.Success<Unit>>(reader.readAll(fixture.encode(includeStepFrames = true), fixture.matchId))
    }

    /** 完整讀取的上限以一局計算，和查詢相同；局數多的對局不會因為累計而讀不完。 */
    @Test
    fun `reading a whole replay does not add up the limits of its rounds`() = runTest {
        val single = fixture()
        val document = single.withRounds(ROUND_COUNT).encode(includeStepFrames = true)
        val limits = ReplayReadLimits(maxInputNodes = nodeCount(document), maxWorkUnits = Long.MAX_VALUE)
        val reader = CompactReplayRoundReader(bundledPersistenceRegistries().componentViews, limits)

        assertIs<ReplayReadResult.Success<HistoryRoundState>>(reader.readState(document, single.matchId, ROUND_COUNT, HistoryRoundPosition.Initial))
        assertIs<ReplayReadResult.Success<Unit>>(reader.readAll(document, single.matchId))
    }

    /** 手牌參照到不存在的牌時，結構解碼看不出來，完整讀取會拒絕。 */
    @Test
    fun `a tile reference out of range is found only by the whole read`() = runTest {
        val fixture = fixture()
        val hand = "\"${ReplaySourceKeys.HAND}\":{\"${ReplaySourceKeys.HAND_TILES}\":["
        val broken = fixture.encode(includeStepFrames = true).tampered { content ->
            // 改最後一位玩家開局手牌的第一張：這一家之後沒有變化，交易的 patch 不受影響。
            val start = content.lastIndexOf(hand).also { assertTrue(it >= 0, "The fixture lost its hand tiles") } + hand.length
            content.substring(0, start) + "9999" + content.substring(content.indexOfAny(charArrayOf(',', ']'), start))
        }

        CompactReplayCodec.decodeCompact(broken)
        val reader = CompactReplayRoundReader(bundledPersistenceRegistries().componentViews)
        assertEquals(ReplayReadResult.Failure(ReplayReadError.INVALID_DOCUMENT), reader.readAll(broken, fixture.matchId))
    }

    /**
     * 改寫牌譜文件展開字典後的內容，再照原格式包回去。
     *
     * @param edit 改寫展開後的 JSON 文字。
     * @return 改寫後的牌譜文件。
     */
    private fun JsonObject.tampered(edit: (String) -> String): JsonObject {
        val content = CompactReplayDictionary.decode(getValue(ReplayFormatKeys.PAYLOAD) as JsonObject) as JsonObject
        return JsonObject(
            content = mapOf(
                ReplayFormatKeys.FORMAT_VERSION to JsonPrimitive(CompactReplayCodec.FORMAT_VERSION),
                ReplayFormatKeys.PAYLOAD to CompactReplayDictionary.encode(Json.parseToJsonElement(edit(content.toString()))),
            ),
        )
    }

    /**
     * 文件的 JSON 節點數，計算方式與讀取上限相同。
     *
     * @param element 文件或其中一部分。
     * @return 節點數。
     */
    private fun nodeCount(element: JsonElement): Long = 1L + when (element) {
        is JsonObject -> element.values.sumOf(::nodeCount)
        is JsonArray -> element.sumOf(::nodeCount)
        is JsonPrimitive -> 0L
    }

    /**
     * 開局後一筆分兩段呈現的交易：第一段打出一張牌，第二段再打出一張並整理手牌。
     *
     * @return 測試資料。
     */
    private fun fixture(): Fixture {
        val opening = opening()
        val first = opening.discardFromSeatZero()
        val second = first.discardFromSeatZero()
        val seatZero = opening.players.first { it.initialSeatIndex == 0 }.id
        val frames = listOf(
            HistoryStepFrame(HistoryTableResult.Change(assertNotNull(HistoryTableChange.between(opening, first)))),
            HistoryStepFrame(HistoryTableResult.Change(assertNotNull(HistoryTableChange.between(first, second))), sortedPlayerIds = setOf(seatZero)),
        )
        val matchId = Uuid.random()
        val events = listOf(
            HistoryOutboxEvent(matchId, opening.id, 1, 1, 1, 100, null, HistoryFact.MatchStarted(opening, GameFlowConfig(), emptyMap())),
            HistoryOutboxEvent(matchId, opening.id, 1, 2, 2, 200, null, HistoryFact.TableStepsPresented(frames)),
            HistoryOutboxEvent(matchId, opening.id, 1, 3, 2, 200, null, HistoryFact.TableChanged(HistoryTableResult.Change(assertNotNull(HistoryTableChange.between(opening, second))))),
            HistoryOutboxEvent(matchId, opening.id, 1, 4, 4, 300, null, HistoryFact.MatchCompleted("test:complete", second.players.associate { it.id to it.score }, emptyMap())),
            HistoryOutboxEvent(matchId, opening.id, 1, 5, 5, 400, null, HistoryFact.ReturnedToRoom),
        )
        return Fixture(matchId, events)
    }

    /**
     * 座位 0 加槓而被座位 1 搶和，之後牌移到贏家面前。依序為開局、宣告加槓、搶和、一筆沒有桌況變化的交易與移牌。
     *
     * @return 測試資料。
     */
    private fun robbedKanFixture(): Fixture {
        val base = opening().copy(turnPhase = TurnPhase.AwaitingAction)
        val declarer = base.players.first { it.initialSeatIndex == 0 }
        val winner = base.players.first { it.initialSeatIndex == 1 }
        val pon = List(3) { IdentifiedTile(tile = Tile.Honor.White, id = Uuid.random()) }
        val robbed = IdentifiedTile(tile = Tile.Honor.White, id = Uuid.random())

        /** 換掉宣告者的手牌，保留其他內容。 */
        fun TableState.withDeclarerHand(meld: Meld, lastDrawn: IdentifiedTile?): TableState = copy(
            players = players.map { if (it.id == declarer.id) it.copy(hand = Hand(tiles = declarer.hand.tiles.take(10), melds = listOf(meld), lastDrawn = lastDrawn)) else it },
        )

        /** 由指定的牌組成的副露。 */
        fun meldOf(type: MeldType, tiles: List<IdentifiedTile>) = Meld(
            type = type,
            tiles = tiles,
            sourceTile = pon.last(),
            sourceDirection = RelativeDirection.Left,
            publiclyRevealedTileIds = tiles.map { it.id }.toSet(),
            faceDownTileIds = emptySet(),
        )
        val start = base.withDeclarerHand(meldOf(MeldType.Pon, pon), robbed)
        val shown = start.withDeclarerHand(meldOf(MeldType.AddedKan, pon + robbed), null)
        val kan = GameAction.Kan(GameAction.KanType.ADDED_KAN, robbed.id, emptyList())
        val waiting = start.copy(turnPhase = TurnPhase.AwaitingRobbingReaction(PendingRobbingReaction(declarer.id, kan, robbed, setOf(winner.id), id = Uuid.random())))
        val moved = start.withDeclarerHand(meldOf(MeldType.Pon, pon), null)
        val matchId = Uuid.random()

        /** 記下兩個桌況之間的變化。 */
        fun changed(before: TableState, after: TableState) = HistoryFact.TableChanged(HistoryTableResult.Change(assertNotNull(HistoryTableChange.between(before, after))))
        val frame = HistoryStepFrame(HistoryTableResult.Change(assertNotNull(HistoryTableChange.between(start, shown))))
        val transactions = listOf(
            listOf(HistoryFact.MatchStarted(start, GameFlowConfig(), emptyMap())),
            listOf(HistoryFact.TableStepsPresented(listOf(frame)), changed(start, waiting)),
            listOf(changed(waiting, start)),
            listOf(HistoryFact.RuleEffectResolved(reasonId = "test:continues", roundCompletion = null)),
            listOf(HistoryFact.RuleEffectResolved(reasonId = "test:won_tile_moved", roundCompletion = null), changed(start, moved)),
            listOf(HistoryFact.MatchCompleted("test:complete", base.players.associate { it.id to it.score }, emptyMap())),
            listOf(HistoryFact.ReturnedToRoom),
        )
        var sequence = 0L
        val events = transactions.flatMap { facts ->
            val first = sequence + 1
            facts.map { HistoryOutboxEvent(matchId, base.id, 1, ++sequence, first, 100L * first, null, it) }
        }
        return Fixture(matchId, events)
    }

    /**
     * 開局桌況。
     *
     * @return 剛發完牌的桌況。
     */
    private fun opening(): TableState = GameInitializer.initialize(
        id = Uuid.random(),
        playerIds = List(4) { Uuid.random() },
        module = RiichiRuleModule("test:riichi", RiichiRuleConfig()),
        randomness = testRoundRandomness(dice = DiceRollSource { DiceRollResult.of(List(it) { 1 }) }),
    ).tableState

    /**
     * 座位 0 打出手上第一張牌。
     *
     * @return 打牌後的桌況。
     */
    private fun TableState.discardFromSeatZero(): TableState {
        val discarder = players.first { it.initialSeatIndex == 0 }
        val tile = discarder.hand.tiles.first()
        return copy(
            players = players.map { player ->
                if (player.id != discarder.id) {
                    player
                } else {
                    player.copy(hand = player.hand.copy(tiles = player.hand.tiles - tile), discardPile = player.discardPile.discardTile(tile))
                }
            },
            discardOrder = discardOrder + tile.id,
        )
    }

    /**
     * 測試用的一場對局。
     *
     * @property matchId 對局識別碼。
     * @property events 完整的權威事件。
     */
    private class Fixture(
        val matchId: Uuid,
        val events: List<HistoryOutboxEvent>,
    ) {
        /**
         * 同一份開局桌況換成另一局。
         *
         * @receiver 第 1 局的桌況。
         * @param round 局數，從 1 起算。
         * @return 指定局的桌況。
         */
        private fun TableState.atRound(round: Int): TableState = copy(
            roundNumber = round,
            roundPosition = roundPosition.copy(sequenceIndex = round - 1, localRoundNumber = (round - 1) % players.size + 1),
        )

        /**
         * 在開局之後加上只有開局桌況的局，湊成多局的對局。
         *
         * @param count 總局數。
         * @return 同一場對局，局序號從 1 起連續。
         */
        fun withRounds(count: Int): Fixture {
            val opening = events.first()
            val table = (opening.fact as HistoryFact.MatchStarted).tableState
            val facts = List(count - 1) { HistoryFact.RoundStarted(table.atRound(it + 2)) } + events.takeLast(2).map { it.fact }
            val following = facts.mapIndexed { index, fact ->
                val sequence = index + 2L
                opening.copy(roundNumber = minOf(index + 2, count), sequence = sequence, transactionFirstSequence = sequence, occurredAtEpochMillis = 100L * sequence, fact = fact)
            }
            return Fixture(matchId, listOf(opening) + following)
        }

        /**
         * 編碼成牌譜文件。
         *
         * @param includeStepFrames 是否保存中間段落。
         * @return 牌譜文件。
         */
        fun encode(includeStepFrames: Boolean): JsonObject {
            val registries = bundledPersistenceRegistries()
            return CompactReplayCodec.encodeCompact(
                events = events,
                mapper = HistoryRecordingPersistenceMapper(registries),
                registries = registries,
                presentationNotes = ReplayPresentationNotes.NONE,
                includeStepFrames = includeStepFrames,
            )
        }
    }

    /** 共用常數。 */
    private companion object {
        /** 分段呈現的交易在本局的索引：開局交易之後的第一筆。 */
        const val STEP_TRANSACTION = 1

        /** 開局時座位 0 的手牌張數。 */
        const val HAND_SIZE = 13

        /** 多局對局的局數。 */
        const val ROUND_COUNT = 16
    }
}
