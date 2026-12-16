package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.scenario

import com.doublemoon1119.mahjongcraft.logic.base.GameAction
import com.doublemoon1119.mahjongcraft.logic.base.Tile
import com.doublemoon1119.mahjongcraft.logic.component.BuiltInComponentOwners
import com.doublemoon1119.mahjongcraft.logic.module.platform.MahjongModuleRegistryImpl
import com.doublemoon1119.mahjongcraft.logic.table.TableState
import com.doublemoon1119.mahjongcraft.platform.minecraft.server.game.debug.rule.DebugNotenDeclarationRiichiRuleConfig
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.action.RIICHI_GAME_ACTION
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.component.RiichiDeclarationKind
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiRuleConfig
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.declaration.riichiDeclaration
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.declaration.riichiDeclarationEffect
import com.doublemoon1119.mahjongcraft.rules.testing.registerBundledRuleModules
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/** 驗證一發驗收情境的桌況能讓呼叫者在立直後一巡內和牌。 */
class RiichiIppatsuDebugGameScenariosTest {
    /** 提供一發情境的登錄表。 */
    private val registry = DebugGameScenarioRegistry()

    /** 使用內建規則檢查情境結果的驗證器。 */
    private val scenarioValidator = DebugGameScenarioValidator(
        moduleRegistry = MahjongModuleRegistryImpl().apply {
            registerBundledRuleModules(this)
            freeze()
        },
    )

    /** 所有一發情境在各種赤寶牌張數下都通過權威驗證，呼叫者可以用剛摸到的西風宣告立直，且不是雙立直。 */
    @Test
    fun `every ippatsu scenario is valid and lets the invoking player declare riichi with the drawn tile`() {
        RiichiIppatsuDebugGameScenarios.all.forEach { scenario ->
            RED_DORA_COUNTS.forEach { redDoraCount ->
                val context = createRiichiScenarioContext(config = RiichiRuleConfig(redDoraCount = redDoraCount))
                val result = scenario.build(context)
                scenarioValidator.validate(context, result.asNewMatch())
                val state = result.game.tableState
                val drawnTile = assertNotNull(state.currentPlayer.hand.lastDrawn, scenario.id)

                assertEquals(context.invokingPlayerId, state.currentPlayer.id, scenario.id)
                assertEquals(Tile.Honor.West, drawnTile.tile, scenario.id)
                assertTrue(RIICHI_GAME_ACTION in state.currentOwnTurnActions(), scenario.id)
                val riichiState = assertNotNull(state.afterInvokerRiichi().seat(0).riichiDeclaration)
                assertTrue(riichiState.isIppatsu, scenario.id)
                assertEquals(RiichiDeclarationKind.RIICHI, riichiState.kind, "${scenario.id} should not be a double riichi")
                assertTrue(
                    actual = state.reservedWallTiles.none { it.tile == ONE_CHARACTER || it.tile == FOUR_CHARACTER },
                    message = "${scenario.id} should keep the waits out of the dead wall",
                )
            }
        }
    }

    /** 自摸一發：三家摸切的牌都不是和牌張，呼叫者立直後的下一次摸牌是四萬，可以自摸。 */
    @Test
    fun `tsumo scenario brings the wait on the first draw after riichi`() {
        val state = build("mahjongcraft:riichi/debug/ippatsu_tsumo").afterInvokerRiichi()

        assertEquals(listOf(Tile.Honor.North, Tile.Honor.White, NINE_CHARACTER, FOUR_CHARACTER), state.liveWallFront(4))
        (1..3).forEach { discarderOffset ->
            assertFalse(state.canRon(offset = 0, discarderOffset = discarderOffset, tile = state.liveWallTile(discarderOffset - 1).tile))
        }
        assertTrue(GameAction.Tsumo in state.ownTurnActions(offset = 0, drawnTile = state.liveWallTile(3)))
    }

    /** 開發用規則的自摸一發：桌況與自摸一發相同，規則換成可宣告不聽的開發用規則。 */
    @Test
    fun `noten declaration tsumo scenario matches the tsumo scenario under the debug rule`() {
        val variant = build("mahjongcraft:riichi/debug/ippatsu_tsumo_noten_declaration")
        val standard = build("mahjongcraft:riichi/debug/ippatsu_tsumo")

        assertIs<DebugNotenDeclarationRiichiRuleConfig>(variant.config)
        assertEquals(standard.players.map { player -> player.hand.tiles.map { it.tile } }, variant.players.map { player -> player.hand.tiles.map { it.tile } })
        val afterRiichi = variant.afterInvokerRiichi()
        assertEquals(standard.afterInvokerRiichi().liveWallFront(4), afterRiichi.liveWallFront(4))
        assertTrue(GameAction.Tsumo in afterRiichi.ownTurnActions(offset = 0, drawnTile = afterRiichi.liveWallTile(3)))
    }

    /** 榮和一發：下家摸到四萬立刻打出，呼叫者可以榮和。 */
    @Test
    fun `ron scenario lets the downstream player discard the wait right after riichi`() {
        val state = build("mahjongcraft:riichi/debug/ippatsu_ron").afterInvokerRiichi()

        assertEquals(listOf(FOUR_CHARACTER), state.liveWallFront(1))
        assertTrue(state.canRon(offset = 0, discarderOffset = 1, tile = FOUR_CHARACTER))
    }

    /**
     * 由 registry 建立指定一發情境的桌況。
     *
     * @param id 情境的完整識別碼。
     * @return 建立後的對局桌況。
     */
    private fun build(id: String): TableState = registry.get(id)!!
        .build(createRiichiScenarioContext())
        .game
        .tableState

    /**
     * 以目前玩家剛摸到的牌建立立直後桌況，保留目前玩家索引。
     *
     * @return 更新玩家與對局組件後的桌況。
     */
    private fun TableState.afterInvokerRiichi(): TableState {
        val invoker = currentPlayer
        val discardResult = assertNotNull(invoker.hand.discardById(assertNotNull(invoker.hand.lastDrawn).id))
        val effect = riichiDeclarationEffect(this, invoker, discardResult)
        val pileWithDiscard = invoker.discardPile.discardTile(discardResult.tile)
        val declared = invoker.copy(
            hand = discardResult.hand,
            discardPile = pileWithDiscard.replaceEntryComponents(pileWithDiscard.entries.lastIndex, effect.discardComponents),
            score = invoker.score - effect.cost,
            components = effect.playerComponents.applyTo(invoker.components, BuiltInComponentOwners.PLAYER),
        )
        return copy(
            players = players.map { if (it.id == invoker.id) declared else it },
            discardOrder = discardOrder + discardResult.tile.id,
            components = effect.tableComponents.applyTo(components, BuiltInComponentOwners.TABLE),
        )
    }

    /** 一發情境共用的規則選項與牌面。 */
    private companion object {
        /** 房間設定可選的赤寶牌張數。 */
        val RED_DORA_COUNTS: List<Int> = listOf(0, 3, 4)

        /** 一萬，需排除於王牌區的等待牌。 */
        val ONE_CHARACTER: Tile = Tile.Numeric(Tile.Suit.Character, 1)

        /** 四萬，情境中的和牌張。 */
        val FOUR_CHARACTER: Tile = Tile.Numeric(Tile.Suit.Character, 4)

        /** 九萬，中途摸切的牌面。 */
        val NINE_CHARACTER: Tile = Tile.Numeric(Tile.Suit.Character, 9)
    }
}
