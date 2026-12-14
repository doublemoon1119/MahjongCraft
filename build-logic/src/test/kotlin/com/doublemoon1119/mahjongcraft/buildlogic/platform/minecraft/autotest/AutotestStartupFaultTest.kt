package com.doublemoon1119.mahjongcraft.buildlogic.platform.minecraft.autotest

import org.gradle.testfixtures.ProjectBuilder
import java.io.File
import kotlin.io.path.createTempDirectory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** 驗證啟動故障測試的執行目錄準備，以及伺服器結束後依證據的判定。 */
class AutotestStartupFaultTest {
    /** 準備時刪掉上次的世界、崩潰報告與故障測試資料夾，寫入伺服器設定與新的本輪識別碼。 */
    @Test
    fun `prepare resets the run directory and writes a new run identifier`() = withRunDirectory { runDirectory ->
        runDirectory.resolve("${PrepareAutotestServerTask.LEVEL_NAME}/level.dat").write("old")
        runDirectory.resolve("${AutotestStartupFault.CRASH_REPORT_FOLDER}/crash.txt").write("old")
        runDirectory.resolve("${AutotestStartupFault.OUTPUT_FOLDER}/${AutotestStartupFault.REPORT_FILE}").write("old")
        runDirectory.resolve("${AutotestStartupFault.OUTPUT_FOLDER}/${AutotestStartupFault.RUN_ID_FILE}").write("old-run")
        val project = ProjectBuilder.builder().withProjectDir(runDirectory.parentFile).build()
        val task = project.tasks.register("prepareAutotestStartupFault", PrepareAutotestStartupFaultTask::class.java) {
            this.runDirectory.set(runDirectory)
            port.set(25699)
        }.get()

        task.prepare()

        assertFalse(runDirectory.resolve(PrepareAutotestServerTask.LEVEL_NAME).exists(), "The previous world must be deleted")
        assertFalse(runDirectory.resolve(AutotestStartupFault.CRASH_REPORT_FOLDER).exists(), "Earlier crash reports must be deleted")
        assertFalse(runDirectory.resolve("${AutotestStartupFault.OUTPUT_FOLDER}/${AutotestStartupFault.REPORT_FILE}").exists())
        val runId = runDirectory.resolve("${AutotestStartupFault.OUTPUT_FOLDER}/${AutotestStartupFault.RUN_ID_FILE}").readText()
        assertTrue(runId.isNotBlank() && runId != "old-run", runId)
        assertTrue("server-port=25699" in runDirectory.resolve("server.properties").readText())
        assertTrue("eula=true" in runDirectory.resolve("eula.txt").readText())
    }

    /** 本輪的報告與崩潰報告都符合時通過。 */
    @Test
    fun `matching evidence passes`() = withRunDirectory { runDirectory ->
        writeEvidence(runDirectory, report = report())

        assertEquals(emptyList(), AutotestStartupFault.failures(runDirectory))
    }

    /** 判定只看同一個 scope 的清理結果；關服事件時的撤除狀態只作診斷，沒有觸發也不影響。 */
    @Test
    fun `the cleanup result decides regardless of the stop events`() = withRunDirectory { runDirectory ->
        writeEvidence(runDirectory, report = report(removedAtStopping = "null", removedAtStopped = "null"))

        assertEquals(emptyList(), AutotestStartupFault.failures(runDirectory))
    }

    /** 沒有清理結果時沒有通過，訊息帶關服事件時的撤除狀態。 */
    @Test
    fun `a missing cleanup fails`() = withRunDirectory { runDirectory ->
        writeEvidence(runDirectory, report = report(cleanup = "null", removedAtStopping = "false"))

        val failures = AutotestStartupFault.failures(runDirectory)

        assertEquals(1, failures.size, failures.joinToString("\n"))
        assertTrue("after stopping: false" in failures.single(), failures.single())
    }

    /** 清理沒有從發布槽撤除、Koin 仍保留 scope 或清理失敗時，各自列為沒有通過。 */
    @Test
    fun `an incomplete cleanup fails`() = withRunDirectory { runDirectory ->
        writeEvidence(
            runDirectory,
            report = report(
                cleanup = """{"removedFromHolder":false,"scopeRetained":true,"failures":["IllegalStateException: close failed"],""" +
                    """"lifecycleFailures":["IllegalStateException: stop step failed"]}""",
            ),
        )

        val failures = AutotestStartupFault.failures(runDirectory)

        assertEquals(4, failures.size, failures.joinToString("\n"))
        assertTrue(failures.any { "stop step failed" in it })
        assertTrue(failures.any { "holder" in it })
        assertTrue(failures.any { "still keeps scope" in it })
        assertTrue(failures.any { "close failed" in it })
    }

    /** 報告屬於別的一輪或進入 started 時，各自列為沒有通過。 */
    @Test
    fun `evidence from another run or a started server fails`() = withRunDirectory { runDirectory ->
        writeEvidence(runDirectory, report = report(runId = "other-run", started = true))

        val failures = AutotestStartupFault.failures(runDirectory)

        assertEquals(2, failures.size, failures.joinToString("\n"))
        assertTrue(failures.any { "other-run" in it })
        assertTrue(failures.any { "started" in it })
    }

