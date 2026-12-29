package com.doublemoon1119.mahjongcraft.flow.server.game.presentation

import com.doublemoon1119.mahjongcraft.flow.common.error.platform.ExtensionFailurePolicy
import com.doublemoon1119.mahjongcraft.flow.common.game.history.HistoryFact
import com.doublemoon1119.mahjongcraft.flow.common.game.model.PendingGameTransition
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RuleDecisionWinOutcome
import com.doublemoon1119.mahjongcraft.flow.common.game.model.WinSettlementDetailValue
import com.doublemoon1119.mahjongcraft.flow.server.api.extension.v0.RuleDecisionWin
import com.doublemoon1119.mahjongcraft.flow.server.game.conclusion.RoundConclusionClaims
import com.doublemoon1119.mahjongcraft.flow.server.game.conclusion.RoundConclusionCredential
import com.doublemoon1119.mahjongcraft.logic.base.Tile
import com.doublemoon1119.mahjongcraft.logic.base.TileFaceView
import com.doublemoon1119.mahjongcraft.logic.registry.platform.MahjongModuleRegistryImpl
import com.doublemoon1119.mahjongcraft.rules.taiwan.extension.TaiwanMahjongExtension
import com.doublemoon1119.mahjongcraft.rules.taiwan.flow.TaiwanRoundOutcomeIds
import com.doublemoon1119.mahjongcraft.rules.taiwan.flow.TaiwanSpecialFlowerWinDetail
import com.doublemoon1119.mahjongcraft.rules.taiwan.flow.TaiwanWinCelebrationCueIds
import com.doublemoon1119.mahjongcraft.rules.taiwan.flow.TaiwanWinSettlementIds
import com.doublemoon1119.mahjongcraft.rules.taiwan.logic.config.TaiwanPlayerTileAreaIds
import com.doublemoon1119.mahjongcraft.rules.taiwan.logic.config.TaiwanRuleConfig
import com.doublemoon1119.mahjongcraft.rules.taiwan.logic.tai.TaiwanTaiType
import com.doublemoon1119.mahjongcraft.rules.taiwan.logic.tai.flower.calculateTaiwanSevenFlowers
import com.doublemoon1119.mahjongcraft.rules.taiwan.logic.tile.TaiwanTileTypes
import com.doublemoon1119.mahjongcraft.rules.testing.bundledCoreExtensionRegistries
import com.doublemoon1119.mahjongcraft.rules.testing.registerBundledRuleModules
import com.doublemoon1119.mahjongcraft.testing.logic.base.FakeIdentifiedTileFactory
import com.doublemoon1119.mahjongcraft.testing.logic.table.FakeMahjongPlayerFactory
import com.doublemoon1119.mahjongcraft.testing.logic.table.FakeTableStateFactory
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.uuid.Uuid

