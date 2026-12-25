package com.doublemoon1119.mahjongcraft.rules.hongkong.extension

import com.doublemoon1119.mahjongcraft.extension.testing.v0.ExtensionTestSeat
import com.doublemoon1119.mahjongcraft.extension.testing.v0.ExtensionTestTable
import com.doublemoon1119.mahjongcraft.flow.common.game.event.PublicGameActionIds
import com.doublemoon1119.mahjongcraft.flow.common.game.history.HistoryFact
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameCommand
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameConfig
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameFlowConfig
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RuleDecisionSubmission
import com.doublemoon1119.mahjongcraft.flow.common.result.Outcome
import com.doublemoon1119.mahjongcraft.logic.base.GameAction
import com.doublemoon1119.mahjongcraft.logic.base.IdentifiedTile
import com.doublemoon1119.mahjongcraft.logic.base.Tile
import com.doublemoon1119.mahjongcraft.logic.table.MahjongPlayer
import com.doublemoon1119.mahjongcraft.logic.table.PlayerTileAreas
import com.doublemoon1119.mahjongcraft.logic.table.RoundConclusion
import com.doublemoon1119.mahjongcraft.logic.table.TableState
import com.doublemoon1119.mahjongcraft.logic.table.TileWall
import com.doublemoon1119.mahjongcraft.logic.table.TurnPhase
import com.doublemoon1119.mahjongcraft.rules.hongkong.flow.HongKongRoundOutcomeIds
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.component.HongKongPassedWins
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.component.HongKongPlayerComponentViews
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.component.HongKongPlayerComponents
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.component.HongKongTableComponents
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.config.HongKongGameLength
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.config.HongKongPlayerTileAreaIds
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.config.HongKongRuleConfig
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.flower.HongKongFlowerRuleDecisionIds
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.scoring.tilesOf
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.tile.HongKongTileTypes
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds
import kotlin.uuid.Uuid

/** 打完整場與一局香港麻將，驗證補花、花糊、過水與存讀檔。 */
class HongKongFullMatchTest {
    /** 四圈十六局打完才結束，每局換莊、座位不變，分數總和為零。同樣的種子得到相同的歷史。 */
    @Test
    fun `a full match repeats with the same seed`() = runTest {
        val first = play()
        val rounds = first.mapNotNull { fact ->
            when (fact) {
                is HistoryFact.MatchStarted -> fact.tableState
                is HistoryFact.RoundStarted -> fact.tableState
                else -> null
            }
        }
        val seats = rounds.first().players.map { it.id }

        assertEquals(16, rounds.size)
        assertTrue(rounds.all { round -> round.players.map { it.id } == seats }, "The seats changed")
        assertEquals(List(16) { (rounds.first().dealerIndex + it) % 4 }, rounds.map { it.dealerIndex })
        assertTrue(rounds.all { round -> round.players.sumOf { it.score } == 0 }, "Points were created or lost")
        assertTrue(first.any { it is HistoryFact.TileReplacementRoundResolved }, "No flower was replaced")
        assertEquals(first, play())
    }

    /** 每一步之後都存檔再讀回，整場結果仍與不存檔時相同。 */
    @Test
    fun `reloading after every step does not change the match`() = runTest {
        var reloadedPendingFlower = false
        val reloaded = playOneRound { table ->
            if (table.tableState()?.components?.get(HongKongTableComponents.PENDING_FLOWER) != null) reloadedPendingFlower = true
            table.saveAndReload()
        }

        assertTrue(reloadedPendingFlower, "No drawn flower was waiting for its replacement")
        assertEquals(playOneRound {}, reloaded)
        assertEquals(0, reloaded.players.sumOf { it.score })
    }

