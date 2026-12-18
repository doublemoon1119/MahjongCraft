package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.game

import com.doublemoon1119.mahjongcraft.platform.minecraft.api.tile.v0.TileFaceRange
import com.doublemoon1119.mahjongcraft.platform.minecraft.decision.PlayerDecisionActionDto
import com.doublemoon1119.mahjongcraft.platform.minecraft.decision.PlayerDecisionActionTileSelectionDto
import com.doublemoon1119.mahjongcraft.platform.minecraft.decision.PlayerDecisionPromptDto
import com.doublemoon1119.mahjongcraft.platform.minecraft.decision.RuleDecisionPromptDto
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.action.RiichiGameAction
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiRuleModuleIds
import net.minecraft.network.chat.contents.TranslatableContents
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** 驗證由權威 prompt 組出的操作卡清單。 */
class DecisionEntryTest {
    /** 以內建登記解析文字與順序的測試解析器。 */
    private val texts = testDecisionTextResolver()

    /** 動作卡依固定顯示順序排列。 */
    @Test
    fun `orders the action cards by their display priority`() {
        val entries = decisionEntriesFrom(
            texts = texts,
            prompt = promptOf("mahjongcraft:tsumo", "mahjongcraft:kan_open", "mahjongcraft:ron", "mahjongcraft:chi", "mahjongcraft:pon"),
        )

        assertEquals(
            expected = listOf("chi", "pon", "kan", "ron", "tsumo").map { "mahjongcraft.riichi.action.$it" },
            actual = entries.map { translationKeyOf(it) },
        )
    }

    /** 跳過不佔卡片位置。 */
    @Test
    fun `leaves the pass action out of the cards`() {
        val entries = decisionEntriesFrom(texts, promptOf("mahjongcraft:pass", "mahjongcraft:ron"))

        assertEquals(1, entries.size)
        assertEquals("mahjongcraft.riichi.action.ron", translationKeyOf(entries.single()))
    }

    /** 不需選牌的動作點擊後直接送出該候選。 */
    @Test
    fun `submits an action that needs no tile selection`() {
        val entries = decisionEntriesFrom(texts, promptOf("mahjongcraft:ron"))

        val intent = assertIs<DecisionEntryIntent.SubmitAction>(entries.single().intent)
        assertEquals("token-mahjongcraft:ron", intent.token)
    }

    /** 需要選牌的動作點擊後進入實體牌選取模式。 */
    @Test
    fun `starts a tile selection for an action that needs one`() {
        val prompt = PlayerDecisionPromptDto(
            matchId = null,
            decisionKey = DECISION_KEY,
            actions = listOf(
                element = PlayerDecisionActionDto(
                    token = "token-riichi",
                    actionId = RiichiGameAction.Riichi.id,
                    tileSelection = PlayerDecisionActionTileSelectionDto(listOf("tile-a"), minCount = 1, maxCount = 1, discardAnalyses = emptyList()),
                    referenceTileAssetKey = null,
                    previewTileAssetKeys = emptyList(),
                    claimedTileIndex = null,
                ),
            ),
            ruleModuleId = null,
            triggerTileAssetKey = null,
            triggerPlayerId = null,
            triggerPlayerName = null,
            triggerPlayerRelation = null,
            triggerActionId = null,
            ruleDecision = null,
            discardAnalyses = emptyList(),
            undiscardableTileIds = emptyList(),
        )

        val intent = assertIs<DecisionEntryIntent.BeginActionTileSelection>(decisionEntriesFrom(texts, prompt).single().intent)
        assertEquals("token-riichi", intent.action.token)
    }

