package com.doublemoon1119.mahjongcraft.buildlogic.platform.minecraft.autotest

import org.gradle.api.GradleException
import java.io.UncheckedIOException

/**
 * 比對任務解讀後的輸入：兩邊、比對範圍與指定的提交。輸入有問題時記在 [problems]，不拋出例外，結果檔一樣寫得出來。
 *
 * @property a A 邊；輸入無法解讀時，識別碼為空。
 * @property b B 邊；輸入無法解讀時，識別碼為空。
 * @property catalog 目標目錄的全部目標；無法讀取時為空。
 * @property declaredTargets 比對範圍內的目標（目錄的識別碼，依目錄順序）。
 * @property expectedTargets 比對範圍內的目標在報告中的名稱，依目錄順序；第一個是跨目標比對的基準。
 * @property scope 範圍：[AutotestComparison.SCOPE_ALL]、[AutotestComparison.SCOPE_PARTIAL] 或 [AutotestComparison.SCOPE_INVALID]。
 * @property revision 有效的指定提交；沒有指定或格式不對時為 null。
 * @property problems 輸入的問題。
 */
internal class AutotestComparisonInput(
    val a: AutotestComparisonSide,
    val b: AutotestComparisonSide,
    val catalog: List<AutotestServerTarget>,
    val declaredTargets: List<String>,
    val expectedTargets: List<String>,
    val scope: String,
    val revision: String?,
    val problems: List<String>,
) {
    companion object {
        /** 完整雜湊。 */
        val REVISION: Regex = Regex("[0-9a-f]{40}")

        /**
         * 解讀任務的輸入。
         *
         * @param runsA A 邊各輪的識別碼，以逗號分隔。
         * @param runsB B 邊各輪的識別碼，以逗號分隔。
         * @param modes 兩邊的模式，以逗號分隔。
         * @param targets 取得目標目錄中有自動測試的目標，依目錄順序。
         * @param declaredTargets 只比對這些目標（目錄的識別碼，以逗號分隔）；沒有時比對全部。
         * @param revision 兩邊都必須測的完整提交；沒有時只要求兩邊相同。
         * @param afterSides 解讀完兩邊之後、讀目標目錄之前執行，可以加入自己的問題，例如伺服器比對的情境定義檔問題；問題依這個順序列出。
         * @return 輸入。
         */
        fun parse(
            runsA: String?,
            runsB: String?,
            modes: String?,
            targets: () -> List<AutotestServerTarget>,
            declaredTargets: String?,
            revision: String?,
            afterSides: (MutableList<String>) -> Unit = {},
        ): AutotestComparisonInput {
            val problems = mutableListOf<String>()
            val modeList = split(modes, "mahjongcraftCompareModes", problems)
            if (modes != null && modeList.size != 2) problems += "mahjongcraftCompareModes must name two modes, for example normal,accelerated: $modes"
            val a = AutotestComparisonSide(name = "A", runIds = split(runsA, "mahjongcraftCompareA", problems), mode = modeList.getOrElse(0) { "" })
            val b = AutotestComparisonSide(name = "B", runIds = split(runsB, "mahjongcraftCompareB", problems), mode = modeList.getOrElse(1) { "" })
            afterSides(problems)
            val catalog = try {
                targets()
            } catch (invalid: GradleException) {
                emptyList<AutotestServerTarget>().also { problems += "The target catalog cannot be read: ${invalid.message}" }
            } catch (unreadable: UncheckedIOException) {
                emptyList<AutotestServerTarget>().also { problems += "The target catalog cannot be read: ${unreadable.message}" }
            }
            val ids = catalog.map { it.id }
            val declarationProblems = mutableListOf<String>()
            val declared = declaredTargets?.let { split(it, "mahjongcraftCompareTargets", declarationProblems) }
            if (declared != null) {
                if (declared.toSet().size != declared.size) declarationProblems += "mahjongcraftCompareTargets lists a target twice: $declaredTargets"
                val unknown = declared.filter { it !in ids }
                if (unknown.isNotEmpty()) declarationProblems += "mahjongcraftCompareTargets names targets that are not in the catalog: $unknown; expected some of $ids"
            }
            problems += declarationProblems
            // 範圍依目錄順序；第一個目標是跨目標比對的基準。
            val selected = if (declared == null) catalog else catalog.filter { it.id in declared }
            val scope = when {
                declarationProblems.isNotEmpty() -> AutotestComparison.SCOPE_INVALID
                selected.size == catalog.size -> AutotestComparison.SCOPE_ALL
                else -> AutotestComparison.SCOPE_PARTIAL
            }
            val pinned = revision?.takeIf(REVISION::matches)
            if (revision != null && pinned == null) problems += "mahjongcraftCompareRevision is not a full commit hash: $revision"
            return AutotestComparisonInput(
                a = a,
                b = b,
                catalog = catalog,
                declaredTargets = selected.map { it.id },
                expectedTargets = selected.map { it.name },
                scope = scope,
                revision = pinned,
                problems = problems,
            )
        }

        /**
         * 以逗號分隔的值。
         *
         * @param value 屬性值。
         * @param property 屬性名稱，寫進問題說明。
         * @param problems 收集問題的清單。
         * @return 各值；沒有設定或有空的值時為空，並記下問題。
         */
        private fun split(value: String?, property: String, problems: MutableList<String>): List<String> {
            val parts = value?.split(',')?.map(String::trim) ?: return emptyList<String>().also { problems += "Set -P$property" }
            if (parts.any(String::isEmpty)) return emptyList<String>().also { problems += "$property has an empty value: $value" }
            return parts
        }
    }
}
