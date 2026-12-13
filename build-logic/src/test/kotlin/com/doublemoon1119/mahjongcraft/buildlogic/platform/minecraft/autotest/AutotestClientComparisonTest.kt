@file:OptIn(ExperimentalUuidApi::class)

package com.doublemoon1119.mahjongcraft.buildlogic.platform.minecraft.autotest

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.io.File
import java.security.MessageDigest
import kotlin.io.path.createTempDirectory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid

/**
 * [AutotestClientComparison]：一組有效的原速與加速配對通過；每一種會讓比對誤判通過的缺漏或不一致都要失敗。每次只改一個地方。
 */
class AutotestClientComparisonTest {
    /** 應比對的目標。 */
    private val targets = listOf("minecraft_v1.21.1_fabric", "minecraft_v1.20.1_fabric")

    /** 目標目錄。 */
    private val catalog = targets.map { AutotestServerTarget(id = it.replace('_', '-'), name = it) }

    /** 總報告的根資料夾。 */
    private val root: File = createTempDirectory("autotest-client-compare").toFile()

    /** 兩邊共用的版本。 */
    private val revision = "0123456789abcdef0123456789abcdef01234567"

    /** 已產生的總報告數，用來給每份總報告不同的資料夾名稱。 */
    private var summaries = 0

    /**
     * 一個目標的一輪：總報告與報告，寫出前可以修改。
     *
     * @property runId 這一輪的識別碼。
     * @property target 目標。
     * @property mode 刻模式。
     */
    private inner class Run(val runId: String, val target: String, val mode: String) {
        /** 牌譜檔的內容。 */
        var replayText: String = AutotestReplayFixture.text(RULE, 0, SEATS)

        /** 報告。 */
        val report: MutableMap<String, Any?> = mutableMapOf(
            "target" to target,
            "runId" to runId,
            "identity" to mutableMapOf<String, Any?>(
                "schema" to 1,
                "runId" to runId,
                "target" to target,
                "revision" to revision,
                "worktree" to "clean",
                "scenario" to "client-steps",
                "scenarioVersion" to 1,
                "phase" to "client",
                "tickMode" to mode,
                "handoffId" to null,
            ),
            "evidence" to null,
            "client" to mutableMapOf<String, Any?>("schema" to 1, "play" to play()),
            "startedAt" to "2026-12-13T10:00",
            "durationMillis" to 10,
            "status" to "passed",
            "notes" to emptyList<String>(),
            "steps" to mutableListOf(
                step("world", "passed"),
                step("play", "passed"),
                step("screens", "skipped"),
            ),
        )

        /** 這一輪的 `play` 證據。 */
        @Suppress("UNCHECKED_CAST")
        val play: MutableMap<String, Any?> get() = client["play"] as MutableMap<String, Any?>

        /**
         * `play` 證據中的一個物件。
         *
         * @param key 欄位名稱。
         * @return 物件。
         */
        @Suppress("UNCHECKED_CAST")
        fun part(key: String): MutableMap<String, Any?> = play[key] as MutableMap<String, Any?>

        /** 執行身分。 */
        @Suppress("UNCHECKED_CAST")
        val identity: MutableMap<String, Any?> get() = report["identity"] as MutableMap<String, Any?>

        /** 用戶端證據。 */
        @Suppress("UNCHECKED_CAST")
        val client: MutableMap<String, Any?> get() = report["client"] as MutableMap<String, Any?>

        /** 步驟。 */
        @Suppress("UNCHECKED_CAST")
        val steps: MutableList<MutableMap<String, Any?>> get() = report["steps"] as MutableList<MutableMap<String, Any?>>

        /** 租約。 */
        @Suppress("UNCHECKED_CAST")
        val lease: MutableMap<String, Any?> get() = play["lease"] as MutableMap<String, Any?>

        /** 租約的各段。 */
        @Suppress("UNCHECKED_CAST")
        val segments: MutableList<MutableMap<String, Any?>> get() = lease["segments"] as MutableList<MutableMap<String, Any?>>

        /** 換成另一份合法的牌譜（多一筆交易），並依新的內容重算記錄的雜湊與交易數。 */
        fun changeReplay() {
            replayText = AutotestReplayFixture.text(RULE, 1, SEATS)
            part("replay")["sha256"] = sha256(replayText)
            part("replay")["transactionCount"] = FIXTURE_TRANSACTIONS + 1
        }

        /** 寫進總報告的根資料夾。 */
        fun write() {
            summaries++
            val folder = root.resolve("2026-12-13_00-00-%02d".format(summaries)).apply { mkdirs() }
            val summary = mapOf(
                "runId" to runId,
                "startedAt" to "2026-12-13_00-00-00",
                "complete" to true,
                "passed" to true,
                "entries" to listOf(mapOf("label" to "$target client", "status" to "passed", "reason" to null)),
            )
            folder.resolve("summary.json").writeText(json(summary).toString())
            val reports = folder.resolve(AutotestSummary.folderName("$target client")).apply { mkdirs() }
            reports.resolve("report.json").writeText(json(report).toString())
            reports.resolve(AutotestReplayFile.fileName(RULE, 0)).apply { parentFile.mkdirs() }.writeText(replayText)
        }

        /** @return 有效的 `play` 證據。 */
        private fun play(): MutableMap<String, Any?> =
            mutableMapOf(
                "fixture" to mutableMapOf<String, Any?>(
                    "name" to "play-one-hand",
                    "version" to 1,
                    "rule" to RULE,
                    "seats" to SEATS,
                    "seed" to "seed",
                    "strategies" to listOf("east", "south", "west"),
                ),
                "matchId" to Uuid.random().toString(),
                "replay" to mutableMapOf<String, Any?>(
                    "rule" to RULE,
                    "matchIndex" to 0,
                    "normalization" to 1,
                    "sha256" to sha256(replayText),
                    "transactionCount" to FIXTURE_TRANSACTIONS,
                    "file" to AutotestReplayFile.fileName(RULE, 0),
                ),
                "settlement" to mutableMapOf<String, Any?>("kind" to "exhaustive-draw", "scores" to listOf(25_000, 25_000, 25_000, 25_000)),
                "matchResult" to mutableMapOf<String, Any?>("reason" to "completed", "scores" to listOf(25_000, 25_000, 25_000, 25_000)),
                "discards" to mutableMapOf<String, Any?>("automatic" to 2, "player" to 0, "serverAction" to 0, "forced" to 0),
                "lease" to if (mode == "accelerated") lease() else null,
                // 各階段的真實時間兩邊不同，比對不看它。
                "phases" to mutableMapOf<String, Any?>("playMillis" to if (mode == "accelerated") 2_000 else 9_000),
            )
    }

