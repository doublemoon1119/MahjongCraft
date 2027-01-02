@file:OptIn(ExperimentalUuidApi::class)

package com.doublemoon1119.mahjongcraft.buildlogic.platform.minecraft.autotest

import com.doublemoon1119.mahjongcraft.buildlogic.platform.PlatformTarget
import com.doublemoon1119.mahjongcraft.buildlogic.platform.PlatformTargetCatalog
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.gradle.api.GradleException
import java.io.File
import java.nio.file.Files
import java.security.MessageDigest
import kotlin.io.path.createTempDirectory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid

/**
 * [AutotestComparison]：一組有效的配對通過；每一種會讓比對誤判通過的缺漏或不一致都要失敗。
 *
 * 範例從專案的情境定義檔產生，第一段報告為等第二段接手的 `aborted`、最終報告為 `passed`，與實際狀態相同；每次只改一個地方。
 */
class AutotestComparisonTest {
    /** 專案的情境定義。 */
    private var definition: AutotestScenarioDefinition = AutotestScenarioDefinition.read(File("..").resolve(AutotestScenarioDefinition.PATH))

    /** 應比對的目標。 */
    private val targets = listOf("minecraft_v1.20.1_fabric", "minecraft_v1.20.1_forge", "minecraft_v1.21.1_fabric", "minecraft_v1.21.1_neoforge")

    /** 目標目錄，刻意不依字母順序：第一個目標（跨目標比對的基準）是 1.21.1 Fabric。 */
    private val catalog = listOf(targets[2], targets[0], targets[3], targets[1]).map { AutotestServerTarget(id = it.replace('_', '-'), name = it) }

    /** 總報告的根資料夾。 */
    private val root: File = createTempDirectory("autotest-compare").toFile()

    /** 兩邊共用的版本。 */
    private val revision = "0123456789abcdef0123456789abcdef01234567"

    /** 已產生的總報告數，用來給每份總報告不同的資料夾名稱。 */
    private var summaries = 0

