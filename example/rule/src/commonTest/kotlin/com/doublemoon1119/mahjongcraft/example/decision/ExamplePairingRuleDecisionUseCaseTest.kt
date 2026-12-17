package com.doublemoon1119.mahjongcraft.example.decision

import com.doublemoon1119.mahjongcraft.example.ExampleMahjongExtension
import com.doublemoon1119.mahjongcraft.example.pairing.ExamplePairingIds
import com.doublemoon1119.mahjongcraft.example.pairing.ExamplePairingRuleConfig
import com.doublemoon1119.mahjongcraft.extension.testing.v0.ExtensionTestSeat
import com.doublemoon1119.mahjongcraft.extension.testing.v0.ExtensionTestTable
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameCommand
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameConfig
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameFlowConfig
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RuleDecisionConfig
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RuleDecisionSubmission
import com.doublemoon1119.mahjongcraft.flow.common.result.Outcome
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.time.Duration.Companion.seconds
import kotlin.uuid.Uuid

/** 以正式對局流程驗證簡易配對規則的換牌選擇。 */
class ExamplePairingRuleDecisionUseCaseTest {
    /** 三位玩家收齊兩張選牌後才同時交換，且未公開的選牌不會被其他觀察者看見。 */
    @Test
    fun `three players exchange two tiles only after every submission`() = runTest {
        val table = ExtensionTestTable.create(
            extensions = listOf(ExampleMahjongExtension()),
            config = GameConfig(
                ruleConfig = ExamplePairingRuleConfig(exchangeEnabled = true),
                flowConfig = GameFlowConfig(ruleDecision = RuleDecisionConfig(30.seconds)),
            ),
            seats = List(3) { ExtensionTestSeat.Human },
        )
        assertIs<Outcome.Success<Unit>>(table.start(seatOrder = table.playerIds()))
        table.runAutomatic()
        val opened = assertNotNull(table.game())
        val ruleDecision = assertNotNull(opened.pendingRuleDecision)
        assertEquals(ExamplePairingIds.RULE_MODULE + "/exchange", ruleDecision.stepId)
        val initialTable = opened.tableState
        val playerIds = initialTable.players.map { it.id }
        val selected = initialTable.players.associate { player -> player.id to player.hand.standingTiles.take(2).map { it.id }.toSet() }

        suspend fun submit(playerId: Uuid, tileIds: Set<Uuid>) = table.dispatch(
            playerId = playerId,
            command = GameCommand.SubmitRuleDecision(ruleDecision.id, RuleDecisionSubmission.Tiles(tileIds)),
        )

        assertIs<Outcome.Error<*>>(submit(playerIds[0], selected.getValue(playerIds[0]).take(1).toSet()))
        assertIs<Outcome.Error<*>>(submit(playerIds[0], selected.getValue(playerIds[0]) + initialTable.players[0].hand.standingTiles[2].id))
        assertIs<Outcome.Error<*>>(submit(playerIds[0], setOf(Uuid.random(), Uuid.random())))

        assertIs<Outcome.Success<Unit>>(submit(playerIds[0], selected.getValue(playerIds[0])))
        assertEquals(initialTable.players.map { it.hand }, assertNotNull(table.game()).tableState.players.map { it.hand })
        assertEquals(RuleDecisionSubmission.Tiles(selected.getValue(playerIds[0])), assertNotNull(table.ruleDecisionViewFor(playerIds[0])).ownSubmission)
        assertNull(assertNotNull(table.ruleDecisionViewFor(playerIds[1])).ownSubmission)

        assertIs<Outcome.Success<Unit>>(submit(playerIds[1], selected.getValue(playerIds[1])))
        assertEquals(initialTable.players.map { it.hand }, assertNotNull(table.game()).tableState.players.map { it.hand })

        assertIs<Outcome.Success<Unit>>(submit(playerIds[2], selected.getValue(playerIds[2])))
        val resolved = assertNotNull(table.game())
        assertNull(resolved.pendingRuleDecision)
        playerIds.forEachIndexed { index, playerId ->
            val sourceId = playerIds[(index - 1 + playerIds.size) % playerIds.size]
            val incoming = selected.getValue(sourceId)
            val standing = resolved.tableState.players.single { it.id == playerId }.hand.standingTiles.map { it.id }.toSet()
            assertEquals(incoming, standing intersect incoming)
        }
        val before = initialTable.players.flatMap { it.hand.standingTiles }.map { it.id }
        val after = resolved.tableState.players.flatMap { it.hand.standingTiles }.map { it.id }
        assertEquals(before.toSet(), after.toSet())
        assertEquals(9, after.distinct().size)
    }
}
