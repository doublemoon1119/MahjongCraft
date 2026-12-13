package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest

import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals

/** 驗證用戶端證據在報告中的格式。 */
class AutotestClientEvidenceTest {
    /** 帶完整 `play` 證據的用戶端報告寫成 JSON 再讀回後內容相同。 */
    @Test
    fun `a client report with play evidence round-trips through json`() {
        val report = report(AutotestClientEvidence(schema = AutotestClientEvidence.SCHEMA, play = play()))

        assertEquals(report, Json.decodeFromString<AutotestReport>(Json.encodeToString(report)))
    }

    /** Markdown 列出有沒有 `play` 證據。 */
    @Test
    fun `markdown lists whether play evidence exists`() {
        val present = autotestReportMarkdown(
            report = report(AutotestClientEvidence(schema = AutotestClientEvidence.SCHEMA, play = play())),
        )
        val none = autotestReportMarkdown(
            report = report(AutotestClientEvidence(schema = AutotestClientEvidence.SCHEMA, play = null)),
        )

        assertContains(present, "- Client evidence: play present")
        assertContains(none, "- Client evidence: play none")
    }

    private fun report(client: AutotestClientEvidence) = AutotestReport(
        target = "minecraft_v1.21.1_fabric",
        runId = "run",
        identity = null,
        evidence = null,
        client = client,
        startedAt = "2026-12-13T10:00",
        durationMillis = 10,
        status = AutotestStatus.PASSED,
        notes = emptyList(),
        steps = emptyList(),
    )

    private fun play() = AutotestPlayEvidence(
        fixture = AutotestPlayFixture(
            name = "play-one-hand",
            version = 1,
            rule = "mahjongcraft:riichi",
            seats = 4,
            seed = "seed",
            strategies = listOf("a", "b", "c"),
        ),
        matchId = "match",
        checkpoints = listOf(
            AutotestPlayCheckpoint(name = "opening-held", round = 0, transaction = 0),
            AutotestPlayCheckpoint(name = "${AutotestPlayCheckpoint.LOCAL_DISCARD_PREFIX}1", round = 0, transaction = 5),
            AutotestPlayCheckpoint(name = "returned-to-room", round = null, transaction = null),
        ),
        replay = AutotestReplayFingerprint("mahjongcraft:riichi", 0, 1, "ab".repeat(32), 120, "replays/riichi-0.json"),
        settlement = AutotestPlaySettlement(kind = "exhaustive-draw", scores = listOf(25_000, 25_000, 25_000, 25_000)),
        matchResult = AutotestPlayMatchResult(reason = "completed", scores = listOf(25_000, 25_000, 25_000, 25_000)),
        audit = AutotestPlayAudit(violations = 0, authorizedRevision = 3),
        inputs = AutotestPlayInputs(rejectedActions = 0, rejectedControlUpdates = 0),
        discards = AutotestPlayDiscards(automatic = 17, player = 0, timeout = 0, offline = 0),
        ai = AutotestPlayAi(requests = 51, adopted = 51, notAdopted = 0, substituted = 0, failed = 0, superseded = 0, fixedActions = 60),
        sounds = AutotestPlaySounds(
            expected = 17,
            sent = 17,
            scheduleFailed = 0,
            expired = 0,
            entityRemoved = 0,
            queueReplaced = 0,
            notDelivered = 0,
            received = 17,
            missing = 0,
        ),
        lease = AutotestPlayLease(
            baselineIntervalNanos = 50_000_000,
            segments = listOf(
                element = AutotestPlayLeaseSegment(
                    sequence = 1,
                    gateOpen = true,
                    intervalNanos = 12_500_000,
                    serverApplied = true,
                    clientApplied = true,
                    zeroProgress = false,
                    serverFastArrivals = 400,
                    clientFastTicks = 400,
                    truncated = 0,
                    serverCompleted = 400,
                    clientCompleted = 400,
                ),
            ),
            restore = "restored",
            hooksFired = true,
            interference = null,
        ),
        phases = mapOf("playMillis" to 20_000L),
    )
}