    /**
     * 一個目標的一輪：總報告、兩段報告與重開紀錄，寫出前可以修改。
     *
     * @property runId 這一輪的識別碼。
     * @property target 目標。
     * @property mode 刻模式。
     */
    private inner class Run(val runId: String, val target: String, val mode: String) {
        /** 各場的識別碼。 */
        private val matchIds = mutableMapOf<Pair<String, Int>, String>()

        /** 交接識別碼。 */
        private val handoff = Uuid.random().toString()

        /** 總報告。 */
        val summary: MutableMap<String, Any?> = mutableMapOf(
            "runId" to runId,
            "startedAt" to "start",
            "complete" to true,
            "passed" to true,
            "entries" to mutableListOf(mutableMapOf("label" to "$target server", "status" to "passed", "reason" to null)),
        )

        /** 第一段報告。 */
        val start: MutableMap<String, Any?> = report(phase = "start", status = "aborted", steps = definition.steps.start)

        /** 最終報告。 */
        val resume: MutableMap<String, Any?> = report(phase = "resume", status = "passed", steps = definition.steps.start + definition.steps.resume)

        /** 重開紀錄。 */
        val restart: MutableMap<String, Any?> = mutableMapOf(
            "schema" to 1,
            "runId" to runId,
            "target" to target,
            "handoffId" to handoff,
            "tables" to definition.tables.map { mutableMapOf<String, Any?>("rule" to it.rule, "matchId" to matchId(it.rule, 1)) }.toMutableList(),
        )

        /** 不寫出的報告檔與牌譜檔，用來模擬複製失敗。 */
        val omitted = mutableSetOf<String>()

        /** 各牌譜檔的內容，依相對路徑。 */
        val replayTexts: MutableMap<String, String> = mutableMapOf()

        init {
            start["evidence"] = evidence(definition.inventory(AutotestScenarioDefinition.PHASE_START))
            resume["evidence"] = evidence(definition.inventory(AutotestScenarioDefinition.PHASE_RESUME))
            for (row in rows(start, "replays") + rows(resume, "replays")) {
                val rule = row["rule"] as String
                val ordinal = row["ordinal"] as Int
                setReplay(rule, ordinal, AutotestReplayFixture.text(rule, ordinal, definition.seats.getValue(rule)))
            }
        }

        /**
         * 換掉一場的牌譜檔內容，並依新的內容重算記錄的雜湊與交易數（內容不是合法 JSON 時保留原本的交易數）。
         *
         * @param rule 規則。
         * @param ordinal 第幾場。
         * @param text 新的內容。
         */
        fun setReplay(rule: String, ordinal: Int, text: String) {
            val row = (rows(start, "replays") + rows(resume, "replays")).single { it["rule"] == rule && it["ordinal"] == ordinal }
            replayTexts[row["file"] as String] = text
            row["sha256"] = sha256(text)
            val rounds = runCatching { (Json.parseToJsonElement(text) as JsonObject)["rounds"] as JsonArray }.getOrNull()
            rounds?.sumOf { ((it as? JsonObject)?.get("transactions") as? JsonArray)?.size ?: 0 }?.let { row["transactionCount"] = it }
        }

        /**
         * 一場目前的牌譜檔內容。
         *
         * @param rule 規則。
         * @param ordinal 第幾場。
         * @return 內容。
         */
        fun replayOf(rule: String, ordinal: Int): String =
            replayTexts.getValue(AutotestReplayFile.fileName(rule, ordinal))

        /**
         * 一場的識別碼，同一場每次相同。
         *
         * @param rule 規則。
         * @param ordinal 第幾場。
         * @return 識別碼。
         */
        fun matchId(rule: String, ordinal: Int): String = matchIds.getOrPut(rule to ordinal) { Uuid.random().toString() }

        /**
         * 一段報告。
         *
         * @param phase 哪一段。
         * @param status 整體結果。
         * @param steps 步驟。
         * @return 報告。
         */
        private fun report(phase: String, status: String, steps: List<String>): MutableMap<String, Any?> = mutableMapOf(
            "target" to target,
            "runId" to runId,
            "identity" to mutableMapOf(
                "schema" to 1,
                "runId" to runId,
                "target" to target,
                "revision" to revision,
                "worktree" to "clean",
                "scenario" to definition.scenario,
                "scenarioVersion" to definition.version,
                "phase" to phase,
                "tickMode" to mode,
                "handoffId" to handoff,
            ),
            "status" to status,
            "steps" to steps.map { mutableMapOf<String, Any?>("id" to it, "status" to "passed", "checks" to mutableListOf(mutableMapOf<String, Any?>("name" to "Check of $it", "passed" to true, "detail" to null))) }.toMutableList(),
        )

        /**
         * 一段應有的每場證據。
         *
         * @param inventory 定義推出的預期。
         * @return 證據。
         */
        private fun evidence(inventory: AutotestScenarioDefinition.Inventory): MutableMap<String, Any?> = evidence(
            outcomes = inventory.outcomes.map { (match, step) -> Triple(match.first, match.second, step) },
            ai = inventory.aiSegments.map { (segment, step) -> Row(segment.first.first, segment.first.second, step, segment.second) },
            windows = inventory.windows.mapValues { it.value.toList() },
            replays = inventory.replays.map { (match, step) -> Triple(match.first, match.second, step) },
            ends = inventory.ends,
        )

        /**
         * 一段的每場證據。
         *
         * @param outcomes 終局的規則、場次與步驟。
         * @param ai AI 區段。
         * @param windows 各窗口的步驟與成員。
         * @param replays 牌譜的規則、場次與步驟。
         * @param ends 各場的完成方式與原因。
         * @return 證據。
         */
        private fun evidence(
            outcomes: List<Triple<String, Int, String>>,
            ai: List<Row>,
            windows: Map<String, List<Pair<String, Int>>>,
            replays: List<Triple<String, Int, String>>,
            ends: Map<Pair<String, Int>, Pair<String, String?>>,
        ): MutableMap<String, Any?> = mutableMapOf(
            "schema" to 1,
            "outcomes" to outcomes.map { (rule, ordinal, step) ->
                mutableMapOf<String, Any?>(
                    "rule" to rule,
                    "ordinal" to ordinal,
                    "matchId" to matchId(rule, ordinal),
                    "step" to step,
                    "completion" to ends[rule to ordinal]?.first,
                    "reason" to (ends[rule to ordinal]?.second ?: "mahjongcraft:schedule_completed"),
                    "round" to 1,
                    "scores" to List(definition.seats.getValue(rule)) { 25_000 + ordinal * 100 + it }.toMutableList(),
                )
            }.toMutableList(),
            "aiSegments" to ai.map { row ->
                mutableMapOf<String, Any?>(
                    "rule" to row.rule,
                    "ordinal" to row.ordinal,
                    "matchId" to matchId(row.rule, row.ordinal),
                    "step" to row.step,
                    "segment" to row.segment,
                    "decided" to 10,
                    "timedOut" to 0,
                    "previousStillRunning" to 0,
                    "strategyFailed" to 0,
                )
            }.toMutableList(),
            "windows" to windows.keys.map { step ->
                mutableMapOf<String, Any?>(
                    "windowId" to "window-$step",
                    "step" to step,
                    "mode" to mode,
                    "state" to "completed",
                    "closeReason" to "The wait ended",
                    "loopSamples" to 100,
                    "restore" to if (mode == "accelerated") "sampled" else "none",
                )
            }.toMutableList(),
            "arrivals" to windows.flatMap { (step, members) ->
                members.map { (rule, ordinal) ->
                    mutableMapOf<String, Any?>(
                        "rule" to rule,
                        "ordinal" to ordinal,
                        "matchId" to matchId(rule, ordinal),
                        "windowId" to "window-$step",
                        "samplesWhileOpen" to 50,
                        "fastArrivals" to if (mode == "accelerated") 40 else 0,
                        "closeReason" to "Returned to its room",
                    )
                }
            }.toMutableList(),
            "replays" to replays.map { (rule, ordinal, step) ->
                mutableMapOf<String, Any?>(
                    "rule" to rule,
                    "ordinal" to ordinal,
                    "matchId" to matchId(rule, ordinal),
                    "step" to step,
                    "normalization" to AutotestReplayFile.NORMALIZATION,
                    "transactionCount" to 0,
                    "sha256" to "",
                    "file" to AutotestReplayFile.fileName(rule, ordinal),
                )
            }.toMutableList(),
        )

        /** 寫進另一輪的總報告資料夾，不寫自己的總報告；用來模擬一份總報告代替好幾個目標。 */
        var sharedWith: Run? = null

        /** 寫進根資料夾下的這個分組資料夾；null 時直接寫在根資料夾。 */
        var group: String? = null

        /** 寫出的總報告資料夾，寫出前為 null。 */
        var folder: File? = null

        /** 寫出後對總報告資料夾做的修改。 */
        var afterWrite: (File) -> Unit = {}

        /** 寫進總報告的根資料夾。 */
        fun write() {
            val shared = sharedWith
            val folder = if (shared != null) {
                checkNotNull(shared.folder)
            } else {
                summaries++
                (group?.let(root::resolve) ?: root).resolve("2026-12-13_00-00-%02d".format(summaries)).apply { mkdirs() }
                    .also { it.resolve("summary.json").writeText(json(summary).toString()) }
            }
            this.folder = folder
            val reports = folder.resolve(AutotestSummary.folderName("$target server")).apply { mkdirs() }
            mapOf("start-report.json" to start, "report.json" to resume, "restart.json" to restart).forEach { (name, content) ->
                if (name !in omitted) reports.resolve(name).writeText(json(content).toString())
            }
            // 只寫出牌譜資料夾內的檔案；指向其他位置的路徑留給比對拒絕。
            for (file in (rows(resume, "replays") + rows(start, "replays")).mapNotNull { it["file"] as? String }.filter { it.matches(Regex("replays/[^/]+")) && it !in omitted }) {
                reports.resolve(file).apply { parentFile.mkdirs() }.writeBytes((replayTexts[file] ?: "{}").toByteArray())
            }
            afterWrite(folder)
        }
    }

    /**
     * 一個 AI 區段。
     *
     * @property rule 規則。
     * @property ordinal 第幾場。
     * @property step 步驟。
     * @property segment 區段。
     */
    private data class Row(val rule: String, val ordinal: Int, val step: String, val segment: String)

    /**
     * 一邊：四個目標各一輪。
     *
     * @property name 哪一邊。
     * @property mode 刻模式。
     */
    private inner class Side(val name: String, val mode: String) {
        /** 各目標的一輪。 */
        val runs: MutableMap<String, Run> = targets.associateWith { Run(Uuid.random().toString(), it, mode) }.toMutableMap()

        /** @return 比對的輸入。 */
        fun input(): AutotestComparisonSide = AutotestComparisonSide(name, runs.values.map { it.runId }.distinct(), mode)
    }

    /**
     * 產生兩邊，讓 [change] 修改後寫出並比對。
     *
     * @param modeA A 邊的模式。
     * @param modeB B 邊的模式。
     * @param change 寫出前的修改。
     * @return 結果。
     */
    private fun compare(modeA: String = "normal", modeB: String = "accelerated", change: (Side, Side) -> Unit = { _, _ -> }): AutotestComparisonResult {
        val a = Side("A", modeA)
        val b = Side("B", modeB)
        change(a, b)
        (a.runs.values + b.runs.values).sortedBy { it.sharedWith != null }.forEach { it.write() }
        return AutotestComparison(definition, targets).compare(root, a.input(), b.input())
    }

    /**
     * 確認比對失敗，而且有一個問題的說明包含 [expected]。
     *
     * @param expected 說明中應有的文字。
     * @param result 結果。
     */
    private fun assertFails(expected: String, result: AutotestComparisonResult) {
        assertFalse(result.passed, "The comparison passed")
        assertTrue(result.findings.any { expected in it.message }, "No finding mentions '$expected': ${result.findings}")
    }

