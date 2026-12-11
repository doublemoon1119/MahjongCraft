package com.doublemoon1119.mahjongcraft.buildlogic

import org.gradle.api.GradleException
import java.io.File
import java.time.Instant
import kotlin.io.path.createTempDirectory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** 驗證一輪自動測試的開始：拒絕上一輪仍在執行的遊戲，並換成新的清單。 */
class AutotestRunTest {
    /**
     * 上一輪某段記下的行程仍以相同的啟動時間存在時，不開始新的一輪，舊的紀錄保留。報告已寫完、遊戲還在關閉中的情況也一樣。
     */
    @Test
    fun `a previous phase whose process is still running blocks the new run`() = withManifest { manifest ->
        val current = ProcessHandle.current()
        for (state in listOf("running", AutotestRun.FINISHED)) {
            writeRecord(manifest, state = state, pid = current.pid(), processStart = current.info().startInstant().get())

            val failure = assertFailsWith<GradleException> { AutotestRun.start(manifest, runId = "next", startedAt = Instant.EPOCH) }

            assertTrue(failure.message.orEmpty().contains("pid ${current.pid()}"), failure.message)
            assertEquals("previous", AutotestRun.readRunId(manifest))
            assertTrue(AutotestRun.recordFile(manifest, RECORD).isFile)
        }
    }

    /** 記下的 PID 已被啟動時間不同的行程使用時，開始新的一輪並清掉舊的紀錄。 */
    @Test
    fun `a reused pid does not block the new run`() = withManifest { manifest ->
        val current = ProcessHandle.current()
        writeRecord(manifest, state = "running", pid = current.pid(), processStart = current.info().startInstant().get().minusSeconds(60))

        AutotestRun.start(manifest, runId = "next", startedAt = Instant.EPOCH)

        assertEquals("next", AutotestRun.readRunId(manifest))
        assertFalse(AutotestRun.recordFile(manifest, RECORD).exists())
    }

    /**
     * 在 [manifest] 旁寫一份 [RECORD] 的紀錄，清單的識別碼為 `previous`。
     *
     * @param manifest 清單檔。
     * @param state 進度。
     * @param pid 行程 PID。
     * @param processStart 行程啟動時間。
     */
    private fun writeRecord(manifest: File, state: String, pid: Long, processStart: Instant) {
        AutotestRun.writeAtomically(manifest, """{"runId": "previous", "startedAt": "2026-11-24T07:00:00Z"}""")
        AutotestRun.writeAtomically(
            AutotestRun.recordFile(manifest, RECORD),
            """
            {"runId": "previous", "target": "minecraft_test_fabric", "phase": "client", "pid": $pid, "processStart": "$processStart",
              "runDirectory": "run", "state": "$state", "reportFolder": null, "updatedAt": "2026-11-24T07:01:00Z"}
            """.trimIndent(),
        )
    }

    /**
     * 在暫存資料夾中的清單路徑執行，結束後刪除。
     *
     * @param body 測試內容。
     */
    private fun withManifest(body: (File) -> Unit) {
        val root = createTempDirectory("autotest-run").toFile()
        try {
            body(root.resolve("run/manifest.json"))
        } finally {
            root.deleteRecursively()
        }
    }

    private companion object {
        /** 測試用的紀錄名稱。 */
        const val RECORD = "minecraft_test_fabric-client"
    }
}
