package com.doublemoon1119.mahjongcraft.buildlogic

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.longOrNull
import org.gradle.api.GradleException
import java.io.File
import java.io.IOException
import java.io.UncheckedIOException
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.Path

/**
 * 比對任務發現的一個問題。
 *
 * @property side 哪一邊，`A` 或 `B`；與單一邊無關時為 null。
 * @property target 哪個目標；與單一目標無關時為 null。
 * @property source 來源檔案或資料夾；沒有時為 null。
 * @property key 哪一筆紀錄，例如 `mahjongcraft:riichi 1`；與單一紀錄無關時為 null。
 * @property message 問題的說明。
 */
internal data class AutotestComparisonFinding(
    val side: String?,
    val target: String?,
    val source: String?,
    val key: String?,
    val message: String,
)

/**
 * 一次比對的結果。
 *
 * @property findings 發現的問題，依發現順序。
 * @property expectedTargets 應比對的目標。
 * @property comparedTargets 兩邊都通過驗證後逐項比對過的目標。
 */
internal data class AutotestComparisonResult(
    val findings: List<AutotestComparisonFinding>,
    val expectedTargets: List<String>,
    val comparedTargets: List<String>,
) {
    /** 沒有任何問題，而且應比對的目標都比對過。 */
    val passed: Boolean get() = findings.isEmpty() && expectedTargets.isNotEmpty() && comparedTargets == expectedTargets
}

/**
 * 一次比對的輸入與結果。
 *
 * @property result 結果。
 * @property a A 邊；輸入無法解讀時，識別碼為空。
 * @property b B 邊；輸入無法解讀時，識別碼為空。
 * @property declaredTargets 比對範圍內的目標（目錄的識別碼，依目錄順序）：有宣告時是宣告中屬於目錄的目標，沒有時是目錄的全部目標。
 * @property scope 範圍：[AutotestComparison.SCOPE_ALL]、[AutotestComparison.SCOPE_PARTIAL]（部分範圍的結果不能當合併關卡），
 *   或宣告本身有問題時的 [AutotestComparison.SCOPE_INVALID]。
 * @property revision 要求兩邊都測的提交；沒有時為 null。
 * @property scenario 比對依據的情境與版本，例如 `server-matches v1`；定義檔無法讀取時為 null。
 */
internal data class AutotestComparisonRun(
    val result: AutotestComparisonResult,
    val a: AutotestComparisonSide,
    val b: AutotestComparisonSide,
    val declaredTargets: List<String> = emptyList(),
    val scope: String = AutotestComparison.SCOPE_ALL,
    val revision: String? = null,
    val scenario: String? = null,
)

/**
 * 一邊的輸入。
 *
 * @property name 哪一邊，`A` 或 `B`。
 * @property runIds 這一邊的各輪識別碼；每一輪只測一個目標。
 * @property mode 這一邊預期的刻模式，`normal` 或 `accelerated`。
 */
internal data class AutotestComparisonSide(val name: String, val runIds: List<String>, val mode: String)

/**
 * 比對兩邊的伺服器自動測試報告。
 *
 * - 預期的內容來自建置設定，不來自報告：目標來自目標目錄，步驟、規則、座位數與每段應有的每場證據來自情境定義檔
 *   （[AutotestScenarioDefinition]）。少了報告或紀錄都算問題。
 * - 先各自驗證兩邊：總報告、目標、兩段報告與步驟、執行身分、重開紀錄、每場證據，以及這一邊的模式；任何一項不成立就記下問題。
 * - 兩邊都沒有問題時，才逐個目標比對終局與牌譜。
 * - 只讀檔案，不執行遊戲或 Git。
 * - 總報告的根資料夾可以直接放報告資料夾，也可以多一層分組資料夾，名稱為 `<模式>-<目標目錄的識別碼>`，例如
 *   `accelerated-minecraft-v1.21.1-fabric`（CI 下載每個目標每種模式的產物時使用）。分組內的總報告必須屬於那個目標，
 *   而且只能用在宣告那個模式的一邊。兩種排列都以識別碼查找；同一個識別碼出現兩份總報告、無法讀取的總報告，以及
 *   其他名稱的資料夾都是問題。
 *
 * @property definition 情境定義。
 * @property targets 每邊都必須各有一份報告的目標，例如 `minecraft_v1.21.1_fabric`。
 * @property revision 兩邊都必須測的完整提交；沒有時只要求兩邊相同。
 * @property catalog 目標目錄：識別碼對報告中的名稱，用來解讀分組資料夾的名稱。
 */