    /** 摸到第七張花後詢問，途中存檔讀回仍可花糊，並照自摸付分。 */
    @Test
    fun `a flower win survives a reload`() = runTest {
        val table = startWithHumans()
        val dealer = checkNotNull(table.tableState()).currentPlayer
        val winner = prepareFlowers(table)
        assertIs<Outcome.Success<Unit>>(table.perform(dealer.id, GameAction.Discard(checkNotNull(dealer.hand.lastDrawn).id)))
        passAll(table)
        table.runAutomatic()

        val decision = assertNotNull(table.pendingRuleDecision())
        assertEquals(setOf(winner), decision.participantPlayerIds)
        table.saveAndReload()
        assertEquals(decision, table.pendingRuleDecision())
        assertIs<Outcome.Success<Unit>>(table.dispatch(winner, GameCommand.SubmitRuleDecision(decision.id, RuleDecisionSubmission.Choice(PublicGameActionIds.TSUMO))))

        val final = checkNotNull(table.tableState())
        assertEquals(TurnPhase.RoundOver(RoundConclusion.Win(setOf(winner))), final.turnPhase)
        assertEquals(0, final.players.sumOf { it.score })
        assertTrue(final.players.all { (it.score > 0) == (it.id == winner) })
        table.saveAndReload()
        assertEquals(final, table.tableState())
    }

    /** 閒家開局後已有七張花時，摸牌前詢問。放棄或逾時後照常摸牌，不再詢問。 */
    @Test
    fun `passing the opening flower win leads to a normal draw`() = runTest {
        listOf(false, true).forEach { timesOut ->
            val table = startWithHumans()
            val asked = askOpeningFlowerWin(table)
            val decision = assertNotNull(table.pendingRuleDecision())
            if (timesOut) {
                assertTrue(table.advanceTime(TIMEOUT))
            } else {
                assertIs<Outcome.Success<Unit>>(table.dispatch(asked, GameCommand.SubmitRuleDecision(decision.id, RuleDecisionSubmission.Choice(HongKongFlowerRuleDecisionIds.PASS_FLOWER_WIN))))
                table.saveAndReload()
            }
            table.runAutomatic()

            val state = checkNotNull(table.tableState())
            assertNull(table.pendingRuleDecision(), "timesOut: $timesOut")
            assertEquals(asked, state.currentPlayer.id)
            assertEquals(TurnPhase.AwaitingAction, state.turnPhase)
        }
    }

    /** 閒家在第一次摸牌前花糊，三家照自摸付分，牌譜記下這次結算。 */
    @Test
    fun `an opening flower win settles the round`() = runTest {
        val table = startWithHumans()
        val winner = askOpeningFlowerWin(table)
        val decision = assertNotNull(table.pendingRuleDecision())
        assertIs<Outcome.Success<Unit>>(table.dispatch(winner, GameCommand.SubmitRuleDecision(decision.id, RuleDecisionSubmission.Choice(PublicGameActionIds.TSUMO))))

        val final = checkNotNull(table.tableState())
        assertEquals(TurnPhase.RoundOver(RoundConclusion.Win(setOf(winner))), final.turnPhase)
        assertEquals(0, final.players.sumOf { it.score })
        assertTrue(final.players.all { (it.score > 0) == (it.id == winner) })
        val settled = table.historyFacts().filterIsInstance<HistoryFact.WinSettled>().single()
        assertEquals(HongKongRoundOutcomeIds.FLOWER_WIN, settled.outcomeId)
        table.saveAndReload()
        assertEquals(final, table.tableState())
    }

    /**
     * 讓莊家的下一家在開局後已有七張花，莊家打牌後停在詢問他的時候，並存檔讀回。
     *
     * @return 被詢問的玩家。
     */
    private suspend fun askOpeningFlowerWin(table: ExtensionTestTable): Uuid {
        val dealer = checkNotNull(table.tableState()).currentPlayer
        val asked = prepareFlowers(table, revealedCount = 7, drawsNext = false)
        assertIs<Outcome.Success<Unit>>(table.perform(dealer.id, GameAction.Discard(checkNotNull(dealer.hand.lastDrawn).id)))
        passAll(table)
        val decision = assertNotNull(table.pendingRuleDecision())
        assertEquals(setOf(asked), decision.participantPlayerIds)
        assertEquals(TurnPhase.AwaitingDraw, table.tableState()?.turnPhase)
        table.saveAndReload()
        assertEquals(decision, table.pendingRuleDecision())
        return asked
    }