    /** 一組原速與加速的有效配對通過，四個目標都比對過；兩邊都是原速也通過。 */
    @Test
    fun `a valid pair passes`() {
        val result = compare()
        assertEquals(emptyList(), result.findings)
        assertEquals(targets, result.comparedTargets)
        assertTrue(compare(modeB = "normal").passed)
    }

    /** 總報告通過，但複製過來的報告少了一份。 */
    @Test
    fun `a missing copied report fails although the summary passed`() {
        assertFails("The report is missing", compare { a, _ -> a.runs.values.first().omitted += "report.json" })
        assertFails("restart record is missing", compare { _, b -> b.runs.values.last().omitted += "restart.json" })
    }

    /** 最終報告整體通過，但有一個步驟中止；第一段缺少一個步驟或有失敗的步驟。 */
    @Test
    fun `an aborted step or a missing start step fails`() {
        assertFails("The step is aborted", compare { a, _ -> stepOf(a.runs.values.first().resume, "finish")["status"] = "aborted" })
        assertFails("The steps are", compare { _, b -> rows(b.runs.values.first().start, "steps", evidence = false).removeAt(3) })
        assertFails("The step is failed", compare { a, _ -> stepOf(a.runs.values.last().start, "interrupt")["status"] = "failed" })
        assertFails("The report status is", compare { a, _ -> a.runs.values.first().start["status"] = "failed" })
    }

    /** 兩邊同樣缺少一場的紀錄，仍要對照獨立的預期清單失敗。 */
    @Test
    fun `the same row missing on both sides fails`() {
        val result = compare { a, b ->
            listOf(a, b).forEach { side -> rows(side.runs.values.first().resume, "outcomes").removeIf { it["ordinal"] == 2 } }
        }
        assertFails("The outcome is missing", result)
    }

    /** 缺少計數欄位、計數是文字、局數缺少、分數個數不對，都失敗；不能當成零。 */
    @Test
    fun `missing fields and malformed counts fail`() {
        assertFails("timedOut", compare { a, _ -> rows(a.runs.values.first().start, "aiSegments").first().remove("timedOut") })
        assertFails("strategyFailed", compare { a, _ -> rows(a.runs.values.first().start, "aiSegments").first()["strategyFailed"] = "0" })
        assertFails("round", compare { _, b -> rows(b.runs.values.first().resume, "outcomes").first()["round"] = null })
        assertFails("one integer per seat", compare { _, b -> list(rows(b.runs.values.first().resume, "outcomes").first()["scores"]).removeAt(0) })
        assertFails("schema", compare { a, _ -> evidenceOf(a.runs.values.first().start)["schema"] = 2 })
        assertFails("normalization", compare { a, _ -> rows(a.runs.values.first().start, "replays").first()["normalization"] = AutotestReplayFile.NORMALIZATION + 1 })
    }

    /** AI 有任何一次改用固定命令就失敗，即使兩邊相同。 */
    @Test
    fun `an AI fallback fails on either side`() {
        val result = compare { a, b -> listOf(a, b).forEach { rows(it.runs.values.first().resume, "aiSegments").first()["timedOut"] = 1 } }
        assertFails("fell back to a fixed command", result)
    }

    /** 重開紀錄不一致：交接識別碼不同、兩條規則還原的場次對調、或一場在兩段的識別碼不同。 */
    @Test
    fun `an inconsistent restart fails`() {
        assertFails("handoff", compare { a, _ -> a.runs.values.first().restart["handoffId"] = Uuid.random().toString() })
        val swapped = compare { a, _ ->
            val tables = rows(a.runs.values.first().restart, "tables", evidence = false)
            val first = tables[0]["matchId"]
            tables[0]["matchId"] = tables[1]["matchId"]
            tables[1]["matchId"] = first
        }
        assertFails("is not the match of the rows", swapped)
        assertFails("differs from", compare { _, b -> rows(b.runs.values.first().resume, "outcomes").first()["matchId"] = Uuid.random().toString() })
    }

    /** 要求 sprint 試驗的報告、或以不支援的模式呼叫，都失敗。 */
    @Test
    fun `a sprint trial fails`() {
        assertFails("requested tick mode", compare { a, _ -> identityOf(a.runs.values.first().start)["tickMode"] = "sprint-trial" })
        assertFails("Unsupported mode", compare(modeB = "sprint-trial"))
    }

    /** 加速組沒有確認回到原速、沒有快刻抵達或取樣為零；原速組有中斷的窗口或有快刻抵達。 */
    @Test
    fun `missing acceleration evidence fails`() {
        assertFails("restore is", compare { _, b -> rows(b.runs.values.first().start, "windows").first()["restore"] = "unconfirmed" })
        assertFails("No fast tick arrived", compare { _, b -> rows(b.runs.values.first().resume, "arrivals").first()["fastArrivals"] = 0 })
        assertFails("samples", compare { _, b -> rows(b.runs.values.first().resume, "arrivals").first()["samplesWhileOpen"] = 0 })
        assertFails("state is", compare { a, _ -> rows(a.runs.values.first().resume, "windows").first()["state"] = "interrupted" })
        assertFails("fast ticks arrived", compare { a, _ -> rows(a.runs.values.first().resume, "arrivals").first()["fastArrivals"] = 3 })
    }

    /** 窗口的成員或模式不對：一場的抵達紀錄掛到另一個窗口、或少了一場；窗口的模式與這一邊不同。 */
    @Test
    fun `wrong window members or modes fail`() {
        assertFails("window members", compare { a, _ -> rows(a.runs.values.first().resume, "arrivals").last()["windowId"] = "window-finish" })
        assertFails("window members", compare { a, _ -> rows(a.runs.values.first().resume, "arrivals").removeAt(0) })
        assertFails("window mode", compare { _, b -> rows(b.runs.values.first().start, "windows").first()["mode"] = "normal" })
    }

    /** 總報告與目標：一輪有兩份總報告、少一個目標、工作樹有改動、兩邊版本不同、同一輪列在兩邊。 */
    @Test
    fun `summaries, targets and revisions are verified first`() {
        assertFails("2 summaries", compare { a, _ -> a.runs.values.first().write() })
        // 同一輪的第二份總報告留在根資料夾會讓之後每次比對都失敗。
        root.deleteRecursively()
        val missingTarget = compare()
        val a = Side("A", "normal").apply { runs.values.forEach { it.write() } }
        val partial = AutotestComparisonSide("A", a.runs.values.drop(1).map { it.runId }, "normal")
        val b = Side("B", "accelerated").apply { runs.values.forEach { it.write() } }
        assertTrue(missingTarget.passed)
        assertFails("has 0 reports", AutotestComparison(definition, targets).compare(root, partial, b.input()))
        assertFails("listed twice", AutotestComparison(definition, targets).compare(root, a.input(), AutotestComparisonSide("B", a.input().runIds, "normal")))
        assertFails("worktree", compare { a2, _ -> identityOf(a2.runs.values.first().resume)["worktree"] = "modified" })
        assertFails("different revisions", compare { _, b2 -> b2.runs.values.forEach { run -> listOf(run.start, run.resume).forEach { identityOf(it)["revision"] = "f".repeat(40) } } })
    }