    /** 規則有提供說明的動作卡帶著說明，基本動作沒有。 */
    @Test
    fun `carries the rule description of an action`() {
        val prompt = PlayerDecisionPromptDto(
            matchId = null,
            decisionKey = DECISION_KEY,
            ruleModuleId = RiichiRuleModuleIds.RIICHI,
            actions = listOf(
                PlayerDecisionActionDto(token = "token-chi", actionId = "mahjongcraft:chi", referenceTileAssetKey = null, previewTileAssetKeys = emptyList(), claimedTileIndex = null, tileSelection = null),
                PlayerDecisionActionDto(token = "token-riichi", actionId = RiichiGameAction.Riichi.id, referenceTileAssetKey = null, previewTileAssetKeys = emptyList(), claimedTileIndex = null, tileSelection = null),
            ),
            triggerTileAssetKey = null,
            triggerPlayerId = null,
            triggerPlayerName = null,
            triggerPlayerRelation = null,
            triggerActionId = null,
            ruleDecision = null,
            discardAnalyses = emptyList(),
            undiscardableTileIds = emptyList(),
        )

        val (chi, riichi) = decisionEntriesFrom(texts, prompt)

        assertNull(chi.description)
        assertEquals("mahjongcraft.riichi.action.riichi.description", (riichi.description?.contents as? TranslatableContents)?.key)
    }

    /** 動作卡沿用該候選的預覽牌與鳴牌指標索引。 */
    @Test
    fun `carries the preview tiles and the claimed index of its action`() {
        val prompt = PlayerDecisionPromptDto(
            matchId = null,
            decisionKey = DECISION_KEY,
            actions = listOf(
                element = PlayerDecisionActionDto(
                    token = "token-chi",
                    actionId = "mahjongcraft:chi",
                    previewTileAssetKeys = listOf("a", "b", "c"),
                    claimedTileIndex = 1,
                    referenceTileAssetKey = null,
                    tileSelection = null,
                ),
            ),
            ruleModuleId = null,
            triggerTileAssetKey = null,
            triggerPlayerId = null,
            triggerPlayerName = null,
            triggerPlayerRelation = null,
            triggerActionId = null,
            ruleDecision = null,
            discardAnalyses = emptyList(),
            undiscardableTileIds = emptyList(),
        )

        val entry = decisionEntriesFrom(texts, prompt).single()
        assertEquals(listOf("a", "b", "c"), entry.previewTileAssetKeys)
        assertEquals(1, entry.claimedTileIndex)
        assertEquals(DecisionCard(previewTileCount = 3, hasClaimedTileMarker = true), entry.layoutCard())
    }

    /** 沒有鳴牌指標的卡片不為指標保留高度。 */
    @Test
    fun `marks no claimed tile without an index`() {
        val entry = decisionEntriesFrom(texts, promptOf("mahjongcraft:ron")).single()

        assertNull(entry.claimedTileIndex)
        assertEquals(DecisionCard(previewTileCount = 0, hasClaimedTileMarker = false), entry.layoutCard())
    }

    /** 只需確認的規則選擇展開成一張確認卡。 */
    @Test
    fun `builds one card for a rule decision confirmation`() {
        val entries = decisionEntriesFrom(texts, ruleDecisionPrompt(RuleDecisionPromptDto.Confirmation(STEP_ID)))

        assertEquals(DecisionEntryIntent.ConfirmRuleDecision, entries.single().intent)
        assertEquals("mahjongcraft.hud.action.confirm", translationKeyOf(entries.single()))
    }

    /** 單選的規則選擇每個選項各一張卡，並保留原順序。選項附帶的牌顯示在那個選項的卡上，代表跳過的選項不佔卡片。 */
    @Test
    fun `builds one card per rule decision option`() {
        val entries = decisionEntriesFrom(
            texts = texts,
            prompt = ruleDecisionPrompt(
                ruleDecision = RuleDecisionPromptDto.SingleChoice(
                    stepId = STEP_ID,
                    optionIds = listOf("mahjongcraft:accept", "mahjongcraft:other", "mahjongcraft:decline"),
                    previewTileAssetKeysByOptionId = mapOf("mahjongcraft:accept" to listOf("asset-a", "asset-b")),
                    passOptionId = "mahjongcraft:decline",
                ),
            ),
        )

        assertEquals(
            expected = listOf("mahjongcraft:accept", "mahjongcraft:other"),
            actual = entries.map { assertIs<DecisionEntryIntent.ChooseRuleDecisionOption>(it.intent).optionId },
        )
        assertEquals(listOf(listOf("asset-a", "asset-b"), emptyList()), entries.map { it.previewTileAssetKeys })
    }

