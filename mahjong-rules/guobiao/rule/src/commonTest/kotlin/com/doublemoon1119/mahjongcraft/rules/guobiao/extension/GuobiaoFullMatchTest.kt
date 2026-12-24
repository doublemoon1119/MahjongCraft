package com.doublemoon1119.mahjongcraft.rules.guobiao.extension

import com.doublemoon1119.mahjongcraft.extension.testing.v0.ExtensionTestSeat
import com.doublemoon1119.mahjongcraft.extension.testing.v0.ExtensionTestTable
import com.doublemoon1119.mahjongcraft.flow.common.game.history.HistoryFact
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameCommand
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameConfig
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameFlowConfig
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RuleDecisionSubmission
import com.doublemoon1119.mahjongcraft.flow.common.result.Outcome
import com.doublemoon1119.mahjongcraft.logic.table.MahjongPlayer
import com.doublemoon1119.mahjongcraft.logic.table.TableState
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.action.GUOBIAO_REVEAL_FLOWER_ACTION
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.component.GuobiaoTableComponents
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.config.GuobiaoGameLength
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.config.GuobiaoPlayerTileAreaIds
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.config.GuobiaoRuleConfig
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.flower.GuobiaoFlowerRuleDecisionIds
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.tile.GuobiaoTileTypes
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds
import kotlin.uuid.Uuid

/** 打完整場與一局國標麻將，驗證換位、補花與存讀檔。 */
class GuobiaoFullMatchTest {
    /** 十六局打完才結束，每圈換位，過程中會補花、存檔讀回後繼續。同樣的種子得到相同的歷史。 */
    @Test
    fun `a full match changes seats and repeats with the same seed`() = runTest {
        val first = play()
        val rounds = first.mapNotNull { fact ->
            when (fact) {
                is HistoryFact.MatchStarted -> fact.tableState
                is HistoryFact.RoundStarted -> fact.tableState
                else -> null
            }
        }
        val original = rounds.first().players.let { players -> List(4) { players[(rounds.first().dealerIndex + it) % 4].id } }

        assertEquals(16, rounds.size)
        assertEquals(listOf(0, 1, 2, 3, 1, 0, 3, 2, 2, 3, 1, 0, 3, 2, 0, 1), rounds.map { original.indexOf(it.dealerPlayerId) })
        assertTrue(rounds.all { round -> round.players.sumOf { it.score } == 0 }, "Points were created or lost")
        assertTrue(first.any { it is HistoryFact.TileReplacementRoundResolved }, "No flower was replaced")
        assertEquals(first, play())
    }

    /** 每一步之後都存檔再讀回，包括花牌已亮出、還沒補牌的時候，整場結果仍與不存檔時相同。 */
    @Test
    fun `reloading after every step does not change the match`() = runTest {
        var reloadedPendingFlower = false
        val reloaded = playOneRound { table ->
            if (table.tableState()?.components?.get(GuobiaoTableComponents.PENDING_FLOWER_REPLACEMENT) != null) reloadedPendingFlower = true
            table.saveAndReload()
        }

        assertTrue(reloadedPendingFlower, "No drawn flower was waiting for its replacement")
        assertEquals(playOneRound {}, reloaded)
        assertEquals(0, reloaded.players.sumOf { it.score })
    }

    /** 可以不補花時，電腦玩家仍把手上的花全部補掉，牌牆還有牌時不留也不打出。每一步都存檔再讀回。 */
    @Test
    fun `computer players always replace their flowers`() = runTest {
        var revealedByAi = 0
        val final = playOneRound(OPTIONAL_FLOWERS) { table ->
            val state = checkNotNull(table.tableState())
            table.saveAndReload()
            if (table.pendingRuleDecision() != null || state.tileWall.remainingCount == 0) return@playOneRound
            val computers = state.players.drop(1)
            revealedByAi = maxOf(revealedByAi, computers.sumOf { it.revealedFlowerCount() })
            computers.forEach { player ->
                assertTrue(player.discardPile.entries.none { GuobiaoTileTypes.isFlower(it.tile.tile) }, "A computer player discarded a flower")
                if (player.id != state.currentPlayer.id) {
                    assertTrue(player.hand.standingTiles.none { GuobiaoTileTypes.isFlower(it.tile) }, "A computer player kept a flower")
                }
            }
        }

        assertTrue(revealedByAi > 0, "No computer player revealed a flower")
        assertEquals(0, final.players.sumOf { it.score })
    }

