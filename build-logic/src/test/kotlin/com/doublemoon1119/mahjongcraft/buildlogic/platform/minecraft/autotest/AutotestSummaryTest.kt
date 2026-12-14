package com.doublemoon1119.mahjongcraft.buildlogic.platform.minecraft.autotest

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.File
import java.time.LocalDateTime
import java.time.ZoneId
import kotlin.io.path.createTempDirectory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** 驗證總報告如何讀取各目標的報告。 */
class AutotestSummaryTest {
    /**
     * 這一輪的報告讀出整體結果、提醒事項、未通過的檢查與量到的耗時分布；沒有量測的步驟（world 沒有 timings 欄位）不列，
     * 量測不影響結果。
     */
    @Test
    fun `a report from this run lists its result, notes, failed checks and timings`() = withRoot { root ->
        val manifest = writeRun(root, status = "failed")

        val entry = AutotestSummary.read("fabric client", RECORD, manifest, runId = RUN_ID)

        assertEquals("failed", entry.status)
        assertEquals(listOf("EULA accepted"), entry.notes)
        assertEquals(listOf("table: The room opens - timed out"), entry.failures)
        assertEquals(listOf("table / riichi: presentingTicks 12, sampledTicks 40"), entry.timings)
        val markdown = AutotestSummary.markdown("2026-11-24_15-00-00", RUN_ID, listOf(entry))
        assertTrue(markdown.contains("- Run: $RUN_ID"), markdown)
        assertTrue(markdown.contains("- [ ] table: The room opens - timed out"), markdown)
        assertTrue(markdown.contains("## fabric client: timings\n\n- table / riichi: presentingTicks 12, sampledTicks 40"), markdown)
    }

    /** 紀錄屬於別輪時記為沒有報告：上一輪留下的報告不算這一輪的結果。 */
    @Test
    fun `a record from another run counts as missing`() = withRoot { root ->
        val manifest = writeRun(root, status = "passed", recordRunId = "earlier")

        val entry = AutotestSummary.read("fabric server", RECORD, manifest, runId = RUN_ID)

        assertEquals(AutotestSummary.MISSING, entry.status)
        assertTrue(entry.failures.single().contains("belongs to run earlier"), entry.failures.toString())
    }

    /** 那一段沒有寫完報告時記為沒有報告，原因寫出最後的進度與 PID。 */
    @Test
    fun `a phase that did not finish counts as missing with its last state`() = withRoot { root ->
        val manifest = writeRun(root, status = "passed", state = "running")

        val entry = AutotestSummary.read("fabric client", RECORD, manifest, runId = RUN_ID)

        assertEquals(AutotestSummary.MISSING, entry.status)
        assertTrue(entry.failures.single().contains("last state running, pid 4242"), entry.failures.toString())
    }

    /** 紀錄寫完了但報告屬於別輪時記為沒有報告。 */
    @Test
    fun `a report from another run counts as missing`() = withRoot { root ->
        val manifest = writeRun(root, status = "passed", reportRunId = "earlier")

        assertEquals(AutotestSummary.MISSING, AutotestSummary.read("fabric client", RECORD, manifest, runId = RUN_ID).status)
    }

    /** 報告資料夾不在那個遊戲的報告根資料夾底下時記為沒有報告。 */
    @Test
    fun `a report folder outside the game's report root counts as missing`() = withRoot { root ->
        val manifest = writeRun(root, status = "passed")
        val outside = root.resolve("elsewhere/2026-11-24_15-00-05")
        root.resolve("autotest/2026-11-24_15-00-05").copyRecursively(outside)
        val record = AutotestRun.recordFile(manifest, RECORD)
        record.writeText(record.readText().replace("autotest/2026-11-24_15-00-05", "elsewhere/2026-11-24_15-00-05"))

        val entry = AutotestSummary.read("fabric client", RECORD, manifest, runId = RUN_ID)

        assertTrue(entry.failures.single().contains("is not in"), entry.failures.toString())
    }

    /** 路徑無法解析的報告資料夾記為沒有報告，不會讓總報告失敗。 */
    @Test
    fun `a report folder path that cannot be resolved counts as missing`() = withRoot { root ->
        val manifest = writeRun(root, status = "passed")
        val record = AutotestRun.recordFile(manifest, RECORD)
        record.writeText(record.readText().replace("autotest/2026-11-24_15-00-05", "autotest/bad\\u0000name"))

        val entry = AutotestSummary.read("fabric client", RECORD, manifest, runId = RUN_ID)

        assertTrue(entry.failures.single().contains("is not in"), entry.failures.toString())
    }

