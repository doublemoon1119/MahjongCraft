package com.doublemoon1119.mahjongcraft.platform.minecraft.settlement

import com.doublemoon1119.mahjongcraft.flow.common.error.platform.ExtensionFailurePolicy
import com.doublemoon1119.mahjongcraft.flow.common.game.model.WinSettlementDetailEntry
import com.doublemoon1119.mahjongcraft.flow.common.game.model.WinSettlementQuantity
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.settlement.v0.BuiltInWinSettlementFieldIds
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.settlement.v0.EntryEmphasis
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.settlement.v0.ExtensionPresentationField
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.settlement.v0.PresentationLayout
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.settlement.v0.PresentationTile
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.settlement.v0.PresentationValue
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.settlement.v0.StandardWinSettlementLayout
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.settlement.v0.WinSettlementPresentationFieldSnapshot
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.settlement.v0.WinSettlementPresentationTemplate
import com.doublemoon1119.mahjongcraft.platform.minecraft.extension.failure.ExtensionCallFailureReporter
import com.doublemoon1119.mahjongcraft.rules.riichi.platform.minecraft.RiichiWinSettlementTemplates
import com.doublemoon1119.mahjongcraft.rules.taiwan.flow.TaiwanWinSettlementIds
import com.doublemoon1119.mahjongcraft.rules.taiwan.logic.config.TaiwanRuleModuleIds
import com.doublemoon1119.mahjongcraft.rules.taiwan.logic.tai.TaiwanTaiType
import com.doublemoon1119.mahjongcraft.rules.taiwan.platform.minecraft.TaiwanWinSettlementDetailTexts
import com.doublemoon1119.mahjongcraft.rules.taiwan.platform.minecraft.TaiwanWinSettlementTemplates
import com.doublemoon1119.mahjongcraft.rules.taiwan.platform.minecraft.text.TaiwanTranslationKeys
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue
/** 驗證內建規則共用的結算版面骨架。 */
class StandardWinSettlementLayoutTest {
    /** 已登記所有內建模板與欄位的 registry。 */
    private val registry = WinSettlementPresentationTemplateRegistryImpl(ExtensionFailurePolicy.Default, ExtensionCallFailureReporter.NONE).apply { registerBundledWinSettlementTemplates() }

    /** 文字一律量成固定寬度，只關心牌列的高度。 */
    private val solver = PresentationLayoutSolver(
        templateRegistry = registry,
        textMeasurer = object : PresentationTextMeasurer {
            override fun measure(text: PresentationValue.TextValue): Float = 10f

            override fun measurePlain(text: String): Float = 10f
        },
    )

    /** 沒有手牌時規則專屬列往上補到手牌的位置，不留手牌列與間距。 */
    @Test
    fun `rule row moves up when the hand is not shown`() {
        val tileRows = tileRows(TaiwanWinSettlementTemplates.TEMPLATE)
        val flowers = ExtensionPresentationField(TaiwanWinSettlementTemplates.FLOWERS, PresentationValue.TileListValue(listOf("flower_spring")))

        val withHand = solver.measure(tileRows, snapshot(tileGroups = listOf(listOf(PresentationTile.Face("m1"))), extensionFields = listOf(flowers)))
        val flowersOnly = solver.measure(tileRows, snapshot(tileGroups = emptyList(), extensionFields = listOf(flowers)))
        val nothing = solver.measure(tileRows, snapshot(tileGroups = emptyList(), extensionFields = emptyList()))

        assertEquals(15f + 12f + 11f, withHand.height)
        assertEquals(11f, flowersOnly.height)
        assertEquals(PresentationNodeSize.ZERO.height, nothing.height)
    }

    /** 清單接在規則專屬列下面，沒有手牌時一起往上補，中間不留空白。 */
    @Test
    fun `entries follow the rule row without a gap`() {
        val tileRows = tileRows(TaiwanWinSettlementTemplates.TEMPLATE)
        val flowers = ExtensionPresentationField(TaiwanWinSettlementTemplates.FLOWERS, PresentationValue.TileListValue(listOf("flower_spring")))
        val tai = ExtensionPresentationField(
            id = TaiwanWinSettlementTemplates.TAI,
            value = PresentationValue.EntryListValue(listOf(PresentationValue.EntryListValue.Entry(translationKey = "test.tai"))),
        )

        val flowersAndTai = solver.measure(tileRows, snapshot(tileGroups = emptyList(), extensionFields = listOf(flowers, tai)))

        assertEquals(11f + 13.5f + 11f, flowersAndTai.height)
    }