    /** 可以碰卻放過的牌，即使被別人上走也記為放過。 */
    @Test
    fun `a declined claim counts even when another player takes the tile`() = runTest {
        val table = startWithHumans()
        val (dealer, next, passing) = table.playerIds().let { ids -> checkNotNull(table.tableState()).let { state -> List(3) { state.players[(state.currentPlayerIndex + it) % ids.size].id } } }
        table.prepareTable { state ->
            state.copy(
                players = state.players.map { player ->
                    when (player.id) {
                        dealer -> player.copy(hand = player.hand.copy(lastDrawn = player.hand.lastDrawn?.copy(tile = tilesOf("5m").single())))
                        next -> player.holding("46m1379p1379sESW")
                        passing -> player.holding("55m1379p1379sNCF")
                        else -> player.holding("1379m1379p1379sB")
                    }
                },
            )
        }
        assertIs<Outcome.Success<Unit>>(table.perform(dealer, GameAction.Discard(checkNotNull(checkNotNull(table.tableState()).currentPlayer.hand.lastDrawn).id)))
        val chow = assertIs<Outcome.Success<List<GameAction>>>(table.legalActions(next)).value.first { it is GameAction.Chi }
        assertIs<Outcome.Success<Unit>>(table.perform(passing, GameAction.Pass))
        assertIs<Outcome.Success<Unit>>(table.perform(next, chow))

        val passed = checkNotNull(table.tableState()).players.associate { it.id to it.components[HongKongPlayerComponents.PASSED_CLAIMS]?.tiles.orEmpty() }
        assertEquals(tilesOf("5m").toSet(), passed[passing])
        assertEquals(emptySet(), passed[next])
        assertEquals(tilesOf("5m").toSet(), passed[dealer])
    }

    /** 過水經過正式網路格式後，只有本人收得到。 */
    @Test
    fun `only the owner sees the passed wins`() = runTest {
        val table = startWithHumans()
        val (owner, other) = table.playerIds()
        val passed = HongKongPassedWins(tilesOf("9p").toSet())
        table.prepareTable { state ->
            state.copy(players = state.players.map { if (it.id == owner) it.copy(components = it.components.with(HongKongPlayerComponents.PASSED_WINS, passed)) else it })
        }

        suspend fun seenBy(observer: Uuid) = assertNotNull(table.networkViewFor(observer)).players.single { it.id == owner }.componentViews[HongKongPlayerComponentViews.PASSED_WINS]
        assertEquals(passed, seenBy(owner))
        assertNull(seenBy(other))
        assertNull(seenBy(Uuid.random()))
    }

    /**
     * 讓下一位摸牌的玩家已有若干花牌，需要時在牌牆的下一張再放一張花牌。其他花牌換成一萬。
     *
     * @param table 測試牌桌。
     * @param revealedCount 已亮出的花牌張數。
     * @param drawsNext 牌牆的下一張是否為花牌。
     * @return 下一位玩家。
     */
    private suspend fun prepareFlowers(
        table: ExtensionTestTable,
        revealedCount: Int = 6,
        drawsNext: Boolean = true,
    ): Uuid {
        val state = checkNotNull(table.tableState())
        val next = state.players[(state.currentPlayerIndex + 1) % 4].id
        val flowers = HongKongTileTypes.ALL.map { Tile.Extension(it) }
        table.prepareTable { current ->
            val wall = current.tileWall.getAllTiles().mapIndexed { index, tile ->
                when {
                    drawsNext && index == 0 -> tile.copy(tile = flowers[revealedCount])
                    HongKongTileTypes.isFlower(tile.tile) -> tile.copy(tile = tilesOf("1m").single())
                    else -> tile
                }
            }
            val revealed = flowers.take(revealedCount).map { IdentifiedTile(Uuid.random(), it) }
            current.copy(
                players = current.players.map { player ->
                    player.copy(tileAreas = if (player.id == next) PlayerTileAreas.EMPTY.withArea(HongKongPlayerTileAreaIds.FLOWERS, revealed) else PlayerTileAreas.EMPTY)
                },
                tileWall = TileWall(wall),
            )
        }
        return next
    }

