package com.doublemoon1119.mahjongcraft.platform.minecraft.server.game.debug.history.fixture

import com.doublemoon1119.mahjongcraft.flow.common.error.platform.ExtensionFailurePolicy
import com.doublemoon1119.mahjongcraft.flow.common.game.history.HistoryFact
import com.doublemoon1119.mahjongcraft.flow.common.game.history.platform.HistoryOutboxEvent
import com.doublemoon1119.mahjongcraft.flow.common.game.history.replay.HistoryRoundEvents
import com.doublemoon1119.mahjongcraft.flow.common.game.history.replay.HistoryRoundPosition
import com.doublemoon1119.mahjongcraft.flow.common.game.history.replay.HistoryRoundState
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RuleDecisionSubmission
import com.doublemoon1119.mahjongcraft.flow.common.game.model.WinRoundDirective
import com.doublemoon1119.mahjongcraft.flow.server.game.history.generation.HeadlessHistoryMatchRunner
import com.doublemoon1119.mahjongcraft.format.persistence.history.HistoryRecordingPersistenceMapper
import com.doublemoon1119.mahjongcraft.format.persistence.history.replay.CompactReplayCodec
import com.doublemoon1119.mahjongcraft.format.persistence.history.replay.CompactReplayRoundReader
import com.doublemoon1119.mahjongcraft.format.persistence.history.replay.ReplayPresentationNotes
import com.doublemoon1119.mahjongcraft.format.persistence.history.replay.ReplayReadResult
import com.doublemoon1119.mahjongcraft.logic.base.GameAction
import com.doublemoon1119.mahjongcraft.logic.base.Wind
import com.doublemoon1119.mahjongcraft.logic.table.RoundCompletionClassification
import com.doublemoon1119.mahjongcraft.logic.table.RoundTransitionDirective
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.action.RiichiGameAction
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiExhaustiveDrawReason
import com.doublemoon1119.mahjongcraft.rules.sichuan.flow.server.SichuanRuleDecisionResolver
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.config.SichuanSettlementIds
import com.doublemoon1119.mahjongcraft.rules.taiwan.logic.action.TaiwanGameAction
import com.doublemoon1119.mahjongcraft.rules.testing.aiStrategyServices
import com.doublemoon1119.mahjongcraft.rules.testing.bundledCoreExtensionRegistries
import com.doublemoon1119.mahjongcraft.rules.testing.bundledHeadlessFlowRegistries
import com.doublemoon1119.mahjongcraft.rules.testing.bundledPersistenceRegistries
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

/** 測試牌譜照腳本打完整場，內容固定，並包含各自要涵蓋的情況。 */
class HistoryFixturesTest {
    /** 碰、立直與一發自摸依序出現在第一局，整場正常結束。 */
    @Test
    fun `pon riichi and ippatsu tsumo follow the script`() = runTest {
        val facts = play(HistoryFixtures.RIICHI_PON_RIICHI_IPPATSU_TSUMO)
        val firstRound = facts.takeWhile { it !is HistoryFact.RoundCompleted }
        val actions = firstRound.filterIsInstance<HistoryFact.ActionAccepted>().map { it.action }
        val pon = actions.indexOfFirst { it is GameAction.Pon }
        val riichi = actions.indexOfFirst { it is GameAction.Extension && it.value.id == RiichiGameAction.Riichi.id }
        assertTrue(pon >= 0 && riichi > pon, "The first round must have a pon followed by a riichi: $actions")
        assertTrue(firstRound.any { it is HistoryFact.WinSettled }, "The first round must end with a win")
        assertTrue(facts.last() == HistoryFact.ReturnedToRoom)
    }

    /** 第一局榮和，第二局沒有和牌而流局，整場正常結束。 */
    @Test
    fun `ron then exhaustive draw follow the script`() = runTest {
        val facts = play(HistoryFixtures.RIICHI_RON_THEN_EXHAUSTIVE_DRAW)
        val rounds = facts.split()
        assertTrue(rounds[0].any { it is HistoryFact.WinSettled }, "The first round must end with a ron")
        assertTrue(rounds[1].none { it is HistoryFact.WinSettled }, "The second round must end without a win")
        assertTrue(rounds[1].any { it is HistoryFact.RoundCompleted }, "The second round must complete")
    }

