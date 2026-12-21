package com.doublemoon1119.mahjongcraft.platform.minecraft.settlement

import com.doublemoon1119.mahjongcraft.flow.common.error.platform.ExtensionFailurePolicy
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.settlement.v0.BuiltInWinSettlementFieldIds
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.settlement.v0.PresentationAnimationEffect
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.settlement.v0.PresentationFieldId
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.settlement.v0.PresentationLayout
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.settlement.v0.PresentationTimeline
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.settlement.v0.PresentationTimelineAnchor
import com.doublemoon1119.mahjongcraft.platform.minecraft.extension.failure.ExtensionCallFailureReporter
import com.doublemoon1119.mahjongcraft.rules.riichi.flow.RiichiWinSettlementIds
import com.doublemoon1119.mahjongcraft.rules.riichi.platform.minecraft.RiichiWinSettlementTemplates
import kotlin.test.Test
import kotlin.test.assertEquals
/** 驗證逐條揭示之後的時間完全由版面決定，且內建模板與改寫前的節奏相同。 */
class WinSettlementRevealTimelineTest {
    /** 測試用的揭示後摘要欄位。 */
    private val summaryId = PresentationFieldId("mahjongcraft:test_summary")

    /** 日麻翻數符數欄位。 */
    private val hanFuId = PresentationFieldId(RiichiWinSettlementIds.HAN_FU_FIELD)

    /** 日麻役滿總數欄位。 */
    private val yakumanTotalId = PresentationFieldId(RiichiWinSettlementIds.YAKUMAN_TOTAL_FIELD)

    /**
     * 建立帶淡入效果與指定時間軸的動畫節點。
     *
     * @param child 動畫內容。
     * @param anchor 動畫開始時間的錨點。
     * @param offsetTicks 相對錨點的延遲 tick 數。
     * @param durationTicks 動畫持續 tick 數。
     * @return 對應的動畫版面節點。
     */
    private fun animated(
        child: PresentationLayout,
        anchor: PresentationTimelineAnchor,
        offsetTicks: Int = 0,
        durationTicks: Int = 6,
    ) = PresentationLayout.Animated(
        child = child,
        timeline = PresentationTimeline(anchor = anchor, offsetTicks = offsetTicks, durationTicks = durationTicks),
        effects = listOf(PresentationAnimationEffect.Fade()),
    )

    /**
     * 從內建模板註冊表取得模板根版面。
     *
     * @param key 模板識別碼。
     * @return 該模板的根版面。模板不存在時失敗。
     */
    private fun builtInLayout(key: String): PresentationLayout {
        val registry = WinSettlementPresentationTemplateRegistryImpl(ExtensionFailurePolicy.Default, ExtensionCallFailureReporter.NONE).apply { registerBundledWinSettlementTemplates() }
        return requireNotNull(registry.findTemplate(key)).root
    }

    /** 分數錨在逐條揭示之後時，取它的延遲。 */
    @Test
    fun `the score delay is read from the score node`() {
        val layout = PresentationLayout.Column(
            children = listOf(
                animated(PresentationLayout.Text(summaryId), PresentationTimelineAnchor.AFTER_ENTRIES),
                animated(
                    child = PresentationLayout.Text(BuiltInWinSettlementFieldIds.TOTAL_SCORE),
                    anchor = PresentationTimelineAnchor.AFTER_ENTRIES,
                    offsetTicks = 12,
                    durationTicks = 18,
                ),
            ),
        )

        assertEquals(12, WinSettlementRevealTimeline.scoreRevealDelayTicks(layout))
    }

    /** 分數沒有錨在逐條揭示之後時，逐條揭示一結束就出現。 */
    @Test
    fun `a score not placed after the entries has no delay`() {
        val layout = PresentationLayout.Column(
            children = listOf(
                PresentationLayout.Text(BuiltInWinSettlementFieldIds.TOTAL_SCORE),
                animated(PresentationLayout.Text(summaryId), PresentationTimelineAnchor.AFTER_ENTRIES, offsetTicks = 4),
            ),
        )

        assertEquals(0, WinSettlementRevealTimeline.scoreRevealDelayTicks(layout))
    }

    /** 分數以外、排在逐條揭示之後的每一行都列出，由早到晚。這位贏家沒有的那一行不列入。 */
    @Test
    fun `lines after the entries are listed only when present`() {
        val otherId = PresentationFieldId("mahjongcraft:test_other")
        val layout = PresentationLayout.Column(
            children = listOf(
                PresentationLayout.IfPresent(
                    fieldId = summaryId,
                    child = animated(PresentationLayout.Text(summaryId), PresentationTimelineAnchor.AFTER_ENTRIES, offsetTicks = 4),
                ),
                PresentationLayout.IfPresent(
                    fieldId = otherId,
                    child = animated(PresentationLayout.Text(otherId), PresentationTimelineAnchor.AFTER_ENTRIES, offsetTicks = 1),
                ),
                animated(
                    child = PresentationLayout.Text(BuiltInWinSettlementFieldIds.TOTAL_SCORE),
                    anchor = PresentationTimelineAnchor.AFTER_ENTRIES,
                    offsetTicks = 8,
                ),
            ),
        )

        assertEquals(listOf(1, 4), WinSettlementRevealTimeline.lineRevealDelaysTicks(layout, setOf(summaryId, otherId)))
        assertEquals(listOf(4), WinSettlementRevealTimeline.lineRevealDelaysTicks(layout, setOf(summaryId)))
        assertEquals(emptyList(), WinSettlementRevealTimeline.lineRevealDelaysTicks(layout, emptySet()))
    }

    /**
     * 日麻模板：分數在逐條揭示結束後 8 tick 出現，翻符或役滿那一行在逐條揭示一結束時出現。
     *
     * 與原本「認到翻符或役滿欄位就多留 8 tick、多響一聲」的節奏完全相同。
     */
    @Test
    fun `the riichi template keeps its existing rhythm`() {
        val layout = builtInLayout(RiichiWinSettlementTemplates.RIICHI_KEY)

        assertEquals(8, WinSettlementRevealTimeline.scoreRevealDelayTicks(layout))
        assertEquals(listOf(0), WinSettlementRevealTimeline.lineRevealDelaysTicks(layout, setOf(hanFuId)))
        assertEquals(listOf(0), WinSettlementRevealTimeline.lineRevealDelaysTicks(layout, setOf(yakumanTotalId)))
    }

    /** 通用模板沿用共用骨架的分數節奏。沒有資料的摘要不會多出一行。 */
    @Test
    fun `the generic template follows the shared score rhythm`() {
        val layout = builtInLayout(BuiltInWinSettlementTemplateKeys.GENERIC)

        assertEquals(8, WinSettlementRevealTimeline.scoreRevealDelayTicks(layout))
        assertEquals(emptyList(), WinSettlementRevealTimeline.lineRevealDelaysTicks(layout, emptySet()))
    }
}