    /** 保留牌張識別碼，把立牌換成文字牌例的牌面。 */
    private fun MahjongPlayer.holding(text: String): MahjongPlayer {
        val faces = tilesOf(text)
        return copy(hand = hand.copy(tiles = hand.tiles.mapIndexed { index, tile -> tile.copy(tile = faces[index]) }))
    }

    /** 可以回應的玩家都跳過。 */
    private suspend fun passAll(table: ExtensionTestTable) {
        table.playerIds().forEach { playerId ->
            if ((table.legalActions(playerId) as? Outcome.Success)?.value?.contains(GameAction.Pass) == true) table.perform(playerId, GameAction.Pass)
        }
    }

    /** 四位真人開局，補完開局的花並停在莊家打牌之前。 */
    private suspend fun startWithHumans(): ExtensionTestTable {
        val table = ExtensionTestTable.create(
            extensions = listOf(HongKongMahjongExtension),
            config = GameConfig(HongKongRuleConfig(), GameFlowConfig()),
            seats = List(4) { ExtensionTestSeat.Human },
        )
        assertIs<Outcome.Success<Unit>>(table.start(seatOrder = table.playerIds()))
        table.runAutomatic()
        return table
    }

    /**
     * 逐步打完一局，取得最後的桌況。
     *
     * @param afterStep 每一步之後執行的動作。
     */
    private suspend fun playOneRound(afterStep: suspend (ExtensionTestTable) -> Unit): TableState {
        val table = ExtensionTestTable.create(
            extensions = listOf(HongKongMahjongExtension),
            config = GameConfig(HongKongRuleConfig(), GameFlowConfig()),
            seats = listOf(ExtensionTestSeat.Human) + List(3) { ExtensionTestSeat.Ai() },
        )
        assertIs<Outcome.Success<Unit>>(table.start(seatOrder = table.playerIds()))
        var last = checkNotNull(table.tableState())
        while (table.tableState() != null) {
            // 一步就停下時會以例外回報還沒結束。
            val isWaiting = runCatching { table.runAutomatic(maxSteps = 1) }.isSuccess
            table.tableState()?.let { last = it }
            if (isWaiting && !table.advanceTime(TIMEOUT)) break
            if (table.tableState() != null) afterStep(table)
        }
        return last
    }

    /** 四位玩家都逾時代打，打完一整場並取得歷史。 */
    private suspend fun play(): List<HistoryFact> {
        val table = ExtensionTestTable.create(
            extensions = listOf(HongKongMahjongExtension),
            config = GameConfig(HongKongRuleConfig(gameLength = HongKongGameLength.FourWinds), GameFlowConfig()),
            seats = List(4) { ExtensionTestSeat.Human },
        )
        assertIs<Outcome.Success<Unit>>(table.start(seatOrder = table.playerIds()))
        table.saveAndReload()
        do {
            table.runAutomatic(maxSteps = MAX_STEPS)
        } while (table.game()?.isMatchOver == false && table.advanceTime(TIMEOUT))
        assertEquals(null, table.game(), "The match did not finish")
        return table.historyFacts()
    }

    private companion object {
        /** 一整場對局所需的自動步驟上限。 */
        const val MAX_STEPS = 100_000

        /** 讓決定逾時的時間。 */
        val TIMEOUT = 60.seconds
    }
}