    /** 第一局依序出現暗槓、碰、吃、加槓與明槓，最後以嶺上牌自摸。 */
    @Test
    fun `calls and kans follow the script`() = runTest {
        val firstRound = play(HistoryFixtures.RIICHI_CALLS_AND_KANS).split().first()
        val calls = firstRound.filterIsInstance<HistoryFact.ActionAccepted>().map { it.action }.mapNotNull { action ->
            when (action) {
                is GameAction.Kan -> action.type.name
                is GameAction.Pon -> "PON"
                is GameAction.Chi -> "CHI"
                else -> null
            }
        }
        assertEquals(listOf("CLOSED_KAN", "PON", "CHI", "ADDED_KAN", "OPEN_KAN"), calls)
        val win = firstRound.filterIsInstance<HistoryFact.WinSettled>().single()
        assertTrue(win.responsiblePlayerIds.isEmpty(), "The kan caller must win by self-draw")
    }

    /** 讀回牌譜時，摸進後直接打出的牌標成摸切，槓後補到的牌也算。鳴牌後打出的牌不算。 */
    @Test
    fun `replay marks drawn discards including kan replacements`() = runTest {
        assertEquals(
            expected = listOf("1z" to true, "9s" to false, "6z" to true, "3m" to true, "1s" to false, "2s" to true).map { (notation, drawn) -> HistoryFixtureTile.parse(notation).single().tile.toString() to drawn },
            actual = firstRoundDiscards(HistoryFixtures.RIICHI_CALLS_AND_KANS),
        )
    }

    /** 莊家開局的第一張摸牌與補花後補到的牌，直接打出時也標成摸切。 */
    @Test
    fun `replay marks the dealer opening draw and flower replacements`() = runTest {
        assertEquals(listOf(true, true), firstRoundDiscards(HistoryFixtures.TAIWAN_FLOWERS_TSUMO_RON_DRAW).map { it.second })
    }

    /** 每一份測試牌譜整場都能讀回，與封存前的檢查相同。 */
    @Test
    fun `every fixture can be read back in full`() = runTest {
        val registries = bundledPersistenceRegistries()
        HistoryFixtures.ALL.forEach { fixture ->
            val events = playEvents(fixture)
            val document = CompactReplayCodec.encodeCompact(events, HistoryRecordingPersistenceMapper(registries), registries, ReplayPresentationNotes.NONE)
            val result = CompactReplayRoundReader(registries.componentViews).readAll(document, events.first().matchId)
            assertIs<ReplayReadResult.Success<Unit>>(result, "${fixture.id}: $result")
        }
    }

    /** 第一局一炮雙響，第二局九種九牌流局，第三局包牌者負責自摸的大三元並被擊飛，整場結束。 */
    @Test
    fun `double ron kyuushu kyuuhai and pao follow the script`() = runTest {
        val facts = play(HistoryFixtures.RIICHI_DOUBLE_RON_PAO_KYUUSHU)
        val rounds = facts.split()
        assertEquals(3, rounds.size)
        assertEquals(2, rounds[0].filterIsInstance<HistoryFact.WinSettled>().single().winDetails.size, "The first round must have two winners")
        val kyuushu = rounds[1].filterIsInstance<HistoryFact.RoundCompleted>().single().summary
        assertEquals(RiichiExhaustiveDrawReason.KyuushuKyuuhai.id, kyuushu.outcomeId)
        assertEquals(RoundCompletionClassification.ABORTIVE_DRAW, kyuushu.classification)
        val before = kyuushu.settledScoresByPlayerId
        val pao = rounds[2].filterIsInstance<HistoryFact.RoundCompleted>().single().summary
        val payers = pao.settledScoresByPlayerId.filter { (playerId, score) -> score < before.getValue(playerId) }
        assertEquals(1, payers.size, "Only the pao player pays for the self-drawn win: $before -> ${pao.settledScoresByPlayerId}")
        assertTrue(facts.any { it is HistoryFact.MatchCompleted }, "The bust must complete the match")
    }

    /** 三人麻將第一局拔北後由另一家自摸。 */
    @Test
    fun `pull north and three player tsumo follow the script`() = runTest {
        val firstRound = play(HistoryFixtures.THREE_PLAYER_RIICHI_PULL_NORTH_TSUMO).split().first()
        val actions = firstRound.filterIsInstance<HistoryFact.ActionAccepted>().map { it.action }
        assertTrue(actions.any { it is GameAction.Extension && it.value.id == RiichiGameAction.PullNorth.id }, "The first round must have a pull north: $actions")
        val win = firstRound.filterIsInstance<HistoryFact.WinSettled>().single()
        assertTrue(win.responsiblePlayerIds.isEmpty(), "The first round must end with a self-drawn win")
    }

