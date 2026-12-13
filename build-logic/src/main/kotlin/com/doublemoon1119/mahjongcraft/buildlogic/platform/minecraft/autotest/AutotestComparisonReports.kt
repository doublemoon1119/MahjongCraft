package com.doublemoon1119.mahjongcraft.buildlogic.platform.minecraft.autotest

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import java.io.File

/**
 * 在總報告的根資料夾中找出比對兩邊各輪的報告資料夾。
 *
 * - 根資料夾可以直接放報告資料夾，也可以多一層分組資料夾，名稱為 `<模式>-<目標目錄的識別碼>`。分組內的總報告必須屬於那個目標，
 *   而且只能用在宣告那個模式的一邊。
 * - 同一個識別碼出現兩份總報告、無法讀取的總報告，以及其他名稱的資料夾都是問題。
 * - 每一輪恰好一份完整而且通過的總報告。[singleTargetRuns] 時總報告恰好一個項目；否則可以列出好幾個目標（一次執行好幾個目標）。
 *   每個項目都是比對目標之一、名稱以 [kind] 結尾的報告。
 *
 * @property targets 每邊都必須各有一份報告的目標，例如 `minecraft_v1.21.1_fabric`。
 * @property catalog 目標目錄：識別碼對報告中的名稱。
 * @property kind 報告的種類，項目名稱的結尾，例如 `server`、`client`。
 * @property singleTargetRuns 每一輪是否只能測一個目標。
 */
internal class AutotestComparisonReports(
    private val targets: List<String>,
    private val catalog: Map<String, String>,
    private val kind: String,
    private val singleTargetRuns: Boolean = true,
) {
    /**
     * 一份總報告。
     *
     * @property folder 報告資料夾。
     * @property summary 總報告的內容。
     * @property group 所在的分組；直接放在根資料夾時為 null。
     */
    class Candidate(val folder: File, val summary: JsonObject, val group: Group?)

    /**
     * 一個分組資料夾。
     *
     * @property name 資料夾名稱。
     * @property mode 模式。
     * @property target 目標在報告中的名稱。
     */
    class Group(val name: String, val mode: String, val target: String)

    /**
     * 一個目標在一邊的報告資料夾。
     *
     * @property target 目標。
     * @property folder 總報告中這個目標的報告資料夾。
     * @property runId 所屬的那一輪。
     */
    class Located(val target: String, val folder: File, val runId: String)

    /**
     * 根資料夾中的每一份總報告：直接放的報告資料夾，以及分組資料夾內的報告資料夾。無法讀取的總報告、其他名稱的資料夾，以及同一個
     * 識別碼的兩份總報告（不論是否為這次比對的一輪）都記為問題。
     *
     * @param summaryRoot 總報告的根資料夾。
     * @param scope 記錄問題的範圍。
     * @return 讀得到的總報告，依資料夾名稱排序。
     */
    fun candidates(summaryRoot: File, scope: AutotestComparisonScope): List<Candidate> {
        val found = mutableListOf<Candidate>()
        val read = { folder: File, group: Group? ->
            val file = folder.resolve("summary.json")
            val summary = readJsonObject(file)
            if (summary == null) scope.at(file).fail("The summary cannot be read") else found += Candidate(folder, summary, group)
        }
        for (child in summaryRoot.listFiles().orEmpty().filter(File::isDirectory).sortedBy { it.name }) {
            if (AutotestSummary.isReportFolder(child.name)) {
                read(child, null)
                continue
            }
            val group = AutotestComparison.MODES.firstNotNullOfOrNull { mode ->
                catalog[child.name.removePrefix("$mode-")]?.takeIf { child.name.startsWith("$mode-") }?.let { Group(child.name, mode, it) }
            }
            if (group == null) {
                scope.at(child).fail("The folder is neither a report folder nor a group named <mode>-<catalog target>")
                continue
            }
            for (folder in child.listFiles().orEmpty().filter(File::isDirectory).sortedBy { it.name }) {
                if (AutotestSummary.isReportFolder(folder.name)) read(folder, group) else scope.at(folder).fail("The folder in group ${group.name} is not a report folder")
            }
        }
        found.groupBy { it.summary.stringField("runId") }.filter { (runId, copies) -> runId != null && copies.size > 1 }.forEach { (runId, copies) ->
            scope.fail("Run $runId has ${copies.size} summaries: ${copies.map { it.folder.relativeTo(summaryRoot).invariantSeparatorsPath }}")
        }
        return found
    }

    /**
     * 找出一邊各目標的報告資料夾：每一輪恰好一份通過的總報告，每個目標恰好一份報告。
     *
     * @param summaryRoot 總報告的根資料夾。
     * @param candidates 根資料夾中的每一份總報告。
     * @param side 這一邊。
     * @param findings 收集問題的清單。
     * @return 恰好一份報告的目標；其他目標有缺漏時仍列出，問題一次列齊。
     */
    fun locate(summaryRoot: File, candidates: List<Candidate>, side: AutotestComparisonSide, findings: MutableList<AutotestComparisonFinding>): List<Located> {
        val scope = AutotestComparisonScope(findings, side = side.name, target = null, source = summaryRoot.path)
        if (side.mode !in AutotestComparison.MODES) scope.fail("Unsupported mode ${side.mode}; expected one of ${AutotestComparison.MODES}")
        if (side.runIds.isEmpty()) scope.fail("No run id is given")
        val located = mutableListOf<Located>()
        for (runId in side.runIds) {
            val summaries = candidates.filter { it.summary.stringField("runId") == runId }
            if (summaries.size != 1) {
                scope.fail("Run $runId has ${summaries.size} summaries; expected exactly one", runId)
                continue
            }
            val candidate = summaries.single()
            val folder = candidate.folder
            val summary = candidate.summary
            val summaryScope = scope.at(folder.resolve("summary.json"))
            if (summary["complete"].booleanValue() != true || summary["passed"].booleanValue() != true) summaryScope.fail("The summary is not complete and passed", runId)
            val entries = (summary["entries"] as? JsonArray)?.map { it as? JsonObject }
            // 只測一個目標的一輪：一份總報告不能代替好幾個目標。
            if (entries.isNullOrEmpty() || entries.any { it == null } || (singleTargetRuns && entries.size != 1)) {
                val expected = if (singleTargetRuns) "exactly one readable entry" else "readable entries"
                summaryScope.fail("The summary has ${entries?.size} entries; expected $expected", runId)
                continue
            }
            for (entry in entries.filterNotNull()) {
                val label = entry.stringField("label")
                if (entry.stringField("status") != "passed") summaryScope.fail("The entry is ${entry.stringField("status")}", label)
                val target = label?.removeSuffix(" $kind")?.takeIf { label.endsWith(" $kind") && it in targets }
                if (target == null) {
                    summaryScope.fail("The entry is not a $kind report of a compared target", label)
                    continue
                }
                val group = candidate.group
                if (group != null && (group.mode != side.mode || group.target != target)) {
                    summaryScope.fail("The summary of $target is in the group ${group.name}, which holds ${group.mode} runs of ${group.target}; this side is ${side.mode}", label)
                    continue
                }
                located += Located(target, folder.resolve(AutotestSummary.folderName(checkNotNull(label))), runId)
            }
        }
        val byTarget = located.groupBy { it.target }
        for (target in targets) {
            val count = byTarget[target].orEmpty().size
            if (count != 1) scope.fail("Target $target has $count reports on this side; expected exactly one")
        }
        return byTarget.values.filter { it.size == 1 }.map { it.single() }
    }
}