    /** 選項登記了牌面範圍時，卡片改畫牌面範圍、佔三格，不畫規則展示的牌。 */
    @Test
    fun `a registered option tile range replaces the rule previews`() {
        val range = TileFaceRange(firstAssetKey = "m1", lastAssetKey = "m9")
        val ranged = testDecisionTextResolver(
            ruleDecisionOptions = mapOf("mahjongcraft:accept" to "mahjongcraft.test.accept"),
            optionTileRanges = mapOf("mahjongcraft:accept" to range),
        )

        val entries = decisionEntriesFrom(
            texts = ranged,
            prompt = ruleDecisionPrompt(
                ruleDecision = RuleDecisionPromptDto.SingleChoice(
                    stepId = STEP_ID,
                    optionIds = listOf("mahjongcraft:accept", "mahjongcraft:other"),
                    previewTileAssetKeysByOptionId = mapOf("mahjongcraft:accept" to listOf("asset-a"), "mahjongcraft:other" to listOf("asset-b")),
                    passOptionId = null,
                ),
            ),
        )

        assertEquals(expected = listOf(range, null), actual = entries.map { it.previewTileRange })
        assertEquals(expected = listOf(emptyList(), listOf("asset-b")), actual = entries.map { it.previewTileAssetKeys })
        assertEquals(expected = listOf(3, 1), actual = entries.map { it.layoutCard().previewTileCount })
    }

    /** 選牌的規則選擇展開成一張帶候選牌預覽的卡。 */
    @Test
    fun `builds one card carrying the eligible tiles of a rule decision selection`() {
        val entries = decisionEntriesFrom(
            texts = texts,
            prompt = ruleDecisionPrompt(
                ruleDecision = RuleDecisionPromptDto.TileSelection(
                    stepId = STEP_ID,
                    eligibleTileIds = listOf("tile-a", "tile-b"),
                    eligibleTileAssetKeys = listOf("asset-a", "asset-b"),
                    minCount = 1,
                    maxCount = 2,
                    groupByTileId = emptyMap(),
                ),
            ),
        )

        val entry = entries.single()
        assertEquals(DecisionEntryIntent.BeginRuleDecisionTileSelection, entry.intent)
        assertEquals(listOf("asset-a", "asset-b"), entry.previewTileAssetKeys)
    }

    /** 規則為選擇步驟登記名稱時，面板以這個名稱說明這一步；沒有登記時不顯示。 */
    @Test
    fun `a registered rule decision step has a name`() {
        val named = testDecisionTextResolver(ruleDecisionOptions = mapOf(STEP_ID to "mahjongcraft.test.step"))

        assertEquals("mahjongcraft.test.step", (named.ruleDecisionStepName(STEP_ID)?.contents as? TranslatableContents)?.key)
        assertNull(texts.ruleDecisionStepName(STEP_ID))
    }

    /** 規則為步驟登記說明時，這一步的每張卡都以說明作為提示框；沒有登記時沒有提示框。 */
    @Test
    fun `rule decision cards carry the registered step description`() {
        val described = testDecisionTextResolver(
            ruleDecisionOptions = mapOf(STEP_ID to "mahjongcraft.test.step"),
            stepDescriptions = mapOf(STEP_ID to "mahjongcraft.test.step.description"),
        )
        val prompts = listOf(
            RuleDecisionPromptDto.Confirmation(STEP_ID),
            RuleDecisionPromptDto.SingleChoice(stepId = STEP_ID, optionIds = listOf("mahjongcraft:accept", "mahjongcraft:other"), previewTileAssetKeysByOptionId = emptyMap(), passOptionId = null),
            RuleDecisionPromptDto.TileSelection(
                stepId = STEP_ID,
                eligibleTileIds = listOf("tile-a"),
                eligibleTileAssetKeys = listOf("asset-a"),
                minCount = 1,
                maxCount = 1,
                groupByTileId = emptyMap(),
            ),
        ).map(::ruleDecisionPrompt)

        prompts.forEach { prompt ->
            val entries = decisionEntriesFrom(described, prompt)
            assertTrue(entries.isNotEmpty())
            entries.forEach { entry -> assertEquals("mahjongcraft.test.step.description", (entry.description?.contents as? TranslatableContents)?.key) }
            decisionEntriesFrom(texts, prompt).forEach { entry -> assertNull(entry.description) }
        }
    }

