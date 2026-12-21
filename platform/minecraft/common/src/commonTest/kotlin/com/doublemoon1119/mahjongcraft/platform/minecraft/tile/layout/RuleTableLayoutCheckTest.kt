package com.doublemoon1119.mahjongcraft.platform.minecraft.tile.layout

import com.doublemoon1119.mahjongcraft.logic.registry.platform.MahjongModuleRegistryImpl
import com.doublemoon1119.mahjongcraft.rules.testing.registerBundledRuleModules
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.fail

/**
 * 每個內建規則用自己登記的桌面牌位配置，在每一種桌況下整桌的牌都放得下，檢查項目見 [TableLayoutCheck]。
 *
 * 間距不足的情況必須列在 [ACCEPTED_GAP_SHORTFALLS]。
 */
class RuleTableLayoutCheckTest {
    /** 內建規則最擠的桌況沒有重疊、出界或牌河放不下，間距不足的情況與允許清單一致。 */
    @Test
    fun `every bundled rule fits its most crowded table`() = runTest {
        val reports = withContext(Dispatchers.Default) {
            TableLayoutCheck.RULES.flatMap { rule -> TableLayoutCheck.seatings(rule).map { async { check(rule, it) } } }.awaitAll()
        }
        reports.forEach { it.printDroppedProps() }
        val gapShortfalls = reports.flatMap { it.gapShortfalls }.toSet()
        val lines = reports.flatMap { it.hardFailureLines() } +
            (gapShortfalls - ACCEPTED_GAP_SHORTFALLS).map { "New seat gap shortfall: $it" } +
            (ACCEPTED_GAP_SHORTFALLS - gapShortfalls).map { "Accepted seat gap shortfall no longer happens: $it" }
        if (lines.isNotEmpty()) fail(lines.joinToString(separator = "\n", prefix = "Layout check failed:\n"))
    }

    /** 用規則自己的配置檢查一種入座方式的每一種桌況。各種入座方式互不相干，可以同時檢查。 */
    private fun check(rule: TableLayoutCheck.RuleUnderTest, seating: TableLayoutCheck.Seating): TableLayoutCheckReport {
        val report = TableLayoutCheckReport()
        TableLayoutCheck.forEachCase(rule, TableLayoutCheck.PROFILES.profileFor(rule.module.id), worstOnly = false, seatings = listOf(seating)) { case, arranged ->
            report.record(group = "${case.rule} ${case.playerCount}p", case = case, arranged = arranged, gapKey = case.gapKey)
        }
        return report
    }

    /** 每個登記的規則模組都在 [TableLayoutCheck.RULES] 裡，新加入的規則不會漏掉布局檢查。 */
    @Test
    fun `every registered rule module is checked`() {
        val registry = MahjongModuleRegistryImpl().also(::registerBundledRuleModules)

        assertEquals(registry.getAllModuleIds(), TableLayoutCheck.RULES.map { it.module.id }.toSet())
    }

    private companion object {
        /** 已知座位之間隔不到 [MahjongTileTableLayout.handCornerGap] 的情況，見 [TableLayoutCheck.Case.gapKey]。 */
        val ACCEPTED_GAP_SHORTFALLS: Set<String> = sortedSetOf()
    }
}
