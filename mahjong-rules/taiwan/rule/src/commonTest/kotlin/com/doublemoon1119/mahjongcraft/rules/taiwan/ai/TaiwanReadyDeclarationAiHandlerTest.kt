package com.doublemoon1119.mahjongcraft.rules.taiwan.ai

import com.doublemoon1119.mahjongcraft.ai.api.extension.v0.AiDecisionContext
import com.doublemoon1119.mahjongcraft.ai.api.extension.v0.AiDecisionPhase
import com.doublemoon1119.mahjongcraft.ai.api.extension.v0.ExtensionCommandCandidate
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameCommand
import com.doublemoon1119.mahjongcraft.logic.base.Hand
import com.doublemoon1119.mahjongcraft.logic.base.IdentifiedTile
import com.doublemoon1119.mahjongcraft.logic.base.Tile
import com.doublemoon1119.mahjongcraft.logic.base.Wind
import com.doublemoon1119.mahjongcraft.rules.taiwan.flow.TaiwanDeclareReadyCommand
import com.doublemoon1119.mahjongcraft.rules.taiwan.logic.TaiwanRuleModule
import com.doublemoon1119.mahjongcraft.rules.taiwan.logic.action.TAIWAN_DECLARE_READY_ACTION
import com.doublemoon1119.mahjongcraft.rules.taiwan.logic.action.TaiwanGameAction
import com.doublemoon1119.mahjongcraft.rules.taiwan.logic.component.TaiwanDiscardPile
import com.doublemoon1119.mahjongcraft.rules.taiwan.logic.config.TaiwanRuleConfig
import com.doublemoon1119.mahjongcraft.rules.taiwan.logic.config.TaiwanRuleModuleIds
import com.doublemoon1119.mahjongcraft.rules.taiwan.testing.toTaiwanSnapshotForTests
import com.doublemoon1119.mahjongcraft.testing.logic.base.FakeIdentifiedTileFactory
import com.doublemoon1119.mahjongcraft.testing.logic.table.FakeMahjongPlayerFactory
import com.doublemoon1119.mahjongcraft.testing.logic.table.FakeTableStateFactory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.uuid.Uuid

/** 台灣麻將 AI 宣告聽牌時能選的打牌。 */
class TaiwanReadyDeclarationAiHandlerTest {
    /** 五組完成的面子、一張五筒，加上剛摸到的東風：打五筒或東風都單騎聽牌，拆面子則沒有聽牌。 */
    private val hand = Hand(
        tiles = (
            (1..9).map { Tile.Numeric(Tile.Suit.Character, it) } +
                (1..6).map { Tile.Numeric(Tile.Suit.Bamboo, it) } +
                FLOATING_DOT
            ).map { FakeIdentifiedTileFactory.create(it) },
        lastDrawn = FakeIdentifiedTileFactory.create(Tile.Honor.East),
    )

    /** 每一張打出後仍聽牌的牌各有一個宣告候選。 */
    @Test
    fun `every discard that keeps the hand ready becomes a candidate`() {
        assertEquals(setOf(candidate(floatingDot()), candidate(checkNotNull(hand.lastDrawn))), candidates(discardableTileIds = null).toSet())
    }

    /** 規則不允許打出的牌不會成為候選。 */
    @Test
    fun `a tile the rules do not let the player discard is left out`() {
        assertEquals(listOf(candidate(floatingDot())), candidates(discardableTileIds = setOf(floatingDot().id)))
    }

    /** 手牌中沒有成面子的五筒。 */
    private fun floatingDot(): IdentifiedTile = hand.tiles.single { it.tile == FLOATING_DOT }

    /**
     * 打出 [tile] 並宣告聽牌的候選。
     *
     * @param tile 打出的牌。
     * @return 預期的候選。
     */
    private fun candidate(tile: IdentifiedTile): ExtensionCommandCandidate = ExtensionCommandCandidate(
        command = GameCommand.Extension(TaiwanDeclareReadyCommand(tile.id)),
        discardTileId = tile.id,
        declaration = TAIWAN_DECLARE_READY_ACTION,
    )

    /**
     * 莊家持有 [hand] 時的宣告候選。
     *
     * @param discardableTileIds 規則允許打出的牌；null 表示不限制。
     * @return AI 能選的候選。
     */
    private fun candidates(discardableTileIds: Set<Uuid>?): List<ExtensionCommandCandidate> {
        val config = TaiwanRuleConfig(generalReadyDeclaration = true)
        val players = Wind.entries.mapIndexed { index, wind ->
            FakeMahjongPlayerFactory.create(initialSeat = wind, hand = if (index == 0) hand else Hand(), discardPile = TaiwanDiscardPile())
        }
        val self = players.first().id
        val table = FakeTableStateFactory.create(players = players, dealerPlayerId = self, config = config)
        return TaiwanReadyDeclarationAiHandler.createCandidates(
            action = TaiwanGameAction.DeclareReady,
            context = AiDecisionContext(
                snapshot = table.toTaiwanSnapshotForTests(self),
                selfId = self,
                phase = AiDecisionPhase.OwnTurn,
                legalActions = listOf(TAIWAN_DECLARE_READY_ACTION),
                discardableTileIds = discardableTileIds,
            ),
            module = TaiwanRuleModule(TaiwanRuleModuleIds.TAIWAN, config),
        )
    }

    private companion object {
        /** 沒有成面子的五筒。 */
        val FLOATING_DOT = Tile.Numeric(Tile.Suit.Dot, 5)
    }
}