    /** 兩邊都通過驗證後，終局或牌譜不同就失敗。 */
    @Test
    fun `different outcomes or replays fail`() {
        assertFails("outcomes differ", compare { _, b -> list(rows(b.runs.values.first().resume, "outcomes").first()["scores"])[0] = 1 })
        val changed = compare { _, b ->
            val run = b.runs.values.last()
            run.setReplay("mahjongcraft:taiwan", 0, run.replayOf("mahjongcraft:taiwan", 0).replace("\"projection\":{\"step\":3}", "\"projection\":{\"step\":-3}"))
        }
        assertFails("replays differ", changed)
        assertFails("first difference at rounds[0].transactions[3].projection.step (round number 1): A 3, B -3", changed)
    }

    /** 牌譜檔不在報告資料夾內，或路徑離開牌譜資料夾。 */
    @Test
    fun `replay files must be in the report folder`() {
        assertFails("is not replays/", compare { a, _ -> rows(a.runs.values.first().start, "replays").first()["file"] = "../summary.json" })
        assertFails("is not replays/", compare { a, _ -> rows(a.runs.values.first().start, "replays").first()["file"] = "replays/other.json" })
        val result = compare { a, _ ->
            val run = a.runs.values.first()
            run.omitted += rows(run.start, "replays").first()["file"] as String
        }
        assertFails("missing from the report folder", result)
    }

    /** 專案的情境定義推出第 2 版的預期：10 場終局（含離線中止的那一場）、13 個 AI 區段、3 個窗口與 9 份牌譜，各在固定的步驟與終局。 */
    @Test
    fun `the bundled definition yields the expected version 2 inventory`() {
        val start = definition.inventory(AutotestScenarioDefinition.PHASE_START)
        val resume = definition.inventory(AutotestScenarioDefinition.PHASE_RESUME)
        val riichi = "mahjongcraft:riichi"
        val taiwan = "mahjongcraft:taiwan"
        val three = "mahjongcraft:riichi_three_player"
        val hongKong = "mahjongcraft:hongkong"
        val rules = listOf(riichi, taiwan, three, hongKong)
        assertEquals(rules.associate { (it to 0) to "first-match" }, start.outcomes)
        assertEquals(rules.associate { (it to 1) to "finish" } + ((three to 2) to "inactive-end") + ((riichi to 2) to "offline-timeout"), resume.outcomes)
        assertEquals(rules.flatMap { listOf(((it to 0) to "whole") to "first-match", ((it to 1) to "before-restart") to "start-shutdown") }.toMap(), start.aiSegments)
        assertEquals(rules.associate { ((it to 1) to "after-restart") to "finish" } + (((three to 2) to "whole") to "inactive-end"), resume.aiSegments)
        assertEquals(mapOf("first-match" to rules.map { it to 0 }.toSet()), start.windows)
        assertEquals(mapOf("finish" to rules.map { it to 1 }.toSet(), "inactive-end" to setOf(three to 2)), resume.windows)
        assertEquals(mapOf((riichi to 0) to "first-match", (taiwan to 0) to "first-match", (hongKong to 0) to "first-match"), start.replays)
        assertEquals(mapOf((three to 0) to "stop-flush") + rules.associate { (it to 1) to "finish" } + ((three to 2) to "inactive-end"), resume.replays)
        assertEquals(rules.associate { (it to 0) to ("COMPLETED" to null) }, start.ends)
        val ends = rules.associate { (it to 1) to ("COMPLETED" to null) } +
            ((three to 2) to ("COMPLETED" to "mahjongcraft:players_inactive")) +
            ((riichi to 2) to ("ABORTED" to "mahjongcraft:players_offline"))
        assertEquals(ends, resume.ends)
    }

    /** 定義多一張牌桌時，報告少了那張桌的紀錄就失敗：預期跟著定義擴充，不從報告推得。 */
    @Test
    fun `a table added to the definition is required in the reports`() {
        val reports = definition
        val extended = definition.copy(tables = definition.tables + AutotestScenarioDefinition.Table(name = "extra", rule = "example:extra", seats = 4))
        val result = compare { _, _ -> definition = reports }
        assertTrue(result.passed)
        val a = Side("A", "normal").apply { runs.values.forEach { it.write() } }
        val b = Side("B", "accelerated").apply { runs.values.forEach { it.write() } }
        val checked = AutotestComparison(extended, targets).compare(root, a.input(), b.input())
        assertFails("The outcome is missing", checked)
        assertFails("The steps are", AutotestComparison(definition.copy(steps = definition.steps.copy(start = listOf("bots") + definition.steps.start)), targets).compare(root, a.input(), b.input()))
    }

    /** 比對不支援的情境或缺少記錄證據的步驟時，讀定義檔就失敗。 */
    @Test
    fun `definitions the comparison cannot use are rejected`() {
        assertFailsWith<IllegalArgumentException> { definition.copy(scenario = "other").validated() }
        assertFailsWith<IllegalArgumentException> { definition.copy(steps = definition.steps.copy(resume = definition.steps.resume - "inactive-end")).validated() }
        assertFailsWith<IllegalArgumentException> { definition.copy(roles = definition.roles.copy(offlineTimeout = definition.roles.inactiveEnd)).validated() }
        assertFailsWith<IllegalArgumentException> { definition.copy(steps = definition.steps.copy(resume = listOf("bots") + definition.steps.resume)).validated() }
        assertFailsWith<IllegalArgumentException> { definition.copy(steps = definition.steps.copy(resume = definition.steps.resume - "offline-timeout")).validated() }
    }