    /**
     * 一邊：每個目標各一輪。
     *
     * @property name 哪一邊。
     * @property mode 刻模式。
     */
    private inner class Side(val name: String, val mode: String) {
        /** 各目標的一輪。 */
        val runs: Map<String, Run> = targets.associateWith { Run(Uuid.random().toString(), it, mode) }

        /** 第一個目標的一輪。 */
        val first: Run get() = runs.getValue(targets.first())

        /** @return 比對的輸入。 */
        fun input(): AutotestComparisonSide = AutotestComparisonSide(name, runs.values.map { it.runId }, mode)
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
        (a.runs.values + b.runs.values).forEach { it.write() }
        return AutotestClientComparison(targets).compare(root, a.input(), b.input())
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

    /** 一組原速與加速的有效配對通過，每個目標都比對過；兩邊都是原速也通過。各階段的真實時間不同不影響結果。 */
    @Test
    fun `a valid pair passes`() {
        val result = compare()
        assertEquals(emptyList(), result.findings)
        assertEquals(targets, result.comparedTargets)
        assertTrue(compare(modeB = "normal").passed)
    }

    /** 報告沒有 `play` 證據，或沒有 `play` 步驟。 */
    @Test
    fun `missing play evidence fails`() {
        assertFails("has no play evidence", compare { a, _ -> a.first.client["play"] = null })
        assertFails("expected exactly one play step", compare { _, b -> b.first.steps.removeAt(1) })
        assertFails("has no client evidence", compare { a, _ -> a.first.report["client"] = null })
    }

    /** 失敗的步驟，或略過的 `play` 步驟。 */
    @Test
    fun `a failed step or a skipped play step fails`() {
        assertFails("The step is failed", compare { a, _ -> a.first.steps[0]["status"] = "failed" })
        assertFails("The step is skipped", compare { a, _ -> a.first.steps[1]["status"] = "skipped" })
    }

    /** 執行身分不符：模式、情境、工作樹、交接或版本。 */
    @Test
    fun `an identity mismatch fails`() {
        assertFails("requested tick mode", compare { a, _ -> a.first.identity["tickMode"] = "accelerated" })
        assertFails("not client-steps version 1", compare { a, _ -> a.first.identity["scenarioVersion"] = 2 })
        assertFails("expected clean", compare { _, b -> b.first.identity["worktree"] = "dirty" })
        assertFails("has a handoff", compare { _, b -> b.first.identity["handoffId"] = "handoff" })
        assertFails("not a full commit hash", compare { a, _ -> a.first.identity["revision"] = "abc" })
    }

    /** 兩邊測不同的版本。 */
    @Test
    fun `different revisions fail`() {
        assertFails("different revisions", compare { _, b -> b.runs.values.forEach { it.identity["revision"] = "f".repeat(40) } })
    }

    /** 牌譜檔被改過、不見，或指紋格式不對。 */
    @Test
    fun `a replay file that does not match its record fails`() {
        assertFails("hashes to", compare { a, _ -> a.first.part("replay")["sha256"] = sha256("other") })
        assertFails("is not replays/", compare { a, _ -> a.first.part("replay")["file"] = "../summary.json" })
        assertFails("match 1, not mahjongcraft:riichi match 0", compare { a, _ -> a.first.part("replay")["matchIndex"] = 1 })
    }

    /** 本機玩家沒有打牌，或有不是自動操作的打牌。 */
    @Test
    fun `a play without automatic local discards fails`() {
        assertFails("did not discard", compare { a, _ -> a.first.part("discards")["automatic"] = 0 })
        for (source in listOf("player", "serverAction", "forced")) {
            assertFails("1 $source discards", compare { a, _ -> a.first.part("discards")[source] = 1 })
        }
        assertFails("not non-negative integers", compare { a, _ -> a.first.part("discards")["forced"] = -1 })
    }

    /** 原速的一輪有租約，或加速的一輪沒有租約、沒有改回、沒有進度。 */
    @Test
    fun `a lease that does not match the mode fails`() {
        assertFails("The normal run has a tick lease", compare { a, _ -> a.first.play["lease"] = lease() })
        assertFails("has no tick lease", compare { _, b -> b.first.play["lease"] = null })
        assertFails("expected restored", compare { _, b -> b.first.lease["restore"] = "restore-failed" })
        assertFails("was interfered with", compare { _, b -> b.first.lease["interference"] = "external write" })
        assertFails("completed ticks on both sides", compare { _, b ->
            b.first.segments.forEach { it["clientCompleted"] = 0 }
            b.first.segments.forEach { it["zeroProgress"] = it["serverCompleted"] == 0 }
        })
        assertFails("does not increase", compare { _, b -> b.first.segments[1]["sequence"] = 1 })
        assertFails("out of 0 fast ticks", compare { _, b -> b.first.segments[1].putAll(mapOf("serverFastArrivals" to 0, "clientFastTicks" to 0)) })
        assertFails("not faster than the baseline", compare { _, b -> b.first.segments[1]["intervalNanos"] = BASELINE })
        assertFails("not the baseline", compare { _, b -> b.first.segments[0]["intervalNanos"] = 12_500_000 })
        assertFails("without an open, applied gate", compare { _, b -> b.first.segments[1]["clientApplied"] = false })
        assertFails("marked zero progress", compare { _, b -> b.first.segments[1]["zeroProgress"] = true })
    }

    /** 加速的一輪可以有零進度的短段落，只要另一段兩邊都有完成的刻；沒有套用的段落沒有快刻。 */
    @Test
    fun `zero-progress and unapplied segments pass beside a progressing segment`() {
        val result = compare { _, b ->
            b.first.segments.add(segment(sequence = 3, open = true, completed = 0).apply { put("zeroProgress", true) })
            b.first.segments.add(segment(sequence = 4, open = true, completed = 0).apply { putAll(mapOf("serverApplied" to false, "clientApplied" to false, "zeroProgress" to false)) })
        }
        assertEquals(emptyList(), result.findings)
    }

    /** 兩邊打出不同的牌局：牌譜、結算或打牌來源不同。 */
    @Test
    fun `different play between the sides fails`() {
        assertFails("The play evidence differs: settlement", compare { _, b -> b.first.part("settlement")["kind"] = "win" })
        assertFails("The play evidence differs: discard sources", compare { _, b -> b.first.part("discards")["automatic"] = 3 })
        assertFails("The play evidence differs: replay", compare { _, b -> b.first.changeReplay() })
    }

    /** 同一邊的另一個目標打出不同的牌局。 */
    @Test
    fun `a different target on one side fails`() {
        assertFails("differs from ${targets.first()}", compare { a, _ -> a.runs.getValue(targets[1]).part("matchResult")["reason"] = "aborted" })
    }

    /** 比對任務的輸入有問題時記為問題，結果檔寫明是用戶端比對。 */
    @Test
    fun `the task input is checked and the report names the client comparison`() {
        val missing = AutotestClientComparison.run(runsA = null, runsB = "b", modes = "normal,accelerated", targets = { catalog }, summaryRoot = root)
        assertTrue(missing.result.findings.any { "Set -PmahjongcraftCompareA" in it.message })
        val markdown = AutotestComparison.markdown(missing)
        assertTrue("# Automated client test comparison" in markdown && "- Covered: play" in markdown, markdown)
        assertTrue("\"kind\":\"client\"" in AutotestComparison.json(missing))
    }

    private companion object {
        /** 固定開局的規則。 */
        const val RULE = "mahjongcraft:riichi"

        /** 固定開局的座位數。 */
        const val SEATS = 4

        /** 固定開局牌譜（[AutotestReplayFixture] 第 0 場）的交易數。 */
        const val FIXTURE_TRANSACTIONS = 20

        /**
         * 一個步驟。
         *
         * @param id 識別碼。
         * @param status 結果。
         * @return 步驟。
         */
        fun step(id: String, status: String): MutableMap<String, Any?> = mutableMapOf(
            "id" to id,
            "status" to status,
            "durationMillis" to 1,
            "checks" to if (status == "skipped") emptyList() else listOf(mapOf("name" to "$id check", "passed" to true, "detail" to null)),
            "screenshots" to emptyList<String>(),
            "sounds" to emptyList<String>(),
            "error" to null,
            "timings" to emptyList<String>(),
            "replays" to emptyList<String>(),
        )

        /** 租約開始前的每刻間隔。 */
        const val BASELINE = 50_000_000

        /** @return 有效的租約：一段閘門關著、一段開著。 */
        fun lease(): MutableMap<String, Any?> = mutableMapOf(
            "baselineIntervalNanos" to BASELINE,
            "segments" to mutableListOf(segment(sequence = 1, open = false, completed = 0), segment(sequence = 2, open = true, completed = 400)),
            "restore" to "restored",
            "hooksFired" to true,
            "interference" to null,
        )

        /**
         * 租約的一段。
         *
         * @param sequence 序號。
         * @param open 閘門是否開著。
         * @param completed 兩邊完成的刻數。
         * @return 一段。
         */
        fun segment(sequence: Int, open: Boolean, completed: Int): MutableMap<String, Any?> = mutableMapOf(
            "sequence" to sequence,
            "gateOpen" to open,
            "intervalNanos" to if (open) 12_500_000 else BASELINE,
            "serverApplied" to true,
            "clientApplied" to true,
            "zeroProgress" to (completed == 0),
            "serverFastArrivals" to if (open) completed else 0,
            "clientFastTicks" to if (open) completed else 0,
            "truncated" to 0,
            "serverCompleted" to completed,
            "clientCompleted" to completed,
        )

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