    /** 內建台種都有翻譯鍵，台數清單不會顯示原始 ID。 */
    @Test
    fun `taiwan tai entries use translated names`() {
        val entries = TaiwanWinSettlementDetailTexts.taiText.entries(
            entries = listOf(
                WinSettlementDetailEntry(TaiwanWinSettlementIds.tai(TaiwanTaiType.FullFlush), WinSettlementQuantity(TaiwanWinSettlementIds.TAI_UNIT, 8)),
                WinSettlementDetailEntry("mahjongcraft:taiwan/tai/test_unknown", null),
            ),
        ).entries

        assertEquals(listOf("mahjongcraft.taiwan.tai.full_flush", "mahjongcraft:taiwan/tai/test_unknown"), entries.map { it.translationKey })
    }

    /** 內建規則都由骨架組成：面板尺寸相同，手牌與規則專屬列放在同一個位置。 */
    @Test
    fun `built in templates share the skeleton`() {
        val templates = listOf(
            RiichiWinSettlementTemplates.RIICHI,
            TaiwanWinSettlementTemplates.TEMPLATE,
            BuiltInWinSettlementTemplates.GENERIC,
        )

        templates.forEach { template ->
            val root = assertIs<PresentationLayout.Box>(template.root)
            assertEquals(StandardWinSettlementLayout.WIDTH, root.width)
            assertEquals(StandardWinSettlementLayout.HEIGHT, root.height)
            assertIs<PresentationLayout.Column>(tileRows(template))
        }
        assertEquals(registry.findTemplateForRule(TaiwanRuleModuleIds.TAIWAN)?.key, TaiwanWinSettlementTemplates.TEMPLATE_KEY)
    }

    /** 台麻標題使用共用的胡牌動作文字，由各規則的動作用詞決定，不寫死在版面裡。 */
    @Test
    fun `taiwan title uses the win action wording`() {
        val titleRow = assertIs<PresentationLayout.Row>((TaiwanWinSettlementTemplates.TEMPLATE.root as PresentationLayout.Box).children.first().child)

        assertEquals(BuiltInWinSettlementFieldIds.OUTCOME_TITLE, assertIs<PresentationLayout.Text>(titleRow.children.first()).fieldId)
        assertEquals(
            expected = PresentationValue.TextValue("test.win_action"),
            actual = registry.findFieldProvider(BuiltInWinSettlementFieldIds.OUTCOME_TITLE)?.provide(snapshot(emptyList(), emptyList())),
        )
        assertEquals(
            expected = PresentationValue.TextValue(TaiwanTranslationKeys.SETTLEMENT_FLOWERS),
            actual = registry.findFieldProvider(TaiwanWinSettlementTemplates.FLOWERS_LABEL)?.provide(snapshot(emptyList(), emptyList())),
        )
        assertTrue(TaiwanWinSettlementTemplates.TEMPLATE.toString().contains("RepeatEntries"))
    }

    /** 同一次結算有多位贏家時標題後面接著順序與總數，只有一位時不顯示。 */
    @Test
    fun `the title shows the winner position only with several winners`() {
        val titleRow = assertIs<PresentationLayout.Row>((BuiltInWinSettlementTemplates.GENERIC.root as PresentationLayout.Box).children.first().child)
        val provider = registry.findFieldProvider(BuiltInWinSettlementFieldIds.WINNER_POSITION)

        assertEquals(BuiltInWinSettlementFieldIds.WINNER_POSITION, assertIs<PresentationLayout.IfPresent>(titleRow.children.last()).fieldId)
        assertEquals(null, provider?.provide(snapshot(emptyList(), emptyList())))
        assertEquals(
            expected = PresentationValue.TextValue("(%s/%s)", listOf("2", "4")),
            actual = provider?.provide(snapshot(emptyList(), emptyList()).copy(winnerPosition = 2, winnerCount = 4)),
        )
    }