    /** 台灣麻將依序補花後自摸、榮和、流局連莊，之後兩局換莊打完整場。 */
    @Test
    fun `taiwan flowers tsumo ron and draw follow the script`() = runTest {
        val rounds = play(HistoryFixtures.TAIWAN_FLOWERS_TSUMO_RON_DRAW).split()
        assertEquals(5, rounds.size)
        assertTrue(rounds[0].any { it is HistoryFact.TileReplacementRoundResolved }, "The first round must replace the dealt flower")
        val drawnFlowers = rounds[0].filterIsInstance<HistoryFact.ActionAccepted>().count { (it.action as? GameAction.Extension)?.value?.id == TaiwanGameAction.RevealFlower.id }
        assertEquals(1, drawnFlowers, "The first round must reveal the drawn flower")
        assertTrue(rounds[0].filterIsInstance<HistoryFact.WinSettled>().single().responsiblePlayerIds.isEmpty(), "The first round must end with a self-drawn win")
        assertTrue(rounds[1].filterIsInstance<HistoryFact.WinSettled>().single().responsiblePlayerIds.isNotEmpty(), "The second round must end with a ron")
        val draw = rounds[2].filterIsInstance<HistoryFact.RoundCompleted>().single().summary
        assertEquals(RoundCompletionClassification.EXHAUSTIVE_DRAW, draw.classification)
        assertEquals(RoundTransitionDirective.RepeatDealer, draw.transitionDirective)
    }

    /** 台灣麻將第一局八仙過海、第二局七搶一，之後兩局換莊打完整場。 */
    @Test
    fun `taiwan eight flowers and robbing follow the script`() = runTest {
        val rounds = play(HistoryFixtures.TAIWAN_EIGHT_FLOWERS_AND_ROBBING).split()
        assertEquals(4, rounds.size)
        rounds.take(2).forEachIndexed { index, round ->
            val won = round.any { it is HistoryFact.WinSettled || (it is HistoryFact.RuleEffectResolved && it.winDetails.isNotEmpty()) }
            assertTrue(won, "Round ${index + 1} must end with a flower win")
        }
    }

    /** 川麻依序出現刮風與下雨，北家自摸後繼續打到流局，流局時有花豬並退回不聽者收到的槓錢。 */
    @Test
    fun `sichuan kans continuing win and exhaustive draw checks follow the script`() = runTest {
        val round = play(HistoryFixtures.SICHUAN_KANS_CONTINUING_WIN_AND_CHECKS).split().single()
        assertEquals(listOf(SichuanSettlementIds.KAN_WIND, SichuanSettlementIds.KAN_RAIN), round.filterIsInstance<HistoryFact.ActionScored>().map { it.reasonId })
        val continuation = round.filterIsInstance<HistoryFact.WinContinuationResolved>().single()
        assertIs<WinRoundDirective.ContinueRound>(continuation.directive, "The self-drawn win must let the round continue")
        assertTrue(continuation.revealsWinnerHands, "A blood battle winner lays the hand down")
        val summary = round.filterIsInstance<HistoryFact.RoundCompleted>().single().summary
        assertEquals(RoundCompletionClassification.WALL_EXHAUSTED_AFTER_WINS, summary.classification)
        assertEquals(listOf(SichuanSettlementIds.FLOWER_PIG), summary.settlementStatusIdsByPlayerId.values.toList())
        val reasons = summary.paymentReasonsByPlayerId.values.flatten().map { it.reasonId }.toSet()
        assertEquals(setOf(SichuanSettlementIds.FLOWER_PIG_CHECK, SichuanSettlementIds.NOT_READY_CHECK, SichuanSettlementIds.KAN_REFUND), reasons)
    }

    /** 川麻血流成河開局先換三張，四家交出腳本指定的牌。贏家不倒牌、留在牌局中繼續打，一直打到牌牆摸完。 */
    @Test
    fun `a sichuan blood flow winner keeps the hand standing and plays on`() = runTest {
        val round = play(HistoryFixtures.SICHUAN_BLOOD_FLOW_WIN).split().single()
        val exchanges = round.filterIsInstance<HistoryFact.RuleDecisionSubmitted>().filter { it.stepId == SichuanRuleDecisionResolver.EXCHANGE_STEP }
        assertEquals(List(4) { 3 }, exchanges.map { assertIs<RuleDecisionSubmission.Tiles>(it.submission).tileIds.size })
        val continuation = round.filterIsInstance<HistoryFact.WinContinuationResolved>().first()
        assertEquals(emptySet(), assertIs<WinRoundDirective.ContinueRound>(continuation.directive).newlyFinishedPlayerIds)
        assertFalse(continuation.revealsWinnerHands, "A blood flow winner keeps the hand standing")
        assertEquals(RoundCompletionClassification.WALL_EXHAUSTED_AFTER_WINS, round.filterIsInstance<HistoryFact.RoundCompleted>().single().summary.classification)
    }

