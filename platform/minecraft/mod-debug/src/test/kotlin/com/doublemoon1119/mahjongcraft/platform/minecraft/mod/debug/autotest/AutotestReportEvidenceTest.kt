package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.uuid.Uuid

/** 每場證據的 JSON 格式固定，分數依座位排列，回到原速的確認依模式與結束方式判定。 */
class AutotestReportEvidenceTest {
    /** 欄位名稱與列舉值的拼法固定，比對任務依這些名稱讀取。 */
    @Test
    fun `the evidence uses the fixed field names and value spellings`() {
        val window = AutotestWindowEvidence("w", "first-match", AutotestTickMode.ACCELERATED, AutotestWindowState.INTERRUPTED, "stop", 9, AutotestRestoreState.SHUTDOWN)
        val evidence = AutotestReportEvidence(
            schema = AutotestReportEvidence.SCHEMA,
            outcomes = listOf(AutotestOutcomeEvidence("mahjongcraft:riichi", 0, "m", "first-match", "COMPLETED", "mahjongcraft:schedule_completed", 4, listOf(1, 2, 3, 4))),
            aiSegments = listOf(AutotestAiSegmentEvidence("mahjongcraft:riichi", 1, "m", "start-shutdown", AutotestAiSegment.BEFORE_RESTART, 5, 0, 0, 0)),
            windows = listOf(element = window),
            arrivals = listOf(AutotestArrivalEvidence("mahjongcraft:riichi", 0, "m", "w", 9, 3, "Returned to its room")),
            replays = listOf(AutotestReplayEvidence("mahjongcraft:riichi", 0, "m", "first-match", 1, 12, "a".repeat(64), "replays/riichi-0.json")),
        )

        val encoded = Json.parseToJsonElement(Json.encodeToString(AutotestReportEvidence.serializer(), evidence)).jsonObject

        assertEquals(setOf("schema", "outcomes", "aiSegments", "windows", "arrivals", "replays"), encoded.keys)
        assertEquals(
            expected = setOf("rule", "ordinal", "matchId", "step", "completion", "reason", "round", "scores"),
            actual = encoded.getValue("outcomes").jsonArray.single().jsonObject.keys,
        )
        val segment = encoded.getValue("aiSegments").jsonArray.single().jsonObject
        assertEquals(
            expected = setOf("rule", "ordinal", "matchId", "step", "segment", "decided", "timedOut", "previousStillRunning", "strategyFailed"),
            actual = segment.keys,
        )
        assertEquals(JsonPrimitive("before-restart"), segment.getValue("segment"))
        val windowJson = encoded.getValue("windows").jsonArray.single().jsonObject
        assertEquals(setOf("windowId", "step", "mode", "state", "closeReason", "loopSamples", "restore"), windowJson.keys)
        assertEquals(listOf("accelerated", "interrupted", "shutdown"), listOf("mode", "state", "restore").map { (windowJson.getValue(it) as JsonPrimitive).content })
        assertEquals(
            expected = setOf("rule", "ordinal", "matchId", "windowId", "samplesWhileOpen", "fastArrivals", "closeReason"),
            actual = encoded.getValue("arrivals").jsonArray.single().jsonObject.keys,
        )
        assertEquals(
            expected = setOf("rule", "ordinal", "matchId", "step", "normalization", "transactionCount", "sha256", "file"),
            actual = encoded.getValue("replays").jsonArray.single().jsonObject.keys,
        )
        assertEquals(
            expected = listOf("whole", "before-restart", "after-restart"),
            actual = AutotestAiSegment.entries.map { (Json.encodeToJsonElement(AutotestAiSegment.serializer(), it) as JsonPrimitive).content },
        )
        assertEquals(
            expected = listOf("sampled", "shutdown", "unconfirmed", "none"),
            actual = AutotestRestoreState.entries.map { (Json.encodeToJsonElement(AutotestRestoreState.serializer(), it) as JsonPrimitive).content },
        )
        assertEquals(JsonArray(listOf(1, 2, 3, 4).map(::JsonPrimitive)), encoded.getValue("outcomes").jsonArray.single().jsonObject.getValue("scores"))
    }

    /**
     * 分數依開局座位順位排列，與輸入順序和名次無關：
     *
     * - 座位與名次清單的玩家不完全相同時沒有結果。
     * - 名次清單同一位玩家出現兩次時沒有結果，即使每個座位都對得到分數。
     * - 同一個座位順位或同一位玩家出現兩次時沒有結果。
     */
    @Test
    fun `scores follow the initial seat order and reject duplicates`() {
        val (east, south, west) = List(3) { Uuid.random() }
        val seats = listOf(2 to west, 0 to east, 1 to south)
        val standings = listOf(south to 30, west to 20, east to 10)

        assertEquals(listOf(10, 30, 20), seatOrderedScores(seats, standings))
        assertNull(seatOrderedScores(seats, standings.dropLast(1)), "A seat has no score")
        assertNull(seatOrderedScores(seats.drop(1), standings), "A score has no seat")
        assertNull(seatOrderedScores(seats, standings + (east to 99)), "A player has two standings")
        assertNull(seatOrderedScores(listOf(0 to east, 0 to south, 1 to west), standings), "Two players share a seat")
        assertNull(seatOrderedScores(listOf(0 to east, 1 to east, 2 to south), standings), "A player sits twice")
    }

    /** 只有要求加速、等待的一方結束、控制器改回成功而且之後以原速排程時才確認；中斷的為關服，原速與 sprint 試驗為沒有加速。 */
    @Test
    fun `a restore is sampled only after a successful accelerated window`() {
        val completed = AutotestWindowState.COMPLETED
        val accelerated = AutotestTickMode.ACCELERATED

        assertEquals(AutotestRestoreState.SAMPLED, AutotestRestoreState.of(accelerated, completed, controllerRestored = true, sampledNormal = true))
        assertEquals(AutotestRestoreState.UNCONFIRMED, AutotestRestoreState.of(accelerated, completed, controllerRestored = false, sampledNormal = true))
        assertEquals(AutotestRestoreState.UNCONFIRMED, AutotestRestoreState.of(accelerated, completed, controllerRestored = true, sampledNormal = false))
        assertEquals(
            expected = AutotestRestoreState.SHUTDOWN,
            actual = AutotestRestoreState.of(accelerated, AutotestWindowState.INTERRUPTED, controllerRestored = true, sampledNormal = true),
        )
        assertEquals(AutotestRestoreState.NONE, AutotestRestoreState.of(AutotestTickMode.NORMAL, completed, controllerRestored = false, sampledNormal = true))
        assertEquals(AutotestRestoreState.NONE, AutotestRestoreState.of(AutotestTickMode.SPRINT_TRIAL, AutotestWindowState.INTERRUPTED, controllerRestored = false, sampledNormal = false))
    }
}