/** [RuleDecisionWinPresentationStager] 的特殊花胡交接測試。 */
class RuleDecisionWinPresentationStagerTest {
    /**
     * 七搶一的演出與結算應使用規則提供的結果、成立花牌與責任玩家，不呈現成一般自摸，並帶上規則給的展示理由。不攤牌，
     * 結算只列出自己的七張花與被搶的那張。歷史紀錄與自摸、榮和相同寫成胡牌結算。不攤牌時不記手牌，攤牌時記下立牌與和牌張。
     */
    @Test
    @Suppress("DEPRECATION") // 台灣麻將在 0.5.0 改用 FlowerTiles 之前仍使用這些花牌。
    fun `stage presents special win identity and responsibility`() = runTest {
        val flowers = TaiwanTileTypes.ALL.map { FakeIdentifiedTileFactory.create(Tile.Extension(it)) }
        val ownFlowers = flowers.dropLast(1)
        val robbedFlower = flowers.last()
        val winner = FakeMahjongPlayerFactory.create().let { it.copy(tileAreas = it.tileAreas.withArea(TaiwanPlayerTileAreaIds.FLOWERS, ownFlowers)) }
        val payer = FakeMahjongPlayerFactory.create().let { it.copy(tileAreas = it.tileAreas.withArea(TaiwanPlayerTileAreaIds.FLOWERS, listOf(robbedFlower))) }
        val others = List(2) { FakeMahjongPlayerFactory.create() }
        val previous = FakeTableStateFactory.create(
            players = listOf(winner, payer) + others,
            config = TaiwanRuleConfig(),
        )
        val current = previous.copy(
            players = previous.players.map { player ->
                when (player.id) {
                    winner.id -> player.copy(score = player.score + 8)
                    payer.id -> player.copy(score = player.score - 8)
                    else -> player
                }
            },
        )
        val winningFlowerId = robbedFlower.id
        val moduleRegistry = MahjongModuleRegistryImpl().also(::registerBundledRuleModules)
        val detailResolvers = WinSettlementDetailResolverRegistry(bundledCoreExtensionRegistries().componentRegistry, ExtensionFailurePolicy.Default, WinSettlementDetailFailureReporter.NONE).apply {
            TaiwanMahjongExtension.registerWinSettlementDetailResolvers(this)
            freeze()
        }
        val handoff = WinPresentationHandoff()
        val stager = RuleDecisionWinPresentationStager(handoff, detailResolvers)

        fun win(revealsWinnerHands: Boolean) = RuleDecisionWin(
            outcome = RuleDecisionWinOutcome(
                outcomeId = TaiwanRoundOutcomeIds.SEVEN_FLOWERS,
                winnerPlayerIds = setOf(winner.id),
                responsiblePlayerIds = setOf(payer.id),
                winningTileId = winningFlowerId,
                revealsWinnerHands = revealsWinnerHands,
            ),
            scoreDeltas = current.players.associate { player ->
                val oldScore = previous.players.first { it.id == player.id }.score
                player.id to (player.score - oldScore)
            },
            extensionDetail = TaiwanSpecialFlowerWinDetail(
                taiTypeId = TaiwanWinSettlementIds.tai(TaiwanTaiType.SevenFlowers),
                tai = calculateTaiwanSevenFlowers().tai,
                winningFlowerId = winningFlowerId,
            ),
            celebrationCueIds = mapOf(winner.id to listOf(TaiwanWinCelebrationCueIds.bigHand(TaiwanTaiType.SevenFlowers))),
        )

        fun settlement(win: RuleDecisionWin) = stager.settlement(
            previousState = previous,
            currentState = current,
            module = moduleRegistry.getModule(current.config),
            aiPlayerIds = emptySet(),
            win = win,
        )
        val hidden = win(revealsWinnerHands = false)
        val hiddenSettlement = settlement(hidden)

        val credential = RoundConclusionCredential(
            venueId = previous.id,
            matchId = Uuid.random(),
            roundSerial = current.roundSerial,
            openingGeneration = 1L,
            loadGeneration = 0L,
            transition = PendingGameTransition.BeginRoundEndDecision(1L),
        )
        val staged = RoundConclusionClaims().withScope(previous.id) { scope ->
            scope.accept(credential)
            stager.stage(credential = credential, currentState = current, win = hidden, settlement = hiddenSettlement)
            assertNotNull(handoff.take(credential))
        }
        assertEquals(winningFlowerId, staged.celebration.winningTileId)
        assertEquals(TaiwanRoundOutcomeIds.SEVEN_FLOWERS, staged.settlement.outcomeId)
        assertFalse(staged.celebration.isTsumo)
        assertFalse(staged.celebration.revealsWinnerHands)
        assertEquals(listOf("mahjongcraft:taiwan/big_hand/seven_flowers"), staged.celebration.winners.single().cueIds)
        val winnerPresentation = staged.settlement.winners.single()
        assertEquals(emptyList(), winnerPresentation.standingTileIds)
        val fields = winnerPresentation.detailFields.associate { it.id to it.value }
        assertEquals(
            expected = WinSettlementDetailValue.TileFaces(ownFlowers.map { TileFaceView(it.tile) }),
            actual = fields[TaiwanWinSettlementIds.FLOWERS_FIELD],
        )
        assertEquals(WinSettlementDetailValue.TileFaces(listOf(TileFaceView(robbedFlower.tile))), fields[TaiwanWinSettlementIds.WINNING_FLOWER_FIELD])

        val draft = stager.historyDraft(win = hidden, settlement = hiddenSettlement)
        assertFalse(draft.extensionDataUnavailable)
        val fact = assertIs<HistoryFact.WinSettled>(draft.fact)
        assertEquals(TaiwanRoundOutcomeIds.SEVEN_FLOWERS, fact.outcomeId)
        assertEquals(listOf(payer.id), fact.responsiblePlayerIds)
        val details = fact.winDetails.single()
        assertEquals(winner.id, details.playerId)
        assertEquals(winnerPresentation.detailFields, details.detailFields)
        assertNull(details.hand)
        // 不攤牌時不記手牌，但仍記下和牌張，回放才能把胡牌特效打在它上面。
        assertEquals(winningFlowerId, fact.winningTileId)

        val shown = win(revealsWinnerHands = true)
        val revealed = assertIs<HistoryFact.WinSettled>(
            value = stager.historyDraft(win = shown, settlement = settlement(shown)).fact,
        ).winDetails.single().hand
        assertEquals(winner.hand.standingTiles.map { it.id }.toSet(), assertNotNull(revealed).standingTileIds.toSet())
        assertEquals(winningFlowerId, revealed.winningTileId)

        // 兩位贏家各自的展示理由依座位交給各自的演出，不會互換。
        val secondWinner = others.first()
        val bothWin = hidden.copy(
            outcome = hidden.outcome.copy(winnerPlayerIds = setOf(winner.id, secondWinner.id)),
            celebrationCueIds = mapOf(
                winner.id to listOf(TaiwanWinCelebrationCueIds.bigHand(TaiwanTaiType.SevenFlowers)),
                secondWinner.id to listOf(TaiwanWinCelebrationCueIds.bigHand(TaiwanTaiType.EightFlowers)),
            ),
        )
        val bothCredential = credential.copy(roundSerial = credential.roundSerial + 1)
        val bothStaged = RoundConclusionClaims().withScope(previous.id) { scope ->
            scope.accept(bothCredential)
            stager.stage(credential = bothCredential, currentState = current, win = bothWin, settlement = hiddenSettlement)
            assertNotNull(handoff.take(bothCredential))
        }
        assertEquals(
            expected = mapOf(
                current.players.indexOfFirst { it.id == winner.id } to listOf(TaiwanWinCelebrationCueIds.bigHand(TaiwanTaiType.SevenFlowers)),
                current.players.indexOfFirst { it.id == secondWinner.id } to listOf(TaiwanWinCelebrationCueIds.bigHand(TaiwanTaiType.EightFlowers)),
            ),
            actual = bothStaged.celebration.winners.associate { it.seatIndex to it.cueIds },
        )
    }
}
