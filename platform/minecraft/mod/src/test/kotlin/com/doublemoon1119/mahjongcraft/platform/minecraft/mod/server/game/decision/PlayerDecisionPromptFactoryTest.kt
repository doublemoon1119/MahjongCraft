package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.decision

import com.doublemoon1119.mahjongcraft.flow.common.game.model.PlayerDecisionIdentity
import com.doublemoon1119.mahjongcraft.flow.common.game.model.PlayerDecisionPhase
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RuleDecisionInputSpec
import com.doublemoon1119.mahjongcraft.logic.base.ExtensionGameAction
import com.doublemoon1119.mahjongcraft.logic.base.GameAction
import com.doublemoon1119.mahjongcraft.platform.minecraft.decision.RuleDecisionPromptDto
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotEquals
import kotlin.uuid.Uuid

/** 決策候選識別碼的穩定性測試。 */
class PlayerDecisionPromptFactoryTest {
    /** 固定測試對局。 */
    private val gameId = Uuid.random()

    /** 固定測試玩家。 */
    private val playerId = Uuid.random()

    /** 固定測試決策：自己回合。 */
    private val decision = PlayerDecisionIdentity(
        matchId = Uuid.random(),
        roundSerial = 3,
        openingGeneration = 0L,
        phase = PlayerDecisionPhase.OWN_TURN,
        occasionId = null,
        ownTurnRevision = 7L,
    )

    /** 規則限制可打出的牌時，其餘立牌依原順序列為不能打出，沒有限制時不列任何牌。 */
    @Test
    fun `lists the standing tiles the rule does not let the player discard`() {
        val tiles = List(4) { Uuid.random() }

        assertEquals(listOf(tiles[0], tiles[2]).map(Uuid::toString), undiscardableTileIds(tiles, setOf(tiles[1], tiles[3])))
        assertEquals(emptyList(), undiscardableTileIds(tiles, discardableTileIds = null))
    }

    /** 選項展示的牌依接收玩家看得到的牌面顯示，不限於自己的手牌。看不到的牌不顯示。 */
    @Test
    fun `choice previews show the tiles the player can see`() {
        val (shown, hidden) = List(2) { Uuid.random() }
        val choice = RuleDecisionInputSpec.SingleChoice(
            optionIds = listOf("mahjongcraft:accept", "mahjongcraft:decline"),
            previewTileIdsByOptionId = mapOf("mahjongcraft:accept" to listOf(shown, hidden)),
            passOptionId = "mahjongcraft:decline",
        )

        val prompt = assertIs<RuleDecisionPromptDto.SingleChoice>(
            value = choice.toPrompt(
                stepId = "mahjongcraft:test_step",
                handTileAssetKey = { null },
                visibleTileAssetKey = { tileId -> "asset".takeIf { tileId == shown } },
                tileDisplayOrder = compareBy(Uuid::toString),
            ),
        )

        assertEquals(mapOf("mahjongcraft:accept" to listOf("asset")), prompt.previewTileAssetKeysByOptionId)
        assertEquals("mahjongcraft:decline", prompt.passOptionId)
    }

    /** 選牌與選項展示的牌依給定的順序排列，例如規則的理牌順序，牌張與素材的順序一致。 */
    @Test
    fun `rule decision tiles follow the given display order`() {
        val (first, second, third) = List(3) { Uuid.random() }
        val displayOrder = compareBy { tileId: Uuid -> listOf(first, second, third).indexOf(tileId) }
        val assets = mapOf(first to "first", second to "second", third to "third")
        val selection = RuleDecisionInputSpec.TileSelection(eligibleTileIds = linkedSetOf(third, first, second), minCount = 1, maxCount = 1)
        val choice = RuleDecisionInputSpec.SingleChoice(
            optionIds = listOf("mahjongcraft:option"),
            previewTileIdsByOptionId = mapOf("mahjongcraft:option" to listOf(second, third, first)),
        )

        val selectionPrompt = assertIs<RuleDecisionPromptDto.TileSelection>(
            value = selection.toPrompt(
                stepId = "mahjongcraft:test_step",
                handTileAssetKey = assets::get,
                visibleTileAssetKey = { null },
                tileDisplayOrder = displayOrder,
            ),
        )
        val choicePrompt = assertIs<RuleDecisionPromptDto.SingleChoice>(
            value = choice.toPrompt(
                stepId = "mahjongcraft:test_step",
                handTileAssetKey = { null },
                visibleTileAssetKey = assets::get,
                tileDisplayOrder = displayOrder,
            ),
        )

        assertEquals(listOf(first, second, third).map(Uuid::toString), selectionPrompt.eligibleTileIds)
        assertEquals(listOf("first", "second", "third"), selectionPrompt.eligibleTileAssetKeys)
        assertEquals(mapOf("mahjongcraft:option" to listOf("first", "second", "third")), choicePrompt.previewTileAssetKeysByOptionId)
    }