    /**
     * 目標目錄中每個有載入器的目標，以名稱等於載入器的模組的專案名稱出現在報告中；沒有載入器的目標不比對。兩個目標對到同一個名稱，
     * 或一個目標沒有、或有多個載入器模組時失敗。
     */
    @Test
    fun `targets come from the catalog`() {
        val fabric = PlatformTarget(
            id = "minecraft-v1.21.1-fabric",
            platform = "minecraft",
            releaseTrain = "minecraft-mod",
            javaToolchain = 21,
            javaRelease = 21,
            runtimeEnvironments = setOf("jvm"),
            modules = listOf("platform/minecraft/v1.21.1/mod", "platform/minecraft/v1.21.1/fabric", "platform/minecraft/v1.21.1/fabric-debug"),
            attributes = mapOf("minecraft-version" to "v1.21.1", "loader" to "fabric"),
        )
        val core = fabric.copy(id = "other", modules = listOf("core"), attributes = emptyMap())
        assertEquals(listOf(AutotestServerTarget("minecraft-v1.21.1-fabric", "minecraft_v1.21.1_fabric")), autotestServerTargets(listOf(fabric, core)))
        assertFailsWith<GradleException> { autotestServerTargets(listOf(fabric, fabric.copy(id = "minecraft-v1.21.1-fabric-copy"))) }
        assertFailsWith<GradleException> { autotestServerTargets(listOf(fabric.copy(modules = listOf("platform/minecraft/v1.21.1/mod")))) }
        assertFailsWith<GradleException> {
            autotestServerTargets(listOf(fabric.copy(modules = fabric.modules + "platform/minecraft/other/fabric")))
        }
        assertEquals(
            listOf("minecraft_v1.20.1_fabric", "minecraft_v1.20.1_forge", "minecraft_v1.21.1_fabric", "minecraft_v1.21.1_neoforge", "minecraft_v26.1.2_fabric"),
            autotestServerTargets(PlatformTargetCatalog.loadAll(File(".."))).map { it.name }.sorted(),
        )
    }

    /** 載入範例模組時，用戶端報告以範例模組的專案名稱比對；沒有範例模組的目標維持原名。 */
    @Test
    fun `client targets use the example module when it is loaded`() {
        val fabric = AutotestServerTarget("minecraft-v1.21.1-fabric", "minecraft_v1.21.1_fabric")
        val forge = AutotestServerTarget("minecraft-v1.20.1-forge", "minecraft_v1.20.1_forge")

        val targets = autotestClientTargets(listOf(fabric, forge)) { path -> path == ":example-minecraft_v1.21.1_fabric" }

        assertEquals(listOf(fabric.copy(name = "example-minecraft_v1.21.1_fabric"), forge), targets)
    }

    /** 一份總報告列了兩個目標：另一輪的識別碼不必給，目標也都各有一份報告，仍要失敗。 */
    @Test
    fun `one summary cannot stand for several targets`() {
        val result = compare { a, _ ->
            val (first, second) = a.runs.values.take(2)
            val shared = Run(first.runId, second.target, "normal")
            shared.sharedWith = first
            list(first.summary["entries"]) += mutableMapOf("label" to "${second.target} server", "status" to "passed", "reason" to null)
            a.runs[second.target] = shared
        }
        assertFails("expected exactly one readable entry", result)
    }

    /** 步驟的檢查沒通過、缺少、格式不對，或沒有每場證據的步驟被拿掉檢查，都失敗。 */
    @Test
    fun `step checks must be present and passed`() {
        assertFails("did not pass", compare { a, _ -> list(stepOf(a.runs.values.first().resume, "offline-timeout")["checks"]).add(mutableMapOf("name" to "x", "passed" to false)) })
        assertFails("has no checks", compare { a, _ -> list(stepOf(a.runs.values.first().resume, "offline-timeout")["checks"]).clear() })
        assertFails("no readable checks", compare { a, _ -> stepOf(a.runs.values.first().resume, "offline-timeout").remove("checks") })
        assertFails("did not pass", compare { a, _ -> list(stepOf(a.runs.values.first().start, "bots")["checks"]).add(mutableMapOf("name" to "x", "passed" to "true")) })
    }

    /** 異常次數逐項要求為零：相加會溢位成零的數字也要失敗。 */
    @Test
    fun `AI anomalies cannot overflow to zero`() {
        val result = compare { a, _ ->
            val row = rows(a.runs.values.first().start, "aiSegments").first()
            row["timedOut"] = Long.MAX_VALUE
            row["previousStillRunning"] = Long.MAX_VALUE
            row["strategyFailed"] = 2
        }
        assertFails("fell back to a fixed command", result)
    }

    /** 窗口與抵達缺少結束原因、快刻抵達多於取樣、或一場的取樣多於窗口的取樣，都失敗。 */
    @Test
    fun `window and arrival rows must be consistent`() {
        assertFails("window close reason", compare { _, b -> rows(b.runs.values.first().start, "windows").first().remove("closeReason") })
        assertFails("arrival close reason", compare { _, b -> rows(b.runs.values.first().start, "arrivals").first()["closeReason"] = 1 })
        assertFails("exceed the 50 samples", compare { _, b -> rows(b.runs.values.first().start, "arrivals").first()["fastArrivals"] = 51 })
        assertFails("exceed the 100 samples", compare { _, b -> rows(b.runs.values.first().start, "arrivals").first()["samplesWhileOpen"] = 101 })
    }

    /** 終局原因必須是完整的 `命名空間:路徑`，即使兩邊相同；兩個場次共用同一個識別碼也失敗。 */
    @Test
    fun `malformed reasons and shared match ids fail`() {
        assertFails("namespaced id", compare { a, b -> listOf(a, b).forEach { rows(it.runs.values.first().start, "outcomes").first()["reason"] = ":" } })
        val shared = compare { a, _ ->
            val run = a.runs.values.first()
            val (one, other) = rows(run.start, "outcomes").take(2)
            val id = one["matchId"]
            listOf("outcomes", "aiSegments", "arrivals", "replays").forEach { name ->
                rows(run.start, name).filter { it["rule"] == other["rule"] && it["ordinal"] == 0 }.forEach { it["matchId"] = id }
            }
        }
        assertFails("used by several keys", shared)
    }

    /** 牌譜檔是連結到報告資料夾以外的檔案時失敗；這台機器不能建立連結時略過。 */
    @Test
    fun `replay files linked from outside the report folder fail`() {
        val outside = createTempDirectory("autotest-outside").resolve("replay.json").also { Files.writeString(it, "{}") }
        var linked = true
        val result = compare { a, _ ->
            val run = a.runs.values.first()
            val file = rows(run.start, "replays").first()["file"] as String
            run.omitted += file
            run.afterWrite = { folder ->
                val link = folder.resolve(AutotestSummary.folderName("${run.target} server")).resolve(file).toPath()
                linked = runCatching { Files.createSymbolicLink(link, outside) }.isSuccess
            }
        }
        if (!linked) return
        assertFails("missing from the report folder", result)
    }