    /** 報告屬於別的模組、少了 Markdown、結果不是已知的值、或欄位不完整時記為沒有報告，不會讓總報告失敗。 */
    @Test
    fun `a report of another module, without markdown or malformed counts as missing`() = withRoot { root ->
        val manifest = writeRun(root, status = "passed")
        val folder = root.resolve("autotest/2026-11-24_15-00-05")
        val json = folder.resolve("report.json")
        val original = json.readText()

        json.writeText(original.replace("\"minecraft_test_fabric\"", "\"minecraft_other_fabric\""))
        assertTrue(AutotestSummary.read("fabric client", RECORD, manifest, runId = RUN_ID).failures.single().contains("is not for"))
        json.writeText(original.replace("\"steps\"", "\"stages\""))
        assertTrue(AutotestSummary.read("fabric client", RECORD, manifest, runId = RUN_ID).failures.single().contains("is malformed"))
        json.writeText(original.replace("\"status\": \"passed\"", "\"status\": null"))
        assertTrue(AutotestSummary.read("fabric client", RECORD, manifest, runId = RUN_ID).failures.single().contains("unknown status"))
        json.writeText(original)
        folder.resolve("report.md").delete()
        assertTrue(AutotestSummary.read("fabric client", RECORD, manifest, runId = RUN_ID).failures.single().startsWith("No report.md"))
    }

    /** 紀錄的模組與段和要求的不同時記為沒有報告。 */
    @Test
    fun `a record of another phase counts as missing`() = withRoot { root ->
        val manifest = writeRun(root, status = "passed")
        AutotestRun.recordFile(manifest, RECORD).copyTo(AutotestRun.recordFile(manifest, "minecraft_test_fabric-server-resume"))

        val entry = AutotestSummary.read("fabric server", "minecraft_test_fabric-server-resume", manifest, runId = RUN_ID)

        assertEquals(AutotestSummary.MISSING, entry.status)
    }

    /** 沒有紀錄或沒有清單時記為沒有報告。 */
    @Test
    fun `no record or no manifest counts as missing`() = withRoot { root ->
        val manifest = root.resolve("run/manifest.json")
        assertEquals(AutotestSummary.MISSING, AutotestSummary.read("forge client", RECORD, manifest, runId = RUN_ID).status)
        assertEquals(AutotestSummary.MISSING, AutotestSummary.read("forge client", RECORD, manifest, runId = null).status)
    }

    /** 總報告以相對路徑連到收在子資料夾中的報告，子資料夾以報告名稱命名。 */
    @Test
    fun `the summary links each report by a relative path`() = withRoot { root ->
        val manifest = writeRun(root, status = "passed")
        val entry = AutotestSummary.read("minecraft_test_fabric server", RECORD, manifest, runId = RUN_ID)

        val markdown = AutotestSummary.markdown("2026-11-24_15-00-00", RUN_ID, listOf(entry))

        assertEquals("passed", entry.status, "timings in a passed report change its result")
        assertTrue(markdown.contains("- Result: PASSED"), markdown)
        assertEquals("minecraft_test_fabric-server", AutotestSummary.folderName("minecraft_test_fabric server"))
        assertTrue(markdown.contains("([report](minecraft_test_fabric-server/report.md))"), markdown)
    }

    /** `summary.json` 分開記下報告是否齊全與是否全部通過，沒有報告的原因也記在裡面。 */
    @Test
    fun `the json summary records completeness and the result separately`() = withRoot { root ->
        val manifest = writeRun(root, status = "failed")
        val failed = AutotestSummary.read("fabric client", RECORD, manifest, runId = RUN_ID)
        val missing = AutotestSummary.read("fabric server", "minecraft_test_fabric-server-resume", manifest, runId = RUN_ID)

        val complete = Json.parseToJsonElement(AutotestSummary.json("2026-11-24_15-00-00", RUN_ID, listOf(failed))).jsonObject
        val incomplete = Json.parseToJsonElement(AutotestSummary.json("2026-11-24_15-00-00", RUN_ID, listOf(failed, missing))).jsonObject

        assertEquals(RUN_ID, complete.getValue("runId").jsonPrimitive.content)
        assertEquals(true, complete.getValue("complete").jsonPrimitive.boolean)
        assertEquals(false, complete.getValue("passed").jsonPrimitive.boolean)
        assertEquals(false, incomplete.getValue("complete").jsonPrimitive.boolean)
        val reason = incomplete.getValue("entries").jsonArray[1].jsonObject.getValue("reason").jsonPrimitive.content
        assertTrue(reason.startsWith("No readable record"), reason)
    }