    /** 同一張摸牌但合法動作集合改變時，必須產生新的決策識別碼。 */
    @Test
    fun `changed own turn candidates produce a new key`() {
        val before = listOf(candidate(GameAction.Tsumo)).decisionIdentity()
        val after = listOf(candidate(GameAction.Tsumo), candidate(GameAction.Extension(TestExtensionAction))).decisionIdentity()

        assertNotEquals(before, after)
        assertNotEquals(
            illegal = buildKey(before),
            actual = buildKey(after),
        )
    }

    /** 同一種規則擴充動作換成用到別的牌時（例如可以換的牌變了），必須產生新的決策識別碼。 */
    @Test
    fun `an extension action involving other tiles produces a new key`() {
        val before = listOf(candidate(GameAction.Extension(InvolvingAction(listOf(Uuid.random()))))).decisionIdentity()
        val after = listOf(candidate(GameAction.Extension(InvolvingAction(listOf(Uuid.random()))))).decisionIdentity()

        assertNotEquals(before, after)
    }

    /** 候選順序改變但候選內容相同時，識別片段維持不變。 */
    @Test
    fun `equivalent candidates have the same identity regardless of order`() {
        val tsumo = candidate(GameAction.Tsumo)
        val declaration = candidate(GameAction.Extension(TestExtensionAction))

        assertEquals(
            expected = listOf(tsumo, declaration).decisionIdentity(),
            actual = listOf(declaration, tsumo).decisionIdentity(),
        )
    }

    /** 動作相同但可提交的 token 改變時，舊提示不可繼續沿用。 */
    @Test
    fun `changed submission token produces a new decision key`() {
        val original = candidate(GameAction.Tsumo)
        val replacement = original.copy(token = "replacement-token")
        assertNotEquals(buildKey(listOf(original).decisionIdentity()), buildKey(listOf(replacement).decisionIdentity()))
    }

    /** 決策的任一部分（場次、局序、開局世代、種類、回應機會、自己回合的修訂）不同時，決策識別碼不同。 */
    @Test
    fun `every part of the decision is in the key`() {
        val variants = listOf(
            decision.copy(matchId = Uuid.random()),
            decision.copy(roundSerial = decision.roundSerial + 1),
            decision.copy(openingGeneration = decision.openingGeneration + 1),
            decision.copy(phase = PlayerDecisionPhase.DISCARD_REACTION),
            decision.copy(occasionId = Uuid.random()),
            decision.copy(ownTurnRevision = 8L),
        )
        val actionIdentity = listOf(candidate(GameAction.Tsumo)).decisionIdentity()

        variants.forEach { variant ->
            assertNotEquals(illegal = buildKey(actionIdentity), actual = buildKey(actionIdentity, variant), message = "variant: $variant")
        }
        assertEquals(buildKey(actionIdentity), buildKey(actionIdentity, decision.copy()))
    }

    /**
     * 建立沒有額外選牌限制的候選。
     *
     * @param action 測試動作。
     * @return 供識別碼計算使用的候選。
     */
    private fun candidate(action: GameAction) = GameActionCandidate(
        action = action,
        token = action.toString(),
        referenceTile = null,
        tileSelectionRequirement = null,
        discardAnalyses = emptyList(),
    )

    /**
     * 使用相同對局與玩家建立決策識別碼。
     *
     * @param actionIdentity 候選集合的識別字串。
     * @param decision 所屬的決策。
     * @return 決策識別碼。
     */
    private fun buildKey(actionIdentity: String, decision: PlayerDecisionIdentity = this.decision) = buildPlayerDecisionKey(
        gameId = gameId,
        playerId = playerId,
        decision = decision,
        ruleDecision = null,
        actionIdentity = actionIdentity,
    )

    /** 不改變摸牌的測試擴充動作。 */
    private data object TestExtensionAction : ExtensionGameAction {
        override val id: String = "mahjongcraft:test_declaration"
    }

    /**
     * 用到特定幾張牌的規則擴充動作。
     *
     * @property involvedTileIds 動作用到的牌。
     */
    private data class InvolvingAction(override val involvedTileIds: List<Uuid>) : ExtensionGameAction {
        override val id: String = "mahjongcraft:test_involving"
    }
}