    /** 和牌者與放銃者之間是畫出來的箭頭，不靠字型的箭頭字元，只在有放銃者時出現。 */
    @Test
    fun `the relationship arrow is drawn between the players`() {
        val relationship = assertIs<PresentationLayout.Row>((BuiltInWinSettlementTemplates.GENERIC.root as PresentationLayout.Box).children[1].child)
        val responsible = assertIs<PresentationLayout.IfPresent>(relationship.children.last())

        assertEquals(BuiltInWinSettlementFieldIds.RESPONSIBLE_PLAYER_IDENTITY, responsible.fieldId)
        assertIs<PresentationLayout.Arrow>(assertIs<PresentationLayout.Row>(responsible.child).children.first())
    }

    /** 台麻台種清單只有八台以上的台種使用強調樣式。 */
    @Test
    fun `taiwan tai entries highlight eight tai or more`() {
        val entries = TaiwanWinSettlementDetailTexts.taiText.entries(
            entries = listOf(
                WinSettlementDetailEntry("mahjongcraft:taiwan/tai/eight_flowers", WinSettlementQuantity(TaiwanWinSettlementIds.TAI_UNIT, 8)),
                WinSettlementDetailEntry("mahjongcraft:taiwan/tai/test_small", WinSettlementQuantity(TaiwanWinSettlementIds.TAI_UNIT, 7)),
                WinSettlementDetailEntry("mahjongcraft:taiwan/tai/test_unknown", null),
            ),
        ).entries

        assertEquals(listOf(EntryEmphasis.HIGHLIGHTED, EntryEmphasis.NORMAL, EntryEmphasis.NORMAL), entries.map { it.emphasis })
    }

    /** 連莊條目名稱帶連莊次數。只適用部分付款者時改用對應樣式，即使台數達到強調門檻也一樣。 */
    @Test
    fun `dealer streak entry carries its count and conditional style`() {
        val entry = TaiwanWinSettlementDetailTexts.taiText.entries(
            entries = listOf(
                element = WinSettlementDetailEntry(
                    id = TaiwanWinSettlementIds.DEALER_STREAK_ENTRY,
                    quantity = WinSettlementQuantity(TaiwanWinSettlementIds.TAI_UNIT, 9),
                    nameQuantity = WinSettlementQuantity(TaiwanWinSettlementIds.DEALER_STREAK_UNIT, 4),
                    appliesToSomePayersOnly = true,
                ),
            ),
        ).entries.single()

        assertEquals("mahjongcraft.taiwan.tai.dealer_streak", entry.translationKey)
        assertEquals("4", entry.translationArgument)
        assertEquals("9", entry.trailingTranslationArgument)
        assertEquals(EntryEmphasis.CONDITIONAL, entry.emphasis)
        assertEquals(
            expected = PresentationValue.TextValue(TaiwanTranslationKeys.SETTLEMENT_DEALER_TAI_TOTAL, listOf("12")),
            actual = TaiwanWinSettlementDetailTexts.dealerTaiTotalText.quantities(listOf(WinSettlementQuantity(TaiwanWinSettlementIds.TAI_UNIT, 12))),
        )
    }

    /**
     * 取出骨架中的手牌與規則專屬列。
     *
     * @param template 由骨架組成的模板。
     * @return 手牌列與規則專屬列所在的直行。
     */
    private fun tileRows(template: WinSettlementPresentationTemplate): PresentationLayout = (template.root as PresentationLayout.Box).children
        .single { it.child is PresentationLayout.Column }
        .child

    /**
     * 組成只有牌列內容有意義的快照。
     *
     * @param tileGroups 手牌與副露。
     * @param extensionFields 規則提供的欄位。
     * @return 測試快照。
     */
    private fun snapshot(
        tileGroups: List<List<PresentationTile>>,
        extensionFields: List<ExtensionPresentationField>,
    ) = WinSettlementPresentationFieldSnapshot(
        outcomeId = "mahjongcraft:tsumo",
        isTsumo = true,
        winActionLabelKey = "test.win_action",
        winnerId = "winner",
        winnerDisplayName = "Winner",
        winnerIsAi = false,
        responsiblePlayerId = null,
        responsiblePlayerDisplayName = null,
        responsiblePlayerIsAi = false,
        totalScore = 1_000,
        tileAssetKeys = emptyList(),
        tileGroups = tileGroups,
        winningTileAssetKey = null,
        extensionFields = extensionFields,
    )
}
