package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest

import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFalse

/** 驗證自動測試報告轉成 Markdown 的內容。 */
class AutotestReportMarkdownTest {
    /** 報告列出整體結果、提醒事項與各步驟。失敗步驟附上未通過的檢查、截圖、聲音、量測值與錯誤，略過的步驟只出現在摘要。 */
    @Test
    fun `markdown lists the results, failed checks, screenshots, sounds and errors`() {
        val report = AutotestReport(
            target = "minecraft_v1.20.1_fabric",
            runId = null,
            identity = null,
            evidence = null,
            client = null,
            shard = null,
            startedAt = "2026-11-24T10:00",
            durationMillis = 1_500,
            status = AutotestStatus.FAILED,
            notes = listOf("The Minecraft EULA was accepted on your behalf"),
            steps = listOf(
                AutotestStepResult(
                    id = "world",
                    status = AutotestStatus.FAILED,
                    durationMillis = 1_000,
                    checks = listOf(AutotestCheck("Entered the test world", passed = false, detail = "timed out")),
                    screenshots = listOf("screenshots/world-entered.png"),
                    sounds = listOf(AutotestSoundRecord("minecraft:ui.button.click", 120)),
                    error = "java.lang.IllegalStateException: boom",
                    timings = listOf(AutotestTiming("riichi", mapOf("presentingTicks" to 12L, "sampledTicks" to 40L))),
                    replays = listOf(AutotestReplayFingerprint("mahjongcraft:riichi", 0, 1, "ab".repeat(32), 120, "replays/riichi-0.json")),
                ),
                AutotestStepResult("screens", AutotestStatus.SKIPPED, 0, emptyList(), emptyList(), emptyList(), null, emptyList(), emptyList()),
            ),
        )

        val markdown = autotestReportMarkdown(report)

        assertContains(markdown, "- Result: FAILED")
        assertContains(markdown, "- Note: The Minecraft EULA was accepted on your behalf")
        assertContains(markdown, "- SKIPPED `screens`")
        assertContains(markdown, "- [ ] Entered the test world - timed out")
        assertContains(markdown, "[screenshots/world-entered.png](screenshots/world-entered.png)")
        assertContains(markdown, "120 ms `minecraft:ui.button.click`")
        assertContains(markdown, "java.lang.IllegalStateException: boom")
        assertContains(markdown, "Timings:\n- riichi: presentingTicks 12, sampledTicks 40")
        assertContains(markdown, "Replays:\n- `mahjongcraft:riichi` match 0: 120 transactions, sha256 `${"ab".repeat(32)}` ([replays/riichi-0.json](replays/riichi-0.json))")
        assertFalse(markdown.contains("## screens"))
    }

    /** 報告寫成 JSON 再讀回後內容相同，量測值一併保留；兩段伺服器測試以這個格式合併前後兩段的步驟。 */
    @Test
    fun `a report with timings round-trips through json`() {
        val step = AutotestStepResult(
            id = "first-match",
            status = AutotestStatus.PASSED,
            durationMillis = 10,
            checks = emptyList(),
            screenshots = emptyList(),
            sounds = emptyList(),
            error = null,
            timings = listOf(AutotestTiming("riichi", mapOf("sampledTicks" to 40L, "endedAtMillis" to 1_000L))),
            replays = listOf(AutotestReplayFingerprint("mahjongcraft:riichi", 0, 1, "ab".repeat(32), 120, "replays/riichi-0.json")),
        )
        val report = AutotestReport(
            target = "minecraft_v1.21.1_neoforge",
            runId = null,
            identity = null,
            evidence = null,
            client = null,
            shard = null,
            startedAt = "2026-12-02T10:00",
            durationMillis = 10,
            status = AutotestStatus.PASSED,
            notes = emptyList(),
            steps = listOf(step),
        )

        assertEquals(report, Json.decodeFromString<AutotestReport>(Json.encodeToString(report)))
    }
}
