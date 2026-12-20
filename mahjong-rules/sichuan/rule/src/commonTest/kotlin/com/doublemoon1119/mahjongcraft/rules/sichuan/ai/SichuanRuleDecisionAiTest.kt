package com.doublemoon1119.mahjongcraft.rules.sichuan.ai

import com.doublemoon1119.mahjongcraft.ai.api.extension.v0.RuleDecisionAiContext
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RuleDecisionInputSpec
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RuleDecisionSubmission
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RuleDecisionTiming
import com.doublemoon1119.mahjongcraft.logic.base.Hand
import com.doublemoon1119.mahjongcraft.logic.base.IdentifiedTile
import com.doublemoon1119.mahjongcraft.logic.base.Tile
import com.doublemoon1119.mahjongcraft.logic.base.Wind
import com.doublemoon1119.mahjongcraft.logic.table.toSnapshot
import com.doublemoon1119.mahjongcraft.rules.sichuan.flow.server.SichuanRuleDecisionResolver
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.SichuanRuleModule
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.SichuanTestTables
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.config.SichuanPublicIndicatorIds
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.config.SichuanRuleConfig
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.config.SichuanRuleModuleIds
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** 驗證四川麻將的 AI 換三張與定缺依拿掉後的手牌好壞選擇，而不只看張數。 */
class SichuanRuleDecisionAiTest {
    /** 本局規則模組。 */
    private val module = SichuanRuleModule(SichuanRuleModuleIds.SICHUAN, SichuanRuleConfig())

    /** 張數最少的一門是完整的順子時，改從散牌最多的一門換出，不拆順子。 */
    @Test
    fun `the exchange gives away loose tiles instead of breaking a run`() {
        val tiles = characters(1, 2, 3, 5, 6, 7) + suit(Tile.Suit.Bamboo, 4, 5, 6) + suit(Tile.Suit.Dot, 1, 4, 7, 9)

        val submission = assertIs<RuleDecisionSubmission.Tiles>(decide(tiles, SichuanRuleDecisionResolver.EXCHANGE_STEP, exchangeSpec(tiles)))

        val exchanged = tiles.filter { it.id in submission.tileIds }
        assertEquals(3, exchanged.size)
        assertTrue(exchanged.all { (it.tile as Tile.Numeric).suit == Tile.Suit.Dot }, "exchanged $exchanged")
    }

    /** 張數最少的一門是完整的順子時，改定缺散牌最多的一門。 */
    @Test
    fun `the void suit drops the suit that hurts least`() {
        val tiles = characters(1, 2, 3) + suit(Tile.Suit.Bamboo, 2, 3, 4, 5, 6, 7) + suit(Tile.Suit.Dot, 1, 4, 7, 9)
        val spec = RuleDecisionInputSpec.SingleChoice(optionIds = Tile.Suit.entries.map(SichuanPublicIndicatorIds::voidSuitOption))

        val submission = decide(tiles, SichuanRuleDecisionResolver.VOID_SUIT_STEP, spec)

        assertEquals(RuleDecisionSubmission.Choice(SichuanPublicIndicatorIds.voidSuitOption(Tile.Suit.Dot)), submission)
    }

    /** 其他選擇步驟交給 AI 的預設提交。 */
    @Test
    fun `other steps use the rule default`() {
        val tiles = characters(1, 2, 3)

        assertNull(decide(tiles, SichuanRuleDecisionResolver.AFTER_WIN_STEP, RuleDecisionInputSpec.Confirmation))
    }

    /**
     * 以南家拿著 [tiles] 時的選擇。
     *
     * @param tiles 南家的立牌。
     * @param stepId 選擇步驟。
     * @param spec 輸入規格。
     * @return AI 的提交。不處理時為 null。
     */
    private fun decide(tiles: List<IdentifiedTile>, stepId: String, spec: RuleDecisionInputSpec): RuleDecisionSubmission? {
        val table = SichuanTestTables.table(subject = SichuanTestTables.player(wind = Wind.SOUTH, hand = Hand(tiles = tiles)))
        val selfId = table.players[1].id
        val context = RuleDecisionAiContext(
            snapshot = table.toSnapshot(setOf(selfId)),
            selfId = selfId,
            timing = RuleDecisionTiming.ROUND_START,
            stepId = stepId,
            inputSpec = spec,
        )
        return SichuanRuleDecisionAi.decide(context, module)
    }

    /**
     * 換三張的輸入規格：同一門的三張。
     *
     * @param tiles 立牌。
     * @return 輸入規格。
     */
    private fun exchangeSpec(tiles: List<IdentifiedTile>): RuleDecisionInputSpec.TileSelection = RuleDecisionInputSpec.TileSelection(
        eligibleTileIds = tiles.mapTo(linkedSetOf()) { it.id },
        minCount = 3,
        maxCount = 3,
        groupByTileId = tiles.associate { it.id to (it.tile as Tile.Numeric).suit.name },
    )

    /**
     * 建立多張萬子。
     *
     * @param values 點數。
     * @return 牌張。
     */
    private fun characters(vararg values: Int): List<IdentifiedTile> = SichuanTestTables.characters(*values)

    /**
     * 建立同一門的多張牌。
     *
     * @param suit 花色。
     * @param values 點數。
     * @return 牌張。
     */
    private fun suit(suit: Tile.Suit, vararg values: Int): List<IdentifiedTile> = values.map { SichuanTestTables.tile(suit, it) }
}