    /** 輸入本身有問題時不拋出例外，記為問題；結果資料夾在根資料夾不能建立時立刻失敗。 */
    @Test
    fun `input problems become findings`() {
        val missing = AutotestComparison.run(
            runsA = null,
            runsB = "x,",
            modes = "normal",
            targets = { catalog },
            scenarioFile = root.resolve("missing.json"),
            summaryRoot = root,
        )
        val messages = missing.result.findings.map { it.message }
        assertFalse(missing.result.passed)
        assertTrue(messages.any { "-PmahjongcraftCompareA" in it } && messages.any { "empty value" in it } && messages.any { "two modes" in it }, "$messages")
        assertTrue(messages.any { "cannot be read" in it }, "$messages")
        // 情境定義檔的問題列在兩邊的問題之後、目標目錄與提交的問題之前。
        val ordered = AutotestComparison.run(
            runsA = "a",
            runsB = "b",
            modes = "normal,accelerated",
            targets = { catalog },
            revision = "abc",
            scenarioFile = root.resolve("missing.json"),
            summaryRoot = root,
        ).result.findings.map { it.message }
        assertEquals(2, ordered.size, "$ordered")
        assertTrue("cannot be read" in ordered[0] && "not a full commit hash" in ordered[1], "$ordered")
        val blocked = root.resolve("file").apply { writeText("") }
        assertFailsWith<GradleException> { AutotestCompareTask.uniqueFolder(blocked, "out") }
        val first = AutotestCompareTask.uniqueFolder(root.resolve("out"), "same")
        val second = AutotestCompareTask.uniqueFolder(root.resolve("out"), "same")
        assertTrue(first.isDirectory && second.isDirectory && first != second)
    }

    /** 換掉負責關服寫入、無人操作結束或離線中止的牌桌，相關的證據跟著換到那條規則。 */
    @Test
    fun `roles move the deferred evidence`() {
        val moved = definition.copy(roles = definition.roles.copy(stopFlush = "riichi"))
        assertEquals("stop-flush", moved.inventory(AutotestScenarioDefinition.PHASE_RESUME).replays["mahjongcraft:riichi" to 0])
        assertFalse(("mahjongcraft:riichi" to 0) in moved.inventory(AutotestScenarioDefinition.PHASE_START).replays)
        assertTrue(("mahjongcraft:riichi_three_player" to 0) in moved.inventory(AutotestScenarioDefinition.PHASE_START).replays)
        definition = moved
        assertTrue(compare().passed)
        val idle = definition.copy(roles = definition.roles.copy(inactiveEnd = "taiwan", offlineTimeout = "three-player"))
        val resume = idle.inventory(AutotestScenarioDefinition.PHASE_RESUME)
        assertEquals("inactive-end", resume.outcomes["mahjongcraft:taiwan" to 2])
        assertEquals("offline-timeout", resume.outcomes["mahjongcraft:riichi_three_player" to 2])
        assertEquals("inactive-end", resume.aiSegments[("mahjongcraft:taiwan" to 2) to "whole"])
        assertEquals(setOf("mahjongcraft:taiwan" to 2), resume.windows["inactive-end"])
        assertEquals("inactive-end", resume.replays["mahjongcraft:taiwan" to 2])
        assertEquals("ABORTED" to "mahjongcraft:players_offline", resume.ends["mahjongcraft:riichi_three_player" to 2])
    }

    /** 離線中止的那一場沒有以所有玩家離線中止、或沒有寫進報告，都失敗。 */
    @Test
    fun `the offline timeout match must abort because players were offline`() {
        val offline = { run: Run -> rows(run.resume, "outcomes").first { it["ordinal"] == 2 && it["step"] == "offline-timeout" } }
        assertFails("expected ABORTED mahjongcraft:players_offline", compare { a, _ -> offline(a.runs.values.first())["completion"] = "COMPLETED" })
        assertFails("expected ABORTED", compare { a, _ -> offline(a.runs.values.first())["reason"] = "mahjongcraft:schedule_completed" })
        assertFails("The outcome is missing", compare { a, _ -> rows(a.runs.values.first().resume, "outcomes").remove(offline(a.runs.values.first())) })
    }

    /** 兩邊同模式的配對（原速自我一致、加速自我一致）都可以通過。 */
    @Test
    fun `same-mode pairs pass`() {
        assertEquals(emptyList(), compare(modeA = "normal", modeB = "normal").findings)
        assertEquals(emptyList(), compare(modeA = "accelerated", modeB = "accelerated").findings)
    }

    /** 同一邊的目標彼此不同時失敗，即使兩邊一致；問題寫明兩個目標與第一個不同。 */
    @Test
    fun `targets of one side must play the same matches`() {
        val outcome = compare { a, b ->
            listOf(a, b).forEach { side -> list(rows(side.runs.getValue(targets[2]).resume, "outcomes").first()["scores"])[0] = 1 }
        }
        val decisions = compare { a, b -> listOf(a, b).forEach { side -> rows(side.runs.getValue(targets[3]).resume, "aiSegments").first()["decided"] = 11 } }
        assertFails("The AI decision count differs from ${targets[0]}: 10 there, 11 here", decisions)
        assertTrue(decisions.findings.any { it.side == "B" && it.target == targets[3] })
        assertFails("The AI decision counts differ: A 10, B 11", compare { _, b -> rows(b.runs.getValue(targets[3]).start, "aiSegments").first()["decided"] = 11 })
        assertFails("The outcome differs from ${targets[0]}", outcome)
        assertTrue(outcome.findings.any { it.side == "A" && it.target == targets[2] })
        val replay = compare { a, b ->
            listOf(a, b).forEach { side ->
                val run = side.runs.getValue(targets[1])
                run.setReplay("mahjongcraft:riichi", 1, run.replayOf("mahjongcraft:riichi", 1).replace("\"step\":2}", "\"step\":7}"))
            }
        }
        assertFails("The replay differs from ${targets[0]}; first difference at rounds[0].transactions[2].projection.step", replay)
        assertFails("(A is ${targets[0]}, B is ${targets[1]})", replay)
    }