    /** 開局把花都留著，之後在自己的回合可以補一張花，補完仍輪到自己。詢問途中存檔讀回後繼續。 */
    @Test
    fun `a player may keep a flower and replace it on their turn`() = runTest {
        val table = ExtensionTestTable.create(
            extensions = listOf(GuobiaoMahjongExtension),
            config = GameConfig(OPTIONAL_FLOWERS, GameFlowConfig()),
            seats = List(4) { ExtensionTestSeat.Human },
        )
        assertIs<Outcome.Success<Unit>>(table.start(seatOrder = table.playerIds()))
        table.runAutomatic()
        val asked = mutableListOf<Uuid>()
        while (true) {
            val decision = table.pendingRuleDecision() ?: break
            table.saveAndReload()
            val playerId = decision.participantPlayerIds.single()
            assertIs<Outcome.Success<Unit>>(table.dispatch(playerId, GameCommand.SubmitRuleDecision(decision.id, RuleDecisionSubmission.Choice(GuobiaoFlowerRuleDecisionIds.KEEP_FLOWERS))))
            asked += playerId
            table.runAutomatic()
        }
        assertTrue(asked.isNotEmpty(), "No player was dealt a flower")
        assertEquals(asked.distinct(), asked, "A player who kept the flowers was asked again")
        assertTrue(checkNotNull(table.tableState()).players.all { it.revealedFlowerCount() == 0 })

        var before = checkNotNull(table.tableState())
        while (before.currentPlayer.id !in asked) {
            assertTrue(table.advanceTime(TIMEOUT), "The round stopped before a player with a flower had a turn")
            table.runAutomatic()
            before = checkNotNull(table.tableState())
        }
        val playerId = before.currentPlayer.id
        assertIs<Outcome.Success<Unit>>(table.perform(playerId, GUOBIAO_REVEAL_FLOWER_ACTION))
        val after = checkNotNull(table.tableState())

        assertEquals(playerId, after.currentPlayer.id)
        assertEquals(1, after.currentPlayer.revealedFlowerCount())
        val flower = after.currentPlayer.tileAreas[GuobiaoPlayerTileAreaIds.FLOWERS]?.tiles.orEmpty().single()
        val replacement = checkNotNull(after.currentPlayer.hand.lastDrawn)
        assertEquals(before.currentPlayer.hand.standingTiles.toSet() - flower + replacement, after.currentPlayer.hand.standingTiles.toSet())
        assertEquals(before.tileWall.remainingCount - 1, after.tileWall.remainingCount)
        assertNull(after.components[GuobiaoTableComponents.PENDING_FLOWER_REPLACEMENT])
    }

    /** 已亮出的花牌張數。 */
    private fun MahjongPlayer.revealedFlowerCount(): Int = tileAreas[GuobiaoPlayerTileAreaIds.FLOWERS]?.tiles.orEmpty().size

    /**
     * 逐步打完一局，取得最後的桌況。
     *
     * @param config 規則設定。
     * @param afterStep 每一步之後執行的動作。
     */
    private suspend fun playOneRound(config: GuobiaoRuleConfig = GuobiaoRuleConfig(), afterStep: suspend (ExtensionTestTable) -> Unit): TableState {
        val table = ExtensionTestTable.create(
            extensions = listOf(GuobiaoMahjongExtension),
            config = GameConfig(config, GameFlowConfig()),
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
            extensions = listOf(GuobiaoMahjongExtension),
            config = GameConfig(GuobiaoRuleConfig(gameLength = GuobiaoGameLength.FourWinds), GameFlowConfig()),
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
        /** 玩家可以不補花的設定。 */
        val OPTIONAL_FLOWERS = GuobiaoRuleConfig(optionalFlowerReplacement = true)

        /** 一整場對局所需的自動步驟上限。 */
        const val MAX_STEPS = 100_000

        /** 讓主持人的決定逾時的時間。 */
        val TIMEOUT = 60.seconds
    }
}
