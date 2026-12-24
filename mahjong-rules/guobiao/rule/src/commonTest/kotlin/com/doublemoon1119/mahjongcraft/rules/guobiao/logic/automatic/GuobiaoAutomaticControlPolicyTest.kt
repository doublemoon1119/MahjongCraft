package com.doublemoon1119.mahjongcraft.rules.guobiao.logic.automatic

import com.doublemoon1119.mahjongcraft.logic.base.GameAction
import com.doublemoon1119.mahjongcraft.logic.base.IdentifiedTile
import com.doublemoon1119.mahjongcraft.logic.base.Wind
import com.doublemoon1119.mahjongcraft.logic.module.AutomaticControlContext
import com.doublemoon1119.mahjongcraft.logic.module.BuiltInAutomaticControlIds
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.GuobiaoRuleModule
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.GuobiaoTestTables.flower
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.GuobiaoTestTables.hand
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.GuobiaoTestTables.player
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.GuobiaoTestTables.table
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.GuobiaoTestTables.tile
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.action.GUOBIAO_REVEAL_FLOWER_ACTION
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.config.GuobiaoRuleConfig
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.config.GuobiaoRuleModuleIds
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.tile.GuobiaoTileTypes
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** 國標麻將的自動補花，以及自動打出摸到的牌遇到花牌時的處理。 */
class GuobiaoAutomaticControlPolicyTest {
    /** 只有玩家可以不補花時才提供自動補花。 */
    @Test
    fun `automatic flower replacement is offered only when flowers are optional`() {
        fun supports(config: GuobiaoRuleConfig) = GuobiaoAutomaticControlIds.AUTO_REPLACE_FLOWERS in GuobiaoRuleModule(GuobiaoRuleModuleIds.GUOBIAO, config).getSupportedAutomaticControlIds()

        assertTrue(supports(GuobiaoRuleConfig(optionalFlowerReplacement = true)))
        assertFalse(supports(GuobiaoRuleConfig()))
        assertFalse(supports(GuobiaoRuleConfig(useFlowerTiles = false, optionalFlowerReplacement = true)))
    }

    /** 開啟自動補花時，剛摸到的花與留在手上的花都立即補，優先於自動打牌。 */
    @Test
    fun `automatic replacement reveals drawn and kept flowers`() {
        listOf(SPRING, ORDINARY).forEach { drawn ->
            assertEquals(GUOBIAO_REVEAL_FLOWER_ACTION, immediateAction(drawn, GuobiaoAutomaticControlIds.AUTO_REPLACE_FLOWERS, BuiltInAutomaticControlIds.AUTO_TSUMOGIRI))
        }
    }

    /** 只開啟自動打牌時，摸到可以補的花要停下來問，牌牆沒有牌可以補時照常打出。留在手上的花則不影響打出剛摸到的牌。 */
    @Test
    fun `automatic discard stops only for a drawn flower`() {
        assertNull(immediateAction(SPRING, BuiltInAutomaticControlIds.AUTO_TSUMOGIRI))
        assertEquals(GameAction.Discard(ORDINARY.id), immediateAction(ORDINARY, BuiltInAutomaticControlIds.AUTO_TSUMOGIRI))
        assertEquals(GameAction.Discard(SPRING.id), immediateAction(SPRING, BuiltInAutomaticControlIds.AUTO_TSUMOGIRI, legalActions = emptyList()))
    }

    /** 沒有開啟自動操作時由玩家決定。 */
    @Test
    fun `nothing is automatic without a control`() {
        assertNull(immediateAction(SPRING))
        assertNull(immediateAction(ORDINARY))
    }

    /** 南家留著一張花、又摸到指定的牌時，自動操作立即採用的動作。 */
    private fun immediateAction(
        drawn: IdentifiedTile,
        vararg enabled: String,
        legalActions: List<GameAction> = listOf(GUOBIAO_REVEAL_FLOWER_ACTION, GameAction.Pass),
    ): GameAction? {
        val held = hand("123456789m123p", drawn = drawn).let { it.copy(tiles = it.tiles + KEPT) }
        val state = table(player(Wind.SOUTH, held), config = GuobiaoRuleConfig(optionalFlowerReplacement = true), current = Wind.SOUTH)
        return GuobiaoAutomaticControlPolicy.evaluate(
            context = AutomaticControlContext(
                tableState = state,
                player = state.currentPlayer,
                legalActions = legalActions,
                enabledControlIds = enabled.toSet(),
            ),
        ).immediateAction?.action
    }

    private companion object {
        /** 剛摸到的花牌。 */
        val SPRING = flower(GuobiaoTileTypes.SPRING)

        /** 先前留在手上的花牌。 */
        val KEPT = flower(GuobiaoTileTypes.PLUM)

        /** 剛摸到的一般牌。 */
        val ORDINARY = tile("9p")
    }
}
