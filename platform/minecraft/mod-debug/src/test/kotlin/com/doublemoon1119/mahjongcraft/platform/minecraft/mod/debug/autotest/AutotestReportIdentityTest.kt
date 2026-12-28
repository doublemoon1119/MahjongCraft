package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** 固定報告執行身分與這一輪清單的 JSON 格式，比對工具與 Gradle 都依這些欄位名稱與值讀寫。 */
class AutotestReportIdentityTest {
    /** 執行身分的欄位名稱與列舉值的拼法固定，取不到版本時寫成 null 與 `unknown`。 */
    @Test
    fun `the identity uses the fixed field names and value spellings`() {
        val identity = AutotestReportIdentity(
            schema = AutotestReportIdentity.SCHEMA,
            runId = "run",
            target = "minecraft_v1.21.1_fabric",
            revision = null,
            worktree = AutotestWorktreeState.UNKNOWN,
            scenario = "server-matches",
            scenarioVersion = 1,
            phase = "resume",
            tickMode = AutotestTickMode.SPRINT_TRIAL,
            handoffId = "handoff",
        )

        val encoded = Json.parseToJsonElement(Json.encodeToString(AutotestReportIdentity.serializer(), identity)).jsonObject

        assertEquals(
            expected = JsonObject(
                content = mapOf(
                    "schema" to JsonPrimitive(1),
                    "runId" to JsonPrimitive("run"),
                    "target" to JsonPrimitive("minecraft_v1.21.1_fabric"),
                    "revision" to JsonPrimitive(null as String?),
                    "worktree" to JsonPrimitive("unknown"),
                    "scenario" to JsonPrimitive("server-matches"),
                    "scenarioVersion" to JsonPrimitive(1),
                    "phase" to JsonPrimitive("resume"),
                    "tickMode" to JsonPrimitive("sprint-trial"),
                    "handoffId" to JsonPrimitive("handoff"),
                ),
            ),
            actual = encoded,
        )
        assertEquals(
            expected = listOf("clean", "modified", "unknown"),
            actual = AutotestWorktreeState.entries.map { Json.encodeToString(AutotestWorktreeState.serializer(), it).trim('"') },
        )
        assertEquals(
            expected = listOf("normal", "accelerated", "sprint-trial"),
            actual = AutotestTickMode.entries.map { Json.encodeToString(AutotestTickMode.serializer(), it).trim('"') },
        )
    }

    /** 遊戲讀得懂 Gradle 寫的清單，包括取不到版本時的 null。 */
    @Test
    fun `the game reads the manifest written by Gradle`() {
        val clean = """{"runId":"run","startedAt":"2026-12-12T15:22:33Z","revision":"${"a".repeat(40)}","worktree":"clean"}"""
        val unknown = """{"runId":"run","startedAt":"2026-12-12T15:22:33Z","revision":null,"worktree":"unknown"}"""

        assertEquals(
            expected = AutotestRunManifest(runId = "run", startedAt = "2026-12-12T15:22:33Z", revision = "a".repeat(40), worktree = AutotestWorktreeState.CLEAN),
            actual = Json.decodeFromString(AutotestRunManifest.serializer(), clean),
        )
        assertEquals(
            expected = AutotestRunManifest(runId = "run", startedAt = "2026-12-12T15:22:33Z", revision = null, worktree = AutotestWorktreeState.UNKNOWN),
            actual = Json.decodeFromString(AutotestRunManifest.serializer(), unknown),
        )
    }

    /** 報告的 Markdown 以 JSON 的拼法列出執行身分。 */
    @Test
    fun `the markdown lists the identity with the JSON spellings`() {
        val report = AutotestReport(
            target = "minecraft_v1.21.1_fabric",
            runId = "run",
            identity = AutotestReportIdentity(
                schema = AutotestReportIdentity.SCHEMA,
                runId = "run",
                target = "minecraft_v1.21.1_fabric",
                revision = null,
                worktree = AutotestWorktreeState.UNKNOWN,
                scenario = "server-matches",
                scenarioVersion = 1,
                phase = "start",
                tickMode = AutotestTickMode.SPRINT_TRIAL,
                handoffId = null,
            ),
            evidence = null,
            client = null,
            shard = null,
            startedAt = "2026-12-12T23:22",
            durationMillis = 10,
            status = AutotestStatus.ABORTED,
            notes = emptyList(),
            steps = emptyList(),
        )

        val markdown = autotestReportMarkdown(report)

        assertTrue(
            actual = markdown.contains(
                other = "- Identity: run run, revision unknown (unknown), scenario server-matches v1, phase start, tick mode sprint-trial, handoff none",
            ),
            message = markdown,
        )
    }
}