    /** 診斷資料夾中只有這次執行期間修改過的檔案會被複製，並保留資料夾名稱與內部結構。 */
    @Test
    fun `diagnostics copy only files changed during this run`() = withRoot { root ->
        val logs = root.resolve("run/logs").apply { resolve("nested").mkdirs() }
        val start = LocalDateTime.of(2026, 11, 24, 15, 0, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        logs.resolve("old.log").apply { writeText("old") }.setLastModified(start - 60_000)
        logs.resolve("latest.log").apply { writeText("latest") }.setLastModified(start + 60_000)
        logs.resolve("nested/debug.log").apply { writeText("debug") }.setLastModified(start)
        val destination = root.resolve("summary/label")

        AutotestSummary.copyDiagnostics(logs, destination, startedAt = "2026-11-24_15-00-00")
        AutotestSummary.copyDiagnostics(root.resolve("run/missing"), destination, startedAt = "2026-11-24_15-00-00")

        val copied = destination.walkTopDown().filter(File::isFile).map { it.relativeTo(destination).invariantSeparatorsPath }.toSet()
        assertEquals(setOf("logs/latest.log", "logs/nested/debug.log"), copied)
    }

    /** 沒有任何報告要彙整時，總報告為通過並寫明沒有要執行的測試。 */
    @Test
    fun `a summary without reports passes and says nothing ran`() {
        val markdown = AutotestSummary.markdown("2026-11-24_15-00-00", RUN_ID, emptyList())

        assertTrue(markdown.contains("- Result: PASSED"), markdown)
        assertTrue(markdown.contains("- ${AutotestSummary.NOTHING_TO_RUN}"), markdown)
    }

    /**
     * 寫出一輪的清單、[RECORD] 的紀錄與它指向的報告。
     *
     * @param root 暫存根資料夾。
     * @param status 報告的整體結果。
     * @param state 紀錄的進度。
     * @param recordRunId 紀錄所屬的那一輪。
     * @param reportRunId 報告所屬的那一輪。
     * @return 清單檔。
     */
    private fun writeRun(
        root: File,
        status: String,
        state: String = "finished",
        recordRunId: String = RUN_ID,
        reportRunId: String = RUN_ID,
    ): File {
        val manifest = root.resolve("run/manifest.json")
        AutotestRun.writeAtomically(manifest, """{"runId": "$RUN_ID", "startedAt": "2026-11-24T07:00:00Z"}""")
        val folder = root.resolve("autotest/2026-11-24_15-00-05").apply { mkdirs() }
        AutotestRun.writeAtomically(
            AutotestRun.recordFile(manifest, RECORD),
            """
            {"runId": "$recordRunId", "target": "minecraft_test_fabric", "phase": "client", "pid": 4242,
              "processStart": "2026-11-24T07:00:01Z", "runDirectory": "${root.invariantSeparatorsPath}",
              "state": "$state", "reportFolder": "${folder.invariantSeparatorsPath}", "updatedAt": "2026-11-24T07:01:00Z"}
            """.trimIndent(),
        )
        folder.resolve("report.md").writeText("# Report")
        folder.resolve("report.json").writeText(
            """
            {
              "target": "minecraft_test_fabric",
              "runId": "$reportRunId",
              "startedAt": "2026-11-24T15:00:05",
              "durationMillis": 1000,
              "status": "$status",
              "notes": ["EULA accepted"],
              "steps": [
                {"id": "world", "status": "passed", "durationMillis": 1, "checks": [{"name": "Entered", "passed": true, "detail": null}],
                  "screenshots": [], "sounds": [], "error": null},
                {"id": "table", "status": "failed", "durationMillis": 1, "checks": [{"name": "The room opens", "passed": false, "detail": "timed out"}],
                  "screenshots": [], "sounds": [], "error": null,
                  "timings": [{"name": "riichi", "values": {"presentingTicks": 12, "sampledTicks": 40}}]}
              ]
            }
            """.trimIndent(),
        )
        return manifest
    }

    /**
     * 在暫存的報告根資料夾中執行，結束後刪除。
     *
     * @param body 測試內容。
     */
    private fun withRoot(body: (File) -> Unit) {
        val root = createTempDirectory("autotest-summary").toFile()
        try {
            body(root)
        } finally {
            root.deleteRecursively()
        }
    }

    private companion object {
        /** 測試用的一輪識別碼。 */
        const val RUN_ID = "run-1"

        /** 測試用的紀錄名稱：模組 `minecraft_test_fabric` 的用戶端。 */
        const val RECORD = "minecraft_test_fabric-client"
    }
}