    /**
     * 宣告的範圍：
     *
     * - 只比對宣告的目標並標明部分範圍；宣告的順序不影響，跨目標比對的基準是範圍內目錄順序的第一個。
     * - 沒有宣告與宣告全部目標都是全部範圍，並列出目錄的全部目標。
     * - 未知、重複或空白的目標是無效範圍；一邊少了範圍內的目標、或多了範圍外的目標都失敗。
     */
    @Test
    fun `declared targets limit the comparison and mark it partial`() {
        val a = Side("A", "normal")
        val b = Side("B", "accelerated")
        // 另一組兩邊：目錄第四個目標的牌譜在兩邊都與其他目標不同。
        val c = Side("A", "normal")
        val d = Side("B", "accelerated")
        listOf(c, d).forEach { side ->
            val differing = side.runs.getValue(targets[1])
            differing.setReplay("mahjongcraft:riichi", 0, differing.replayOf("mahjongcraft:riichi", 0).replace("\"step\":2}", "\"step\":7}"))
        }
        listOf(a, b, c, d).flatMap { it.runs.values }.forEach { it.write() }
        val ids = catalog.map { it.id }
        val run = { declared: String?, sideA: AutotestComparisonSide, sideB: AutotestComparisonSide ->
            AutotestComparison.run(
                runsA = sideA.runIds.joinToString(","),
                runsB = sideB.runIds.joinToString(","),
                modes = "normal,accelerated",
                targets = { catalog },
                declaredTargets = declared,
                scenarioFile = File("..").resolve(AutotestScenarioDefinition.PATH),
                summaryRoot = root,
            )
        }
        val only = { side: Side, names: List<String> -> AutotestComparisonSide(side.name, names.map { side.runs.getValue(it).runId }, side.mode) }
        val single = run(ids[3], only(a, listOf(targets[1])), only(b, listOf(targets[1])))
        assertEquals(emptyList(), single.result.findings)
        assertTrue(single.result.passed && single.scope == AutotestComparison.SCOPE_PARTIAL)
        assertEquals(listOf(targets[1]), single.result.comparedTargets)
        assertTrue("Scope: partial" in AutotestComparison.markdown(single) && "\"scope\":\"partial\"" in AutotestComparison.json(single))
        assertTrue("no pair: only one target" in AutotestComparison.markdown(single))
        // 範圍是目錄的第二與第四個目標，宣告時反過來；第四個目標的牌譜在兩邊都不同，基準是第二個目標。
        val pair = listOf(targets[0], targets[1])
        val reversed = "${ids[3]},${ids[1]}"
        assertTrue(run(reversed, only(a, pair), only(b, pair)).result.passed)
        val crossed = run(reversed, only(c, pair), only(d, pair))
        assertEquals(listOf(targets[0], targets[1]), crossed.result.expectedTargets)
        assertFails("The replay differs from ${targets[0]}; first difference at rounds[0].transactions[2].projection.step", crossed.result)
        assertTrue("compared with ${targets[0]}" in AutotestComparison.markdown(crossed))
        assertFails("has 0 reports", run(reversed, only(a, listOf(targets[0])), only(b, pair)).result)
        val implicit = run(null, a.input(), b.input())
        val full = run(ids.reversed().joinToString(","), a.input(), b.input())
        for (each in listOf(implicit, full)) {
            assertTrue(each.result.passed && each.scope == AutotestComparison.SCOPE_ALL, "${each.result.findings}")
            assertEquals(catalog.map { it.name }, each.result.expectedTargets)
            assertTrue("\"scope\":\"all\"" in AutotestComparison.json(each))
        }
        assertEquals(ids, implicit.declaredTargets)
        assertTrue("\"declaredTargets\":[${ids.joinToString(",") { "\"$it\"" }}]" in AutotestComparison.json(implicit))
        assertFails("not a server report of a compared target", run(ids[3], a.input(), b.input()).result)
        val unknown = run(ids.joinToString(",") + ",minecraft-v9-fabric", a.input(), b.input())
        assertFails("not in the catalog", unknown.result)
        assertEquals(AutotestComparison.SCOPE_INVALID, unknown.scope)
        assertEquals(ids, unknown.declaredTargets)
        assertTrue("\"scope\":\"invalid\"" in AutotestComparison.json(unknown) && "declared targets are invalid" in AutotestComparison.markdown(unknown))
        assertTrue("minecraft-v9-fabric" !in AutotestComparison.json(unknown).substringAfter("\"declaredTargets\":").substringBefore("]"))
        val crossedJson = AutotestComparison.json(crossed)
        assertTrue("\"declaredTargets\":[\"${ids[1]}\",\"${ids[3]}\"]" in crossedJson, crossedJson)
        assertTrue("catalog targets in scope: ${ids[1]}, ${ids[3]}" in AutotestComparison.markdown(crossed))
        val twice = run("${ids[3]},${ids[3]}", only(a, listOf(targets[1])), only(b, listOf(targets[1])))
        assertFails("lists a target twice", twice.result)
        assertEquals(listOf(ids[3]), twice.declaredTargets)
        val blank = run("${ids[3]},", only(a, listOf(targets[1])), only(b, listOf(targets[1])))
        assertFails("empty value", blank.result)
        assertEquals(AutotestComparison.SCOPE_INVALID, blank.scope)
    }

    /** 釘選的提交：兩邊都測這個提交才通過；格式不對是輸入問題。 */
    @Test
    fun `a pinned revision must match both sides`() {
        val a = Side("A", "normal")
        val b = Side("B", "accelerated")
        (a.runs.values + b.runs.values).forEach { it.write() }
        val run = { revision: String ->
            AutotestComparison.run(
                runsA = a.input().runIds.joinToString(","),
                runsB = b.input().runIds.joinToString(","),
                modes = "normal,accelerated",
                targets = { catalog },
                revision = revision,
                scenarioFile = File("..").resolve(AutotestScenarioDefinition.PATH),
                summaryRoot = root,
            )
        }
        assertTrue(run(revision).result.passed)
        assertFails("expected the pinned revision", run("b".repeat(40)).result)
        assertFails("not a full commit hash", run("abc").result)
    }

    /**
     * 分組的根資料夾：
     *
     * - 每輪放在 `<模式>-<目標目錄的識別碼>` 的分組內可以通過，與直接放的報告混用也可以。
     * - 分組的模式或目標與那一輪不符、同一輪出現兩份總報告、無法讀取的總報告與其他名稱的資料夾都失敗。
     */
    @Test
    fun `grouped summary roots are checked against their group`() {
        val byName = catalog.associate { it.name to it.id }
        val grouped = { mixed: Boolean, change: (Side, Side) -> Unit ->
            val a = Side("A", "normal")
            val b = Side("B", "accelerated")
            listOf(a, b).forEach { side -> side.runs.forEach { (target, run) -> run.group = "${side.mode}-${byName.getValue(target)}" } }
            if (mixed) a.runs.getValue(targets[0]).group = null
            change(a, b)
            (a.runs.values + b.runs.values).forEach { it.write() }
            AutotestComparison(definition, targets, catalog = catalog.associate { it.id to it.name }).compare(root, a.input(), b.input()).also { root.deleteRecursively() }
        }
        assertEquals(emptyList(), grouped(false) { _, _ -> }.findings)
        assertEquals(emptyList(), grouped(true) { _, _ -> }.findings)
        assertFails("which holds accelerated runs", grouped(false) { a, _ -> a.runs.getValue(targets[1]).group = "accelerated-${byName.getValue(targets[1])}" })
        assertFails("runs of ${targets[2]}", grouped(false) { a, _ -> a.runs.getValue(targets[1]).group = "normal-${byName.getValue(targets[2])}" })
        assertFails("has 2 summaries", grouped(false) { a, _ -> a.runs.getValue(targets[3]).afterWrite = { folder -> folder.copyRecursively(root.resolve("2026-12-13_23-59-59")) } })
        assertFails(
            "Run other has 2 summaries",
            grouped(false) { _, _ ->
                listOf("2026-12-13_23-59-58", "normal-${byName.getValue(targets[0])}/2026-12-13_23-59-59").forEach { folder ->
                    root.resolve(folder).apply { mkdirs() }.resolve("summary.json").writeText("{\"runId\":\"other\"}")
                }
            },
        )
        assertFails("The summary cannot be read", grouped(false) { _, _ -> root.resolve("normal-${byName.getValue(targets[0])}/2026-12-13_23-59-59").mkdirs() })
        assertFails("neither a report folder nor a group", grouped(false) { _, _ -> root.resolve("normal-minecraft-v9-fabric").mkdirs() })
    }

    /** 牌譜檔與記錄不符、內容損壞或屬於別場時失敗，即使兩邊同樣錯。 */
    @Test
    fun `replay files must match their records and keys`() {
        val riichi = "mahjongcraft:riichi"
        assertFails("hashes to", compare { a, _ -> rows(a.runs.values.first().start, "replays").first()["sha256"] = sha256("other") })
        assertFails("transactions, not the recorded", compare { a, _ -> rows(a.runs.values.first().start, "replays").first()["transactionCount"] = 3 })
        assertFails("not a positive integer", compare { a, _ -> rows(a.runs.values.first().start, "replays").first()["transactionCount"] = 0 })
        val damaged = { side: Side -> side.runs.values.forEach { it.setReplay(riichi, 0, it.replayOf(riichi, 0).replace("\"actors\":[0]", "\"actors\":null")) } }
        assertFails("is damaged", compare { a, b -> listOf(a, b).forEach(damaged) })
        val swapped = { side: Side -> side.runs.values.forEach { it.setReplay(riichi, 0, it.replayOf("mahjongcraft:taiwan", 0)) } }
        assertFails("rule type", compare { a, b -> listOf(a, b).forEach(swapped) })
        val later = { side: Side -> side.runs.values.forEach { it.setReplay(riichi, 0, it.replayOf(riichi, 0).replace("\"number\":1", "\"number\":2")) } }
        assertFails("the replay's last round is 2", compare { a, b -> listOf(a, b).forEach(later) })
        // 很大的內容讓問題說明也很大時，留下的說明仍截短。
        val huge = { side: Side -> side.runs.values.forEach { it.setReplay(riichi, 0, it.replayOf(riichi, 0).replaceFirst("{", "{\"${"東".repeat(200_000)}\":1,")) } }
        val result = compare { a, b -> listOf(a, b).forEach(huge) }
        assertFails("is damaged", result)
        assertTrue(result.findings.all { it.message.length <= 2001 }, "A finding is not bounded")
    }

    /** 兩場的牌譜是同一個檔案時失敗（同一個路徑，或不同檔名的硬連結），即使指紋都還在。 */
    @Test
    fun `replays cannot share a file`() {
        val result = compare { a, _ ->
            val run = a.runs.values.first()
            val (one, other) = rows(run.resume, "replays").take(2)
            run.omitted += other["file"] as String
            other["file"] = one["file"]
        }
        assertFails("is not replays/", result)
        // 不同檔名但是同一個檔案（硬連結），跨兩段。
        val linked = compare { a, _ ->
            val run = a.runs.values.first()
            val first = rows(run.start, "replays").first()["file"] as String
            val deferred = rows(run.resume, "replays").first()["file"] as String
            run.omitted += deferred
            run.afterWrite = { folder ->
                val reports = folder.resolve(AutotestSummary.folderName("${run.target} server"))
                Files.createLink(reports.resolve(deferred).toPath(), reports.resolve(first).toPath())
            }
        }
        assertFails("use the same file", linked)
    }

    /** 任務在輸入有問題時仍寫出兩個結果檔，然後失敗。 */
    @Test
    fun `the task writes both result files before failing`() {
        val project = org.gradle.testfixtures.ProjectBuilder.builder().withProjectDir(root.resolve("project").apply { mkdirs() }).build()
        val task = project.tasks.register("compare", AutotestCompareTask::class.java) {
            modes.set("normal,accelerated")
            targets.set(this@AutotestComparisonTest.catalog)
            scenarioFile.set(root.resolve("missing.json"))
            summaryRoot.set(root)
            outputRoot.set(root.resolve("compare"))
        }.get()
        assertFailsWith<GradleException> { task.compare() }
        val output = checkNotNull(root.resolve("compare").listFiles()).single()
        assertTrue(output.resolve("compare.md").isFile && output.resolve("compare.json").isFile)
        assertTrue("-PmahjongcraftCompareA" in output.resolve("compare.md").readText())
        assertTrue("missing.json cannot be read" in output.resolve("compare.md").readText())
        val json = kotlinx.serialization.json.Json.parseToJsonElement(output.resolve("compare.json").readText()) as JsonObject
        assertEquals(JsonPrimitive(false), json["passed"])
        assertTrue((json["findings"] as JsonArray).isNotEmpty())
    }

    private companion object {
        /**
         * 一段報告中的一種紀錄或步驟清單。
         *
         * @param report 報告。
         * @param name 紀錄種類。
         * @param evidence 是否在每場證據中。
         * @return 可修改的清單。
         */
        @Suppress("UNCHECKED_CAST")
        fun rows(report: MutableMap<String, Any?>, name: String, evidence: Boolean = true): MutableList<MutableMap<String, Any?>> {
            val holder = if (evidence) evidenceOf(report) else report
            return holder[name] as MutableList<MutableMap<String, Any?>>
        }

        /**
         * 一段報告的每場證據。
         *
         * @param report 報告。
         * @return 每場證據。
         */
        @Suppress("UNCHECKED_CAST")
        fun evidenceOf(report: MutableMap<String, Any?>): MutableMap<String, Any?> = report["evidence"] as MutableMap<String, Any?>

        /**
         * 可修改的清單值。
         *
         * @param value 值。
         * @return 清單。
         */
        @Suppress("UNCHECKED_CAST")
        fun list(value: Any?): MutableList<Any?> = value as MutableList<Any?>

        /**
         * 一段報告中的一個步驟。
         *
         * @param report 報告。
         * @param id 步驟識別碼。
         * @return 步驟。
         */
        fun stepOf(report: MutableMap<String, Any?>, id: String): MutableMap<String, Any?> = rows(report, "steps", evidence = false).first { it["id"] == id }

        /**
         * 一段報告的執行身分。
         *
         * @param report 報告。
         * @return 執行身分。
         */
        @Suppress("UNCHECKED_CAST")
        fun identityOf(report: MutableMap<String, Any?>): MutableMap<String, Any?> = report["identity"] as MutableMap<String, Any?>

        /**
         * 文字的 SHA-256。
         *
         * @param text 文字。
         * @return 十六進位的雜湊。
         */
        fun sha256(text: String): String = MessageDigest.getInstance("SHA-256").digest(text.toByteArray()).joinToString("") { "%02x".format(it) }

        /**
         * 轉成 JSON。
         *
         * @param value 值。
         * @return JSON。
         */
        fun json(value: Any?): JsonElement = when (value) {
            null -> JsonNull
            is String -> JsonPrimitive(value)
            is Number -> JsonPrimitive(value)
            is Boolean -> JsonPrimitive(value)
            is Map<*, *> -> JsonObject(value.entries.associate { (key, item) -> key as String to json(item) })
            is List<*> -> JsonArray(value.map(::json))
            else -> error("Unsupported value $value")
        }
    }
}