    /** 注入的例外是崩潰的原因時通過。 */
    @Test
    fun `an injected exception reported as the cause passes`() = withRunDirectory { runDirectory ->
        writeEvidence(runDirectory, report = report(), crashReport = "java.lang.RuntimeException: wrapped\n\tat Example.run\nCaused by: $INJECTED_HEADER")

        assertEquals(emptyList(), AutotestStartupFault.failures(runDirectory))
    }

    /** 崩潰報告的原因是其他例外時，即使別處出現注入的類別名稱與本輪識別碼，或注入的例外只是附帶的例外，都沒有通過。 */
    @Test
    fun `a crash report from another cause fails`() = withRunDirectory { runDirectory ->
        val scattered = "java.lang.IllegalStateException: something else\nDetails: ${AutotestStartupFault.INJECTED_EXCEPTION}\nRun: $RUN_ID"
        val suppressed = "java.lang.IllegalStateException: something else\n\tSuppressed: $INJECTED_HEADER"
        listOf("java.lang.IllegalStateException: something else", scattered, suppressed).forEach { crashReport ->
            writeEvidence(runDirectory, report = report(), crashReport = crashReport)

            assertEquals(1, AutotestStartupFault.failures(runDirectory).size, crashReport)
        }
    }

    /** 伺服器沒有寫出報告時沒有通過。 */
    @Test
    fun `a missing report fails`() = withRunDirectory { runDirectory ->
        runDirectory.resolve("${AutotestStartupFault.OUTPUT_FOLDER}/${AutotestStartupFault.RUN_ID_FILE}").write(RUN_ID)

        assertEquals(1, AutotestStartupFault.failures(runDirectory).size)
    }

    /**
     * 寫出一份本輪識別碼、報告與崩潰報告。
     *
     * @param runDirectory 執行目錄。
     * @param report 報告的 JSON。
     * @param crashReport 崩潰報告的內容。
     */
    private fun writeEvidence(
        runDirectory: File,
        report: String,
        crashReport: String = "Description: Exception in server tick loop\n\n$INJECTED_HEADER\n\tat Example.run",
    ) {
        runDirectory.resolve("${AutotestStartupFault.OUTPUT_FOLDER}/${AutotestStartupFault.RUN_ID_FILE}").write(RUN_ID)
        runDirectory.resolve("${AutotestStartupFault.OUTPUT_FOLDER}/${AutotestStartupFault.REPORT_FILE}").write(report)
        runDirectory.resolve("${AutotestStartupFault.CRASH_REPORT_FOLDER}/crash-server.txt").write(crashReport)
    }

    /**
     * 伺服器寫出的報告 JSON。
     *
     * @param runId 本輪識別碼。
     * @param cleanup 清理結果，以 JSON 文字表示，`null` 表示沒有清理。
     * @param removedAtStopping stopping 之後執行環境是否已經撤除，以 JSON 文字表示，`null` 表示沒有 stopping。
     * @param removedAtStopped stopped 之後執行環境是否已經撤除，以 JSON 文字表示，`null` 表示沒有 stopped。
     * @param started 伺服器是否進入 started。
     * @return 報告 JSON。
     */
    private fun report(
        runId: String = RUN_ID,
        cleanup: String = COMPLETE_CLEANUP,
        removedAtStopping: String = "true",
        removedAtStopped: String = "true",
        started: Boolean = false,
    ): String = """{"runId":"$runId","injected":true,"published":true,"scopeId":"world-test","cleanup":$cleanup,""" +
        """"removedAtStopping":$removedAtStopping,"removedAtStopped":$removedAtStopped,"started":$started,"errors":[]}"""

    /**
     * 在暫時的執行目錄中執行 [block]，結束後刪除。
     *
     * @param block 使用執行目錄的內容。
     */
    private fun withRunDirectory(block: (File) -> Unit) {
        val root = createTempDirectory("autotest-startup-fault").toFile()
        try {
            block(root.resolve("run/autotest-startup-fault").apply { mkdirs() })
        } finally {
            root.deleteRecursively()
        }
    }

    /**
     * 建立上層資料夾並寫入文字。
     *
     * @param text 檔案內容。
     */
    private fun File.write(text: String) {
        parentFile.mkdirs()
        writeText(text)
    }

    private companion object {
        /** 測試用的本輪識別碼。 */
        const val RUN_ID = "run-1"

        /** 本輪注入的例外標頭。 */
        const val INJECTED_HEADER = "${AutotestStartupFault.INJECTED_EXCEPTION}: ${AutotestStartupFault.INJECTED_MESSAGE}$RUN_ID"

        /** 撤除、Koin 不再保留且沒有失敗的清理結果 JSON。 */
        const val COMPLETE_CLEANUP = """{"removedFromHolder":true,"scopeRetained":false,"failures":[],"lifecycleFailures":[]}"""
    }
}