internal class AutotestComparison(
    private val definition: AutotestScenarioDefinition,
    private val targets: List<String>,
    private val revision: String? = null,
    private val catalog: Map<String, String> = emptyMap(),
) {
    /** 第一段應有的每場證據。 */
    private val startInventory = PhaseInventory.of(definition.inventory(AutotestScenarioDefinition.PHASE_START))

    /** 第二段應有的每場證據。 */
    private val resumeInventory = PhaseInventory.of(definition.inventory(AutotestScenarioDefinition.PHASE_RESUME))

    /** 各規則的座位數。 */
    private val seats = definition.seats

    /**
     * 一場的邏輯鍵。
     *
     * @property rule 完整規則識別碼。
     * @property ordinal 這張牌桌的第幾場，從 0 起算。
     */
    private data class Key(val rule: String, val ordinal: Int) {
        override fun toString(): String = "$rule $ordinal"
    }

    /**
     * 一段報告預期的每場證據。
     *
     * @property outcomes 終局的場次與步驟。
     * @property aiSegments AI 區段的（場次、區段）與步驟。
     * @property windows 各窗口的步驟與成員。
     * @property replays 牌譜的場次與步驟。
     * @property ends 終局應有的完成方式與原因。
     */
    private class PhaseInventory(
        val outcomes: Map<Key, String>,
        val aiSegments: Map<Pair<Key, String?>, String>,
        val windows: Map<String, Set<Key>>,
        val replays: Map<Key, String>,
        val ends: Map<Key, Pair<String, String?>>,
    ) {
        companion object {
            /**
             * 以 [Key] 標示場次的預期。
             *
             * @param inventory 定義推出的預期。
             * @return 預期。
             */
            fun of(inventory: AutotestScenarioDefinition.Inventory): PhaseInventory {
                val key = { match: Pair<String, Int> -> Key(match.first, match.second) }
                return PhaseInventory(
                    outcomes = inventory.outcomes.mapKeys { key(it.key) },
                    aiSegments = inventory.aiSegments.mapKeys { (match, _) -> key(match.first) to match.second },
                    windows = inventory.windows.mapValues { (_, members) -> members.map(key).toSet() },
                    replays = inventory.replays.mapKeys { key(it.key) },
                    ends = inventory.ends.mapKeys { key(it.key) },
                )
            }
        }
    }

    /**
     * 一場的終局。
     *
     * @property completion 完成方式。
     * @property reason 終局原因。
     * @property round 最後一局的局數。
     * @property scores 依座位順序的分數。
     */
    private data class Outcome(val completion: String, val reason: String, val round: Long, val scores: List<Long>)

    /**
     * 一場的牌譜指紋。
     *
     * @property normalization 整理格式的版本。
     * @property transactionCount 交易數。
     * @property sha256 指紋。
     */
    private data class Replay(val normalization: Long, val transactionCount: Long, val sha256: String)

    /**
     * 一個目標通過驗證的證據，供兩邊比對。
     *
     * @property revision 測試的提交。
     * @property outcomes 各場的終局。
     * @property replays 各場的牌譜。
     * @property replayFiles 各場牌譜檔的實際路徑，指紋不同時用來找第一個不同。
     * @property decisions 各場各區段的 AI 決策次數，鍵如 `mahjongcraft:riichi 1 after-restart`。
     */
    private class TargetEvidence(
        val revision: String,
        val outcomes: Map<Key, Outcome>,
        val replays: Map<Key, Replay>,
        val replayFiles: Map<Key, Path>,
        val decisions: Map<String, Long>,
    )

    /**
     * 一段報告通過驗證的每場證據。
     *
     * @property outcomes 各場的終局。
     * @property replays 各場的牌譜。
     * @property decisions 各場各區段的 AI 決策次數。
     */
    private class PhaseEvidence(val outcomes: Map<Key, Outcome>, val replays: Map<Key, Replay>, val decisions: Map<String, Long>)

    /**
     * 一場驗證過的牌譜檔。
     *
     * @property key 這一場。
     * @property path 實際路徑。
     * @property lastRound 最後一局的局號；內容沒有通過驗證時為 null。
     */
    private class ReplayFile(val key: Key, val path: Path, val lastRound: Long?)

    /**
     * 記下問題的範圍。
     *
     * @property findings 收集問題的清單。
     * @property side 哪一邊。
     * @property target 哪個目標。
     * @property source 來源。
     */
    private class Scope(val findings: MutableList<AutotestComparisonFinding>, val side: String?, val target: String?, val source: String?) {
        /** 記下問題前的數量，用來判斷某段驗證是否有新問題。 */
        val count: Int get() = findings.size

        /**
         * 記下一個問題。說明與紀錄都截短：報告中的值可能很大，不能整份留在問題清單裡。
         *
         * @param message 問題的說明。
         * @param key 哪一筆紀錄；沒有時為 null。
         */
        fun fail(message: String, key: Any? = null) {
            findings += AutotestComparisonFinding(
                side = side,
                target = target,
                source = source,
                key = key?.toString()?.let { AutotestReplayFile.bounded(it, FINDING_LIMIT) },
                message = AutotestReplayFile.bounded(message, FINDING_LIMIT),
            )
        }

        /**
         * 同一邊與目標、另一個來源的範圍。
         *
         * @param file 來源。
         * @return 新的範圍。
         */
        fun at(file: File): Scope = Scope(findings, side, target, file.path)
    }

    /**
     * 比對兩邊。
     *
     * @param summaryRoot 伺服器總報告的根資料夾，例如 `build/reports/autotest-server`。
     * @param a A 邊。
     * @param b B 邊。
     * @return 結果。
     */
    fun compare(summaryRoot: File, a: AutotestComparisonSide, b: AutotestComparisonSide): AutotestComparisonResult {
        val findings = mutableListOf<AutotestComparisonFinding>()
        val global = Scope(findings, side = null, target = null, source = summaryRoot.path)
        val all = a.runIds + b.runIds
        if (all.toSet().size != all.size) global.fail("A run id is listed twice or on both sides: $all")
        if (targets.isEmpty()) global.fail("No target is expected")
        val candidates = candidates(summaryRoot, global)
        // 同一個識別碼在根資料夾任何位置有兩份總報告都失敗，不論是否為這次比對的一輪。
        candidates.groupBy { it.summary.string("runId") }.filter { (runId, found) -> runId != null && found.size > 1 }.forEach { (runId, found) ->
            global.fail("Run $runId has ${found.size} summaries: ${found.map { it.folder.relativeTo(summaryRoot).invariantSeparatorsPath }}")
        }
        val sides = listOf(a, b).map { side -> side to validateSide(summaryRoot, candidates, side, findings) }
        val revisions = sides.flatMap { (_, targets) -> targets.values.map { it.revision } }.toSet()
        if (revisions.size > 1) global.fail("The reports test different revisions: $revisions")
        if (revision != null && revisions.any { it != revision }) global.fail("The reports test $revisions; expected the pinned revision $revision")
        if (findings.isNotEmpty()) return AutotestComparisonResult(findings, targets, emptyList())
        val (left, right) = sides.map { it.second }
        for (target in targets) {
            val scope = Scope(findings, side = null, target = target, source = null)
            val one = left.getValue(target)
            val other = right.getValue(target)
            for (key in one.outcomes.keys) {
                if (one.outcomes[key] != other.outcomes[key]) scope.fail("The outcomes differ: A ${one.outcomes[key]}, B ${other.outcomes[key]}", key)
            }
            for (key in one.replays.keys) {
                if (one.replays[key] != other.replays[key]) {
                    scope.fail("The replays differ: A ${one.replays[key]}, B ${other.replays[key]}; ${replayDifference(key, one, other)}", key)
                }
            }
            for (key in one.decisions.keys) {
                if (one.decisions[key] != other.decisions[key]) scope.fail("The AI decision counts differ: A ${one.decisions[key]}, B ${other.decisions[key]}", key)
            }
        }
        // 同一模式下各目標打出同樣的牌局：每一邊的其他目標都與第一個目標比對。
        for ((side, evidence) in sides) {
            val first = targets.first()
            for (target in targets.drop(1)) {
                val scope = Scope(findings, side = side.name, target = target, source = null)
                val one = evidence.getValue(first)
                val other = evidence.getValue(target)
                for (key in one.outcomes.keys) {
                    if (one.outcomes[key] != other.outcomes[key]) scope.fail("The outcome differs from $first: ${one.outcomes[key]} there, ${other.outcomes[key]} here", key)
                }
                for (key in one.replays.keys) {
                    if (one.replays[key] != other.replays[key]) {
                        scope.fail("The replay differs from $first; ${replayDifference(key, one, other)} (A is $first, B is $target)", key)
                    }
                }
                for (key in one.decisions.keys) {
                    if (one.decisions[key] != other.decisions[key]) {
                        scope.fail("The AI decision count differs from $first: ${one.decisions[key]} there, ${other.decisions[key]} here", key)
                    }
                }
            }
        }
        return AutotestComparisonResult(findings, targets, if (findings.isEmpty()) targets else emptyList())
    }

    /**
     * 兩邊同一場牌譜第一個不同的地方。兩份檔案都已驗證過；重新讀取時確認雜湊仍等於記錄，差異才來自比對過的內容。
     * 同時只載入這兩份。
     *
     * @param key 這一場。
     * @param one A 邊的證據。
     * @param other B 邊的證據。
     * @return 說明。
     */
    private fun replayDifference(key: Key, one: TargetEvidence, other: TargetEvidence): String {
        val seatCount = seats.getValue(key.rule)
        val a = AutotestReplayFile.read(one.replayFiles.getValue(key), key.rule, seatCount)
        val b = AutotestReplayFile.read(other.replayFiles.getValue(key), key.rule, seatCount)
        val validA = a.getOrElse { return "the A replay file can no longer be read: ${it.message}" }
        val validB = b.getOrElse { return "the B replay file can no longer be read: ${it.message}" }
        if (validA.sha256 != one.replays.getValue(key).sha256) return "the A replay file changed after it was validated"
        if (validB.sha256 != other.replays.getValue(key).sha256) return "the B replay file changed after it was validated"
        return AutotestReplayFile.firstDifference(validA.document, validB.document)?.let { "first difference at $it" } ?: "the replay files have the same content"
    }

    /**
     * 一份總報告。
     *
     * @property folder 報告資料夾。
     * @property summary 總報告的內容。
     * @property group 所在的分組；直接放在根資料夾時為 null。
     */
    private class Candidate(val folder: File, val summary: JsonObject, val group: Group?)

    /**
     * 一個分組資料夾。
     *
     * @property name 資料夾名稱。
     * @property mode 模式。
     * @property target 目標在報告中的名稱。
     */
    private class Group(val name: String, val mode: String, val target: String)

    /**
     * 根資料夾中的每一份總報告：直接放的報告資料夾，以及分組資料夾內的報告資料夾。無法讀取的總報告與其他名稱的資料夾記為問題。
     *
     * @param summaryRoot 伺服器總報告的根資料夾。
     * @param scope 記錄問題的範圍。
     * @return 讀得到的總報告，依資料夾名稱排序。
     */
    private fun candidates(summaryRoot: File, scope: Scope): List<Candidate> {
        val found = mutableListOf<Candidate>()
        val read = { folder: File, group: Group? ->
            val file = folder.resolve("summary.json")
            val summary = readJson(file)
            if (summary == null) scope.at(file).fail("The summary cannot be read") else found += Candidate(folder, summary, group)
        }
        for (child in summaryRoot.listFiles().orEmpty().filter(File::isDirectory).sortedBy { it.name }) {
            if (AutotestSummary.isReportFolder(child.name)) {
                read(child, null)
                continue
            }
            val group = MODES.firstNotNullOfOrNull { mode ->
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
        return found
    }

    /**
     * 驗證一邊：每一輪恰好一份通過的總報告，每個目標恰好一份報告，每份報告各自通過驗證。
     *
     * @param summaryRoot 伺服器總報告的根資料夾。
     * @param candidates 根資料夾中的每一份總報告。
     * @param side 這一邊。
     * @param findings 收集問題的清單。
     * @return 通過驗證的目標與證據；沒有通過或報告數不是恰好一份的目標不在其中。
     */
    private fun validateSide(
        summaryRoot: File,
        candidates: List<Candidate>,
        side: AutotestComparisonSide,
        findings: MutableList<AutotestComparisonFinding>,
    ): Map<String, TargetEvidence> {
        val scope = Scope(findings, side = side.name, target = null, source = summaryRoot.path)
        if (side.mode !in MODES) scope.fail("Unsupported mode ${side.mode}; expected one of $MODES")
        if (side.runIds.isEmpty()) scope.fail("No run id is given")
        // 目標、報告資料夾與所屬的那一輪。
        val located = mutableListOf<Triple<String, File, String>>()
        for (runId in side.runIds) {
            val summaries = candidates.filter { it.summary.string("runId") == runId }
            if (summaries.size != 1) {
                scope.fail("Run $runId has ${summaries.size} summaries; expected exactly one", runId)
                continue
            }
            val candidate = summaries.single()
            val folder = candidate.folder
            val summary = candidate.summary
            val summaryScope = scope.at(folder.resolve("summary.json"))
            if (summary["complete"].bool() != true || summary["passed"].bool() != true) summaryScope.fail("The summary is not complete and passed", runId)
            val entries = (summary["entries"] as? JsonArray)?.map { it as? JsonObject }
            // 每一輪只測一個目標：一份總報告不能代替好幾個目標。
            if (entries?.size != 1 || entries.any { it == null }) {
                summaryScope.fail("The summary has ${entries?.size} entries; expected exactly one readable entry", runId)
                continue
            }
            for (entry in entries.filterNotNull()) {
                val label = entry.string("label")
                if (entry.string("status") != "passed") summaryScope.fail("The entry is ${entry.string("status")}", label)
                val target = label?.removeSuffix(" server")?.takeIf { label.endsWith(" server") && it in targets }
                if (target == null) {
                    summaryScope.fail("The entry is not a server report of a compared target", label)
                    continue
                }
                val group = candidate.group
                if (group != null && (group.mode != side.mode || group.target != target)) {
                    summaryScope.fail("The summary of $target is in the group ${group.name}, which holds ${group.mode} runs of ${group.target}; this side is ${side.mode}", label)
                    continue
                }
                located += Triple(target, folder.resolve(AutotestSummary.folderName(checkNotNull(label))), runId)
            }
        }
        val byTarget = located.groupBy { it.first }
        for (target in targets) {
            val count = byTarget[target].orEmpty().size
            if (count != 1) scope.fail("Target $target has $count reports on this side; expected exactly one")
        }
        // 其他目標有缺漏時仍驗證恰好一份的目標，問題一次列齊。
        return byTarget.filterValues { it.size == 1 }.mapNotNull { (target, reports) ->
            val (_, folder, runId) = reports.single()
            validateTarget(Scope(findings, side.name, target, folder.path), folder, runId, side.mode)?.let { target to it }
        }.toMap()
    }

    /**
     * 驗證一個目標的兩段報告、重開紀錄與每場證據。
     *
     * @param scope 記下問題的範圍。
     * @param folder 總報告中這個目標的報告資料夾。
     * @param runId 這一輪的識別碼。
     * @param mode 這一邊預期的刻模式。
     * @return 通過驗證的證據；有問題時為 null。
     */
    private fun validateTarget(scope: Scope, folder: File, runId: String, mode: String): TargetEvidence? {
        val before = scope.count
        val target = checkNotNull(scope.target)
        val startFile = folder.resolve("start-report.json")
        val resumeFile = folder.resolve("report.json")
        val restartFile = folder.resolve("restart.json")
        val start = readJson(startFile) ?: return null.also { scope.at(startFile).fail("The start report is missing or unreadable") }
        val resume = readJson(resumeFile) ?: return null.also { scope.at(resumeFile).fail("The report is missing or unreadable") }
        val restart = readJson(restartFile) ?: return null.also { scope.at(restartFile).fail("The restart record is missing or unreadable") }
        checkSteps(scope.at(startFile), start, expectedStatus = "aborted", expectedSteps = definition.steps.start)
        checkSteps(scope.at(resumeFile), resume, expectedStatus = "passed", expectedSteps = definition.steps.start + definition.steps.resume)
        val restartScope = scope.at(restartFile)
        if (restart.long("schema") != SCHEMA) restartScope.fail("Unsupported restart record schema ${restart["schema"]}")
        if (restart.string("runId") != runId || restart.string("target") != target) restartScope.fail("The restart record belongs to ${restart["runId"]} ${restart["target"]}")
        val handoff = restart.string("handoffId")?.takeIf(String::isNotEmpty) ?: null.also { restartScope.fail("The restart record has no handoff id") }
        val revisions = listOf(
            checkIdentity(scope.at(startFile), start, runId, phase = "start", mode = mode, handoff = handoff),
            checkIdentity(scope.at(resumeFile), resume, runId, phase = "resume", mode = mode, handoff = handoff),
        )
        val revision = revisions.first()
        if (revisions.toSet().size != 1) scope.fail("The two phases test different revisions: $revisions")
        val matchIds = HashMap<Key, String>()
        val replayFiles = mutableListOf<ReplayFile>()
        val startRows = checkEvidence(scope.at(startFile), start, startInventory, mode, folder, matchIds, replayFiles)
        val resumeRows = checkEvidence(scope.at(resumeFile), resume, resumeInventory, mode, folder, matchIds, replayFiles)
        // 每場的牌譜各有一個檔案：兩場是同一個檔案（同名、連結或硬連結）時，少掉的那一份不會被發現。
        for ((index, first) in replayFiles.withIndex()) {
            for (second in replayFiles.drop(index + 1)) {
                if (runCatching { Files.isSameFile(first.path, second.path) }.getOrDefault(true)) {
                    scope.fail("The replays of ${first.key} and ${second.key} use the same file ${second.path}")
                }
            }
        }
        // 終局記錄的局號就是牌譜最後一局的局號。
        val outcomeRounds = listOfNotNull(startRows?.outcomes, resumeRows?.outcomes).flatMap { it.entries }.associate { it.key to it.value.round }
        for (file in replayFiles) {
            val round = outcomeRounds[file.key] ?: continue
            if (file.lastRound != null && round != file.lastRound) scope.fail("The outcome ends in round $round, but the replay's last round is ${file.lastRound}", file.key)
        }
        val restored = (restart["tables"] as? JsonArray)?.map { it as? JsonObject }
        val restoredIds = restored?.filterNotNull()?.mapNotNull { table -> table.string("rule")?.let { it to table.string("matchId") } }?.toMap()
        if (restored == null || restored.size != seats.size || restoredIds?.keys != seats.keys) {
            restartScope.fail("The restart record does not list one table for each rule: ${restoredIds?.keys}")
        } else {
            for ((rule, matchId) in restoredIds) {
                val key = Key(rule, 1)
                if (matchIds[key] != matchId) restartScope.fail("The restored match $matchId is not the match of the rows ${matchIds[key]}", key)
            }
        }
        val reverse = matchIds.entries.groupBy({ it.value }, { it.key }).filterValues { it.size > 1 }
        reverse.forEach { (matchId, keys) -> scope.fail("Match $matchId is used by several keys: $keys") }
        if (scope.count != before || revision == null || startRows == null || resumeRows == null) return null
        return TargetEvidence(
            revision = revision,
            outcomes = startRows.outcomes + resumeRows.outcomes,
            replays = startRows.replays + resumeRows.replays,
            decisions = startRows.decisions + resumeRows.decisions,
            replayFiles = replayFiles.associate { it.key to it.path },
        )
    }

    /**
     * 確認一段報告的整體結果，以及步驟恰好是預期的步驟、依序而且都通過；每個步驟都有檢查，每項檢查都有名稱而且通過。
     *
     * 沒有每場證據的步驟（例如重新載入後的指令檢查）只靠這些檢查證明，所以缺少或無法讀取檢查也算問題。
     *
     * @param scope 記下問題的範圍。
     * @param report 報告。
     * @param expectedStatus 預期的整體結果：第一段為等第二段接手的 `aborted`，最終報告為 `passed`。
     * @param expectedSteps 預期的步驟。
     */
    private fun checkSteps(scope: Scope, report: JsonObject, expectedStatus: String, expectedSteps: List<String>) {
        if (report.string("status") != expectedStatus) scope.fail("The report status is ${report["status"]}; expected $expectedStatus")
        val steps = (report["steps"] as? JsonArray)?.map { it as? JsonObject }
        if (steps == null || steps.any { it == null }) return scope.fail("The report has no readable steps")
        val ids = steps.map { checkNotNull(it).string("id") }
        if (ids != expectedSteps) scope.fail("The steps are $ids; expected $expectedSteps")
        for (step in steps.filterNotNull()) {
            val id = step.string("id")
            if (step.string("status") != "passed") scope.fail("The step is ${step.string("status")}", id)
            val checks = (step["checks"] as? JsonArray)?.map { it as? JsonObject }
            when {
                checks == null || checks.any { it == null } -> scope.fail("The step has no readable checks", id)
                checks.isEmpty() -> scope.fail("The step has no checks", id)
                else -> for (check in checks.filterNotNull()) {
                    if (check.string("name").isNullOrEmpty()) scope.fail("A check has no name: $check", id)
                    if (check["passed"].bool() != true) scope.fail("The check ${check["name"]} did not pass: ${check["passed"]}", id)
                }
            }
        }
    }

    /**
     * 確認一段報告頂層與執行身分屬於這一輪、這個目標與這一段，版本完整、工作樹乾淨，模式符合這一邊。
     *
     * @param scope 記下問題的範圍。
     * @param report 報告。
     * @param runId 這一輪的識別碼。
     * @param phase 這一段。
     * @param mode 這一邊預期的刻模式。
     * @param handoff 重開紀錄的交接識別碼；沒有時為 null。
     * @return 測試的提交；不完整時為 null。
     */
    private fun checkIdentity(scope: Scope, report: JsonObject, runId: String, phase: String, mode: String, handoff: String?): String? {
        val target = scope.target
        if (report.string("runId") != runId || report.string("target") != target) scope.fail("The report belongs to ${report["runId"]} ${report["target"]}")
        val identity = report["identity"] as? JsonObject ?: return null.also { scope.fail("The report has no identity") }
        if (identity.long("schema") != SCHEMA) scope.fail("Unsupported identity schema ${identity["schema"]}")
        if (identity.string("runId") != runId || identity.string("target") != target) scope.fail("The identity belongs to ${identity["runId"]} ${identity["target"]}")
        if (identity.string("scenario") != definition.scenario || identity.long("scenarioVersion") != definition.version.toLong()) {
            scope.fail("The report ran ${identity["scenario"]} version ${identity["scenarioVersion"]}, not ${definition.scenario} version ${definition.version}")
        }
        if (identity.string("phase") != phase) scope.fail("The identity phase is ${identity["phase"]}; expected $phase")
        if (identity.string("tickMode") != mode) scope.fail("The requested tick mode is ${identity["tickMode"]}; expected $mode")
        if (identity.string("worktree") != "clean") scope.fail("The worktree was ${identity["worktree"]}; expected clean")
        if (handoff != null && identity.string("handoffId") != handoff) scope.fail("The identity handoff ${identity["handoffId"]} is not the restart record's $handoff")
        return identity.string("revision")?.takeIf(REVISION::matches) ?: null.also { scope.fail("The revision ${identity["revision"]} is not a full commit hash") }
    }

    /**
     * 驗證一段報告的每場證據，並記下各場的識別碼。
     *
     * - 每種紀錄恰好是預期的場次與步驟，沒有重複或缺少；驗證必要欄位的型別與各計數的範圍。
     * - 窗口恰好是預期的步驟，識別碼在這一段內唯一，抵達紀錄的成員恰好是預期的場次；窗口與抵達符合這一邊的模式。
     * - AI 區段的三種異常都是零。
     * - 同一場在各種紀錄與兩段中的識別碼一致。
     *
     * @param scope 記下問題的範圍。
     * @param report 報告。
     * @param inventory 預期的每場證據。
     * @param mode 這一邊預期的刻模式。
     * @param folder 報告資料夾，牌譜檔在其中。
     * @param matchIds 這個目標各場的識別碼，兩段共用。
     * @param replayFiles 這個目標的牌譜檔，兩段共用。
     * @return 這一段的終局、牌譜與 AI 決策次數；證據無法讀取時為 null。
     */
    private fun checkEvidence(
        scope: Scope,
        report: JsonObject,
        inventory: PhaseInventory,
        mode: String,
        folder: File,
        matchIds: MutableMap<Key, String>,
        replayFiles: MutableList<ReplayFile>,
    ): PhaseEvidence? {
        val evidence = report["evidence"] as? JsonObject ?: return null.also { scope.fail("The report has no evidence") }
        if (evidence.long("schema") != SCHEMA) return null.also { scope.fail("Unsupported evidence schema ${evidence["schema"]}") }
        val sections = listOf("outcomes", "aiSegments", "windows", "arrivals", "replays").associateWith { name ->
            (evidence[name] as? JsonArray)?.map { it as? JsonObject }?.takeIf { rows -> rows.none { it == null } }?.filterNotNull()
        }
        sections.filterValues { it == null }.keys.forEach { scope.fail("The evidence has no readable $it") }
        if (sections.values.any { it == null }) return null
        val rows = sections.mapValues { checkNotNull(it.value) }
        val join = { key: Key, row: JsonObject ->
            val matchId = row.string("matchId")
            when {
                matchId == null || !UUID.matches(matchId) -> scope.fail("The match id ${row["matchId"]} is malformed", key)
                matchIds.putIfAbsent(key, matchId)?.let { it != matchId } == true -> scope.fail("The match id $matchId differs from ${matchIds[key]}", key)
            }
        }
        val outcomes = keyed(scope, "outcome", rows.getValue("outcomes")) { row, key -> row.string("step").also { join(key, row) } }
        checkKeys(scope, "outcome", outcomes.mapValues { it.value.second }, inventory.outcomes)
        val parsedOutcomes = outcomes.mapNotNull { (key, value) -> parseOutcome(scope, key, value.first)?.let { key to it } }.toMap()
        for ((key, end) in inventory.ends) {
            val outcome = parsedOutcomes[key] ?: continue
            val (completion, reason) = end
            if (outcome.completion != completion || (reason != null && outcome.reason != reason)) {
                scope.fail("The match ended ${outcome.completion} ${outcome.reason}; expected $completion ${reason ?: ""}".trimEnd(), key)
            }
        }
        val segments = rows.getValue("aiSegments").mapNotNull { row ->
            val key = key(scope, "AI segment", row) ?: return@mapNotNull null
            join(key, row)
            for (field in listOf("decided", "timedOut", "previousStillRunning", "strategyFailed")) {
                if (row.long(field)?.takeIf { it >= 0 } == null) scope.fail("The AI segment $field ${row[field]} is not a non-negative integer", key)
            }
            // 逐項要求為零，不相加：相加可能溢位成零。
            for (field in listOf("timedOut", "previousStillRunning", "strategyFailed")) {
                val count = row.long(field)
                if (count != null && count != 0L) scope.fail("The AI segment ${row.string("segment")} has $count $field decisions that fell back to a fixed command", key)
            }
            Triple(key to row.string("segment"), row.string("step"), row.long("decided"))
        }
        checkUnique(scope, "AI segment", segments.map { it.first })
        checkKeys(scope, "AI segment", segments.associate { it.first to it.second }, inventory.aiSegments)
        val decisions = segments.mapNotNull { (key, _, decided) -> decided?.takeIf { it >= 0 }?.let { "${key.first} ${key.second}" to it } }.toMap()
        checkWindows(scope, rows.getValue("windows"), rows.getValue("arrivals"), inventory, mode) { key, row -> join(key, row) }
        val replays = keyed(scope, "replay", rows.getValue("replays")) { row, key -> row.string("step").also { join(key, row) } }
        checkKeys(scope, "replay", replays.mapValues { it.value.second }, inventory.replays)
        val parsedReplays = replays.mapNotNull { (key, value) -> parseReplay(scope, key, value.first, folder, replayFiles)?.let { key to it } }.toMap()
        return PhaseEvidence(parsedOutcomes, parsedReplays, decisions)
    }

    /**
     * 驗證窗口與抵達紀錄。
     *
     * @param scope 記下問題的範圍。
     * @param windows 窗口紀錄。
     * @param arrivals 抵達紀錄。
     * @param inventory 預期的每場證據。
     * @param mode 這一邊預期的刻模式。
     * @param join 記下一場的識別碼。
     */
    private fun checkWindows(
        scope: Scope,
        windows: List<JsonObject>,
        arrivals: List<JsonObject>,
        inventory: PhaseInventory,
        mode: String,
        join: (Key, JsonObject) -> Unit,
    ) {
        val windowSteps = HashMap<String, String>()
        val windowSamples = HashMap<String, Long>()
        for (window in windows) {
            val id = window.string("windowId")?.takeIf(String::isNotEmpty)
            val step = window.string("step")
            if (id == null || step == null) {
                scope.fail("A window has no id or step: $window")
                continue
            }
            if (windowSteps.put(id, step) != null) scope.fail("The window id is used twice", id)
            window.long("loopSamples")?.let { windowSamples[id] = it }
            if (window.string("closeReason").isNullOrEmpty()) scope.fail("The window close reason ${window["closeReason"]} is missing", step)
            if (window.string("mode") != mode) scope.fail("The window mode is ${window["mode"]}; expected $mode", step)
            if (window.string("state") != "completed") scope.fail("The window state is ${window["state"]}; expected completed", step)
            val restore = if (mode == ACCELERATED) "sampled" else "none"
            if (window.string("restore") != restore) scope.fail("The window restore is ${window["restore"]}; expected $restore", step)
            if (window.long("loopSamples")?.takeIf { it > 0 } == null) scope.fail("The window loop samples ${window["loopSamples"]} are not positive", step)
        }
        val steps = windowSteps.values.toList()
        if (steps.sorted() != inventory.windows.keys.sorted()) scope.fail("The windows are at steps $steps; expected ${inventory.windows.keys}")
        val members = HashMap<String, MutableList<Key>>()
        for (arrival in arrivals) {
            val key = key(scope, "arrival", arrival) ?: continue
            join(key, arrival)
            val step = arrival.string("windowId")?.let(windowSteps::get)
            if (step == null) {
                scope.fail("The arrival belongs to no window of this phase: ${arrival["windowId"]}", key)
                continue
            }
            members.getOrPut(step) { mutableListOf() } += key
            val samples = arrival.long("samplesWhileOpen")
            val fast = arrival.long("fastArrivals")
            val loop = windowSamples[arrival.string("windowId")]
            if (arrival.string("closeReason").isNullOrEmpty()) scope.fail("The arrival close reason ${arrival["closeReason"]} is missing", key)
            if (samples == null || samples <= 0) scope.fail("The arrival samples ${arrival["samplesWhileOpen"]} are not positive", key)
            // 一場只在窗口開著的部分取樣中被觀察，快刻抵達又只算在它被觀察的取樣中。
            if (samples != null && loop != null && samples > loop) scope.fail("The arrival samples $samples exceed the $loop samples of its window", key)
            if (fast != null && samples != null && fast > samples) scope.fail("The fast arrivals $fast exceed the $samples samples of the match", key)
            when {
                fast == null || fast < 0 -> scope.fail("The fast arrivals ${arrival["fastArrivals"]} are not a non-negative integer", key)
                mode == ACCELERATED && fast == 0L -> scope.fail("No fast tick arrived for this match in the accelerated run", key)
                mode == NORMAL && fast != 0L -> scope.fail("$fast fast ticks arrived for this match in the normal run", key)
            }
        }
        for ((step, expected) in inventory.windows) {
            val actual = members[step].orEmpty()
            if (actual.size != actual.toSet().size || actual.toSet() != expected) scope.fail("The window members are $actual; expected $expected", step)
        }
    }

    /**
     * 讀出每列的邏輯鍵，記下重複的鍵。
     *
     * @param scope 記下問題的範圍。
     * @param kind 紀錄種類，寫進問題說明。
     * @param rows 紀錄。
     * @param step 讀出一列的步驟，並做其他記錄。
     * @return 每個鍵的列與步驟；重複的鍵已記為問題，保留最後一列。
     */
    private fun keyed(scope: Scope, kind: String, rows: List<JsonObject>, step: (JsonObject, Key) -> String?): Map<Key, Pair<JsonObject, String?>> {
        val keyed = rows.mapNotNull { row -> key(scope, kind, row)?.let { key -> key to (row to step(row, key)) } }
        checkUnique(scope, kind, keyed.map { it.first })
        return keyed.toMap()
    }

    /**
     * 讀出一列的邏輯鍵。
     *
     * @param scope 記下問題的範圍。
     * @param kind 紀錄種類。
     * @param row 紀錄。
     * @return 鍵；規則或序號不正確時為 null。
     */
    private fun key(scope: Scope, kind: String, row: JsonObject): Key? {
        val rule = row.string("rule")
        val ordinal = row.long("ordinal")
        if (rule == null || rule !in seats || ordinal == null || ordinal !in 0L until AutotestScenarioDefinition.MATCHES_PER_TABLE) return null.also { scope.fail("A $kind row has an unknown key: ${row["rule"]} ${row["ordinal"]}") }
        return Key(rule, ordinal.toInt())
    }

    /**
     * 記下重複的鍵。
     *
     * @param scope 記下問題的範圍。
     * @param kind 紀錄種類。
     * @param keys 各列的鍵。
     */
    private fun <K> checkUnique(scope: Scope, kind: String, keys: List<K>) {
        keys.groupingBy { it }.eachCount().filterValues { it > 1 }.keys.forEach { scope.fail("The $kind is recorded more than once", it) }
    }

    /**
     * 確認紀錄的鍵與步驟恰好是預期的。
     *
     * @param scope 記下問題的範圍。
     * @param kind 紀錄種類。
     * @param actual 各鍵記錄的步驟。
     * @param expected 各鍵預期的步驟。
     */
    private fun <K> checkKeys(scope: Scope, kind: String, actual: Map<K, String?>, expected: Map<K, String>) {
        (expected.keys - actual.keys).forEach { scope.fail("The $kind is missing", it) }
        (actual.keys - expected.keys).forEach { scope.fail("The $kind is not expected", it) }
        for ((key, step) in expected) {
            if (key in actual && actual[key] != step) scope.fail("The $kind is at step ${actual[key]}; expected $step", key)
        }
    }

    /**
     * 讀出一場的終局。
     *
     * @param scope 記下問題的範圍。
     * @param key 這一場。
     * @param row 紀錄。
     * @return 終局；格式不正確時為 null。
     */
    private fun parseOutcome(scope: Scope, key: Key, row: JsonObject): Outcome? {
        val completion = row.string("completion")?.takeIf { it == "COMPLETED" || it == "ABORTED" }
        val reason = row.string("reason")?.takeIf(REASON::matches)
        val round = row.long("round")?.takeIf { it >= 0 }
        val scores = (row["scores"] as? JsonArray)?.map { (it as? JsonPrimitive)?.takeIf { value -> !value.isString }?.longOrNull }
        val validScores = scores?.takeIf { values -> values.size == seats.getValue(key.rule) && values.none { it == null } }?.filterNotNull()
        if (completion == null) scope.fail("The outcome completion ${row["completion"]} is not COMPLETED or ABORTED", key)
        if (reason == null) scope.fail("The outcome reason ${row["reason"]} is not a namespaced id", key)
        if (round == null) scope.fail("The outcome round ${row["round"]} is missing", key)
        if (validScores == null) scope.fail("The outcome scores ${row["scores"]} are not one integer per seat", key)
        return if (completion != null && reason != null && round != null && validScores != null) Outcome(completion, reason, round, validScores) else null
    }

    /**
     * 讀出一場的牌譜指紋，並驗證牌譜檔：檔名依寫出端的命名、實際路徑在報告資料夾內，內容依 [AutotestReplayFile] 驗證，
     * 由檔案重算的雜湊與交易數等於記錄。
     *
     * @param scope 記下問題的範圍。
     * @param key 這一場。
     * @param row 紀錄。
     * @param folder 報告資料夾。
     * @param replayFiles 收集牌譜檔，內容損壞的也收。
     * @return 指紋；格式不正確、檔案不存在或與記錄不符時為 null。
     */
    private fun parseReplay(scope: Scope, key: Key, row: JsonObject, folder: File, replayFiles: MutableList<ReplayFile>): Replay? {
        val before = scope.count
        val normalization = row.long("normalization")?.takeIf { it == AutotestReplayFile.NORMALIZATION }
        val count = row.long("transactionCount")?.takeIf { it > 0 }
        val sha256 = row.string("sha256")?.takeIf(SHA256::matches)
        val expectedFile = AutotestReplayFile.fileName(key.rule, key.ordinal)
        val file = row.string("file")?.takeIf { it == expectedFile }
        if (normalization == null) scope.fail("Unsupported replay normalization ${row["normalization"]}", key)
        if (count == null) scope.fail("The replay transaction count ${row["transactionCount"]} is not a positive integer", key)
        if (sha256 == null) scope.fail("The replay sha256 ${row["sha256"]} is malformed", key)
        if (file == null) {
            scope.fail("The replay file ${row["file"]} is not $expectedFile", key)
            return null
        }
        // 以實際路徑確認：連結到報告資料夾以外的檔案不算。
        val real = runCatching {
            folder.resolve(file).toPath().toRealPath().takeIf { it.startsWith(folder.toPath().toRealPath()) && Files.isRegularFile(it, LinkOption.NOFOLLOW_LINKS) }
        }.getOrNull() ?: return null.also { scope.fail("The replay file $file is missing from the report folder", key) }
        // 內容損壞的檔案也記下路徑，讓「同一個檔案」的檢查一樣涵蓋它。
        val valid = AutotestReplayFile.read(real, key.rule, seats.getValue(key.rule))
            .getOrElse { failure ->
                replayFiles += ReplayFile(key, real, lastRound = null)
                scope.fail("The replay file $file is damaged: ${failure.message}", key)
                return null
            }
        replayFiles += ReplayFile(key, real, valid.lastRound)
        if (sha256 != null && valid.sha256 != sha256) scope.fail("The replay file $file hashes to ${valid.sha256}, not the recorded $sha256", key)
        if (count != null && valid.transactionCount != count) scope.fail("The replay file $file has ${valid.transactionCount} transactions, not the recorded $count", key)
        return if (scope.count == before && normalization != null && count != null && sha256 != null) Replay(normalization, count, sha256) else null
    }

    /** 模式、格式版本與報告的寫法。 */
    companion object {
        /** 範圍：目錄的全部目標。 */
        const val SCOPE_ALL: String = "all"

        /** 範圍：只有目錄的部分目標。 */
        const val SCOPE_PARTIAL: String = "partial"

        /** 範圍：宣告的目標本身有問題。 */
        const val SCOPE_INVALID: String = "invalid"

        /** 原速。 */
        const val NORMAL: String = "normal"

        /** 以刻加速等各桌回到房間。 */
        const val ACCELERATED: String = "accelerated"

        /** 支援的模式。 */
        val MODES: Set<String> = setOf(NORMAL, ACCELERATED)

        /**
         * 解讀任務的輸入並比對。任務開始後才發現的輸入問題（屬性缺少或格式不對、定義檔無法讀取、目標目錄無法解讀）也記為問題，
         * 不拋出例外，結果檔一樣寫得出來。目標目錄在設定階段就無法讀取時，建置在任務開始前已失敗。
         *
         * @param runsA A 邊各輪的識別碼，以逗號分隔。
         * @param runsB B 邊各輪的識別碼，以逗號分隔。
         * @param modes 兩邊的模式，以逗號分隔。
         * @param targets 取得目標目錄中有伺服器自動測試的目標，依目錄順序。
         * @param declaredTargets 只比對這些目標（目錄的識別碼，以逗號分隔）；沒有時比對全部。
         * @param revision 兩邊都必須測的完整提交；沒有時只要求兩邊相同。
         * @param scenarioFile 情境定義檔。
         * @param summaryRoot 伺服器總報告的根資料夾。
         * @return 輸入與結果。
         */
        fun run(
            runsA: String?,
            runsB: String?,
            modes: String?,
            targets: () -> List<AutotestServerTarget>,
            declaredTargets: String? = null,
            revision: String? = null,
            scenarioFile: File,
            summaryRoot: File,
        ): AutotestComparisonRun {
            val problems = mutableListOf<String>()
            val modeList = split(modes, "mahjongcraftCompareModes", problems)
            if (modes != null && modeList.size != 2) problems += "mahjongcraftCompareModes must name two modes, for example normal,accelerated: $modes"
            val a = AutotestComparisonSide(name = "A", runIds = split(runsA, "mahjongcraftCompareA", problems), mode = modeList.getOrElse(0) { "" })
            val b = AutotestComparisonSide(name = "B", runIds = split(runsB, "mahjongcraftCompareB", problems), mode = modeList.getOrElse(1) { "" })
            val definition = try {
                AutotestScenarioDefinition.read(scenarioFile)
            } catch (invalid: IllegalArgumentException) {
                null.also { problems += "The scenario definition $scenarioFile cannot be compared: ${invalid.message}" }
            } catch (unreadable: IOException) {
                null.also { problems += "The scenario definition $scenarioFile cannot be read: ${unreadable.message}" }
            }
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
                declarationProblems.isNotEmpty() -> SCOPE_INVALID
                selected.size == catalog.size -> SCOPE_ALL
                else -> SCOPE_PARTIAL
            }
            val declaredIds = selected.map { it.id }
            val pinned = revision?.takeIf(REVISION::matches)
            if (revision != null && pinned == null) problems += "mahjongcraftCompareRevision is not a full commit hash: $revision"
            val expected = selected.map { it.name }
            val scenario = definition?.let { "${it.scenario} v${it.version}" }
            if (problems.isNotEmpty() || definition == null) {
                val findings = problems.map { AutotestComparisonFinding(side = null, target = null, source = null, key = null, message = it) }
                return AutotestComparisonRun(AutotestComparisonResult(findings, expected, emptyList()), a, b, declaredIds, scope, revision, scenario)
            }
            val result = AutotestComparison(definition, expected, pinned, catalog.associate { it.id to it.name }).compare(summaryRoot, a, b)
            return AutotestComparisonRun(result, a, b, declaredIds, scope, pinned, scenario)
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

        /** 支援的報告身分、每場證據與重開紀錄的格式版本。 */
        private const val SCHEMA = 1L

        /** 每個問題的說明與紀錄最多的字數。 */
        private const val FINDING_LIMIT = 2000

        /** 完整雜湊。 */
        private val REVISION = Regex("[0-9a-f]{40}")

        /** SHA-256。 */
        private val SHA256 = Regex("[0-9a-f]{64}")

        /** 終局原因：`命名空間:路徑`，兩段都不能是空的。 */
        private val REASON = Regex("[a-z0-9_.-]+:[a-z0-9_./-]+")

        /** 場次識別碼。 */
        private val UUID = Regex("[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}")

        /**
         * 比對結果的 Markdown。
         *
         * @param run 輸入與結果。
         * @return Markdown 文字。
         */
        fun markdown(run: AutotestComparisonRun): String = buildString {
            val result = run.result
            appendLine("# Automated server test comparison")
            appendLine()
            appendLine("- Result: ${if (result.passed) "PASSED" else "FAILED"}")
            appendLine("- Scope: ${run.scope}; catalog targets in scope: ${run.declaredTargets.joinToString().ifEmpty { "none" }}")
            when (run.scope) {
                SCOPE_PARTIAL -> appendLine("- This comparison does not cover every catalog target and cannot stand for the full comparison.")
                SCOPE_INVALID -> appendLine("- The declared targets are invalid; this comparison cannot stand for the full comparison.")
            }
            listOf(run.a, run.b).forEach { appendLine("- ${it.name} (${it.mode}): ${it.runIds.joinToString()}") }
            appendLine("- Expected targets: ${result.expectedTargets.joinToString().ifEmpty { "none" }}")
            appendLine("- Compared targets: ${result.comparedTargets.joinToString().ifEmpty { "none" }}")
            appendLine("- Cross-target: ${crossTarget(result)}")
            appendLine("- Phases: start, resume; every match of the scenario ${run.scenario ?: "(unreadable)"}")
            appendLine("- Revision: ${run.revision ?: "any, the same on both sides"}")
            if (result.findings.isEmpty()) return@buildString
            appendLine()
            appendLine("## Findings")
            appendLine()
            result.findings.forEach { finding ->
                val where = listOfNotNull(finding.side, finding.target, finding.key).joinToString(" / ")
                appendLine("- ${where.ifEmpty { "general" }}: ${finding.message}" + finding.source?.let { " (`$it`)" }.orEmpty())
            }
        }

        /**
         * 比對結果的 JSON。
         *
         * @param run 輸入與結果。
         * @return JSON 文字。
         */
        fun json(run: AutotestComparisonRun): String = buildJsonObject {
            val result = run.result
            put("passed", JsonPrimitive(result.passed))
            put("scope", JsonPrimitive(run.scope))
            put("declaredTargets", JsonArray(run.declaredTargets.map(::JsonPrimitive)))
            put(
                "sides",
                JsonArray(
                    listOf(run.a, run.b).map { side ->
                        buildJsonObject {
                            put("name", JsonPrimitive(side.name))
                            put("mode", JsonPrimitive(side.mode))
                            put("runIds", JsonArray(side.runIds.map(::JsonPrimitive)))
                        }
                    },
                ),
            )
            put("expectedTargets", JsonArray(result.expectedTargets.map(::JsonPrimitive)))
            put("comparedTargets", JsonArray(result.comparedTargets.map(::JsonPrimitive)))
            put("crossTarget", JsonPrimitive(crossTarget(result)))
            put("phases", JsonArray(listOf(JsonPrimitive("start"), JsonPrimitive("resume"))))
            put("scenario", JsonPrimitive(run.scenario))
            put("revision", JsonPrimitive(run.revision))
            put(
                "findings",
                JsonArray(
                    result.findings.map { finding ->
                        buildJsonObject {
                            put("side", JsonPrimitive(finding.side))
                            put("target", JsonPrimitive(finding.target))
                            put("source", JsonPrimitive(finding.source))
                            put("key", JsonPrimitive(finding.key))
                            put("message", JsonPrimitive(finding.message))
                        }
                    },
                ),
            )
        }.toString()

        /**
         * 跨目標比對的說明。
         *
         * @param result 結果。
         * @return 說明。
         */
        private fun crossTarget(result: AutotestComparisonResult): String = when (result.expectedTargets.size) {
            0 -> "no target"
            1 -> "no pair: only one target"
            else -> "each side's targets are compared with ${result.expectedTargets.first()}"
        }

        /**
         * 讀一個 JSON 物件檔。
         *
         * @param file 檔案。
         * @return 物件；檔案不存在或不是 JSON 物件時為 null。
         */
        private fun readJson(file: File): JsonObject? = runCatching { Json.parseToJsonElement(file.readText()) as? JsonObject }.getOrNull()

        /**
         * 文字欄位。
         *
         * @receiver JSON 物件。
         * @param key 欄位名稱。
         * @return 文字；欄位不存在或不是文字時為 null。
         */
        private fun JsonObject.string(key: String): String? = (this[key] as? JsonPrimitive)?.takeIf { it.isString }?.content

        /**
         * 整數欄位。
         *
         * @receiver JSON 物件。
         * @param key 欄位名稱。
         * @return 整數；欄位不存在、是文字或不是整數時為 null。
         */
        private fun JsonObject.long(key: String): Long? = (this[key] as? JsonPrimitive)?.takeIf { !it.isString && it !is JsonNull }?.longOrNull

        /**
         * 布林值。
         *
         * @receiver JSON 值。
         * @return 布林值；不是布林值時為 null。
         */
        private fun JsonElement?.bool(): Boolean? = (this as? JsonPrimitive)?.takeIf { !it.isString }?.booleanOrNull
    }
}