    /** 動作卡排在規則選擇卡之前。 */
    @Test
    fun `puts the action cards before the rule decision card`() {
        val prompt = promptOf("mahjongcraft:ron").copy(ruleDecision = RuleDecisionPromptDto.Confirmation(STEP_ID))

        val entries = decisionEntriesFrom(texts, prompt)

        assertIs<DecisionEntryIntent.SubmitAction>(entries.first().intent)
        assertEquals(DecisionEntryIntent.ConfirmRuleDecision, entries.last().intent)
    }

    /** 沒有動作也沒有規則選擇時沒有任何卡片。 */
    @Test
    fun `builds no card for an empty prompt`() {
        assertEquals(emptyList(), decisionEntriesFrom(texts, PlayerDecisionPromptDto(matchId = null, decisionKey = DECISION_KEY, ruleModuleId = null, actions = emptyList(), triggerTileAssetKey = null, triggerPlayerId = null, triggerPlayerName = null, triggerPlayerRelation = null, triggerActionId = null, ruleDecision = null, discardAnalyses = emptyList(), undiscardableTileIds = emptyList())))
    }

    /** 未知的動作 ID 排在內建動作之後並維持原始相對順序。 */
    @Test
    fun `keeps unknown actions last in their original order`() {
        val entries = decisionEntriesFrom(texts, promptOf("example:first", "example:second", "mahjongcraft:ron"))

        assertEquals(
            expected = listOf("mahjongcraft.riichi.action.ron", "example:first", "example:second"),
            actual = entries.map { translationKeyOf(it) },
        )
    }

    /**
     * 取出卡片標題的翻譯 key。未知 ID 保留原始字串。
     *
     * @param entry 要讀取標題的卡片。
     * @return 翻譯鍵或未知動作的原始標籤。
     */
    private fun translationKeyOf(entry: DecisionEntry): String = (entry.label.contents as? TranslatableContents)?.key ?: entry.label.string

    /**
     * 建立只含指定動作的 prompt。
     *
     * @param actionIds 要放入 prompt 的動作 ID。
     * @return 使用測試決策鍵與指定動作的 prompt。
     */
    private fun promptOf(vararg actionIds: String) = PlayerDecisionPromptDto(
        matchId = null,
        decisionKey = DECISION_KEY,
        ruleModuleId = RiichiRuleModuleIds.RIICHI,
        actions = actionIds.map { PlayerDecisionActionDto(token = "token-$it", actionId = it, referenceTileAssetKey = null, previewTileAssetKeys = emptyList(), claimedTileIndex = null, tileSelection = null) },
        triggerTileAssetKey = null,
        triggerPlayerId = null,
        triggerPlayerName = null,
        triggerPlayerRelation = null,
        triggerActionId = null,
        ruleDecision = null,
        discardAnalyses = emptyList(),
        undiscardableTileIds = emptyList(),
    )

    /**
     * 建立只含規則選擇的 prompt。
     *
     * @param ruleDecision 規則選擇提示。
     * @return 使用測試決策鍵的 prompt。
     */
    private fun ruleDecisionPrompt(ruleDecision: RuleDecisionPromptDto) = PlayerDecisionPromptDto(
        matchId = null,
        decisionKey = DECISION_KEY,
        ruleModuleId = RiichiRuleModuleIds.RIICHI,
        ruleDecision = ruleDecision,
        actions = emptyList(),
        triggerTileAssetKey = null,
        triggerPlayerId = null,
        triggerPlayerName = null,
        triggerPlayerRelation = null,
        triggerActionId = null,
        discardAnalyses = emptyList(),
        undiscardableTileIds = emptyList(),
    )

    /** 測試共用識別值。 */
    private companion object {
        /** 測試用決策鍵。 */
        const val DECISION_KEY = "decision-1"

        /** 測試用規則選擇步驟 ID。 */
        const val STEP_ID = "mahjongcraft:test_step"
    }
}