    /**
     * 同一份測試牌譜每次產生的事件順序都相同。
     *
     * 每份測試牌譜都完整打兩遍。
     */
    @Test
    fun `fixtures are reproducible`() = runTest {
        HistoryFixtures.ALL.forEach { fixture ->
            assertEquals(play(fixture).map(::describe), play(fixture).map(::describe), "${fixture.id} must be reproducible")
        }
    }

    /** 腳本要求的動作沒有發生時，產生完畢的檢查會失敗。 */
    @Test
    fun `an unmet script fails verification`() = runTest {
        val fixture = HistoryFixtures.RIICHI_PON_RIICHI_IPPATSU_TSUMO
        val broken = fixture.copy(
            id = "mahjongcraft:riichi/broken",
            rounds = listOf(fixture.rounds.single().copy(steps = fixture.rounds.single().steps + HistoryFixtureStep(Wind.WEST, HistoryFixtureAction.Ron))),
        )
        assertFailsWith<IllegalStateException> { play(broken) }
    }

    /**
     * 照腳本打完整場，確認腳本全部執行完。
     *
     * @param fixture 測試牌譜。
     * @return 整場依序產生的事實。
     */
    private suspend fun play(fixture: HistoryFixture): List<HistoryFact> = playEvents(fixture).map { it.fact }

    /**
     * 打完整場、存成牌譜後讀回第一局，依打牌順序列出每張捨牌。
     *
     * @param fixture 測試牌譜。
     * @return 牌與是否為摸切。
     */
    private suspend fun firstRoundDiscards(fixture: HistoryFixture): List<Pair<String, Boolean>> {
        val events = playEvents(fixture)
        val matchId = events.first().matchId
        val registries = bundledPersistenceRegistries()
        val document = CompactReplayCodec.encodeCompact(events, HistoryRecordingPersistenceMapper(registries), registries, ReplayPresentationNotes.NONE)
        val reader = CompactReplayRoundReader(registries.componentViews)
        val count = assertIs<ReplayReadResult.Success<HistoryRoundEvents>>(reader.readEvents(document, matchId, 1, 0, 1)).value.transactionCount
        val state = assertIs<ReplayReadResult.Success<HistoryRoundState>>(reader.readState(document, matchId, 1, HistoryRoundPosition.AfterTransaction(count - 1))).value
        val discards = state.players.flatMap { it.discards }.associateBy { it.tile }
        return state.discardOrder.map { state.tileCatalog.tiles[it.tileIndex].tile.toString() to discards.getValue(it).isDiscardedFromDraw }
    }

    /**
     * 照腳本打完整場，確認腳本全部執行完。
     *
     * @param fixture 測試牌譜。
     * @return 整場依序產生的歷史事件。
     */
    private suspend fun playEvents(fixture: HistoryFixture): List<HistoryOutboxEvent> {
        val core = bundledCoreExtensionRegistries()
        val runtime = HistoryFixtureRuntime.create(
            fixture = fixture,
            registries = bundledHeadlessFlowRegistries(core),
            aiStrategyServices = core.aiStrategyServices(),
            failurePolicy = ExtensionFailurePolicy.Default,
        )
        val events = mutableListOf<HistoryOutboxEvent>()
        HeadlessHistoryMatchRunner(runtime).events().collect { progress ->
            runtime.store.acknowledgeHistoryEvents(progress.events.mapTo(mutableSetOf()) { it.matchId to it.sequence })
            events += progress.events
        }
        runtime.verify()
        return events
    }

    /**
     * 依局分開事實：每一局從開局或換局開始。
     *
     * @receiver 整場依序產生的事實。
     * @return 每一局的事實。
     */
    private fun List<HistoryFact>.split(): List<List<HistoryFact>> = fold(mutableListOf<MutableList<HistoryFact>>()) { rounds, fact ->
        if (fact is HistoryFact.MatchStarted || fact is HistoryFact.RoundStarted) rounds += mutableListOf<HistoryFact>()
        rounds.lastOrNull()?.add(fact)
        rounds
    }

    /**
     * 不含識別碼的事實描述，用來比較兩次產生的順序。
     *
     * @param fact 事實。
     * @return 事實種類，動作事實再加上動作種類。
     */
    private fun describe(fact: HistoryFact): String = when (fact) {
        is HistoryFact.ActionAccepted -> "${fact::class.simpleName}:${fact.action::class.simpleName}"
        else -> fact::class.simpleName.orEmpty()
    }
}
