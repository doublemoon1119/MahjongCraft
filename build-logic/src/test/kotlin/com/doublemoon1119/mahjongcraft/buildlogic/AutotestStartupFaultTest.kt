package com.doublemoon1119.mahjongcraft.buildlogic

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

    /** 只觸發其中一個關服事件、而它之後執行環境已撤除時通過。 */
    @Test
    fun `removal after only one of the stop events passes`() = withRunDirectory { runDirectory ->
        writeEvidence(runDirectory, report = report(removedAtStopping = "true", removedAtStopped = "null"))
        assertEquals(emptyList(), AutotestStartupFault.failures(runDirectory))

        writeEvidence(runDirectory, report = report(removedAtStopping = "null", removedAtStopped = "true"))
        assertEquals(emptyList(), AutotestStartupFault.failures(runDirectory))
    }

    /** 兩個關服事件都沒有觸發時沒有通過。 */
    @Test
    fun `no stop event fails`() = withRunDirectory { runDirectory ->
        writeEvidence(runDirectory, report = report(removedAtStopping = "null", removedAtStopped = "null"))

        assertEquals(1, AutotestStartupFault.failures(runDirectory).size)
    }

    /** 報告屬於別的一輪、關服事件之後執行環境仍在或進入 started 時，各自列為沒有通過。 */
    @Test
    fun `evidence from another run or with a kept runtime fails`() = withRunDirectory { runDirectory ->
        writeEvidence(runDirectory, report = report(runId = "other-run", removedAtStopping = "false", started = true))

        val failures = AutotestStartupFault.failures(runDirectory)

        assertEquals(3, failures.size, failures.joinToString("\n"))
        assertTrue(failures.any { "other-run" in it })
        assertTrue(failures.any { "after stopping: false" in it })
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
     * @param removedAtStopping stopping 之後執行環境是否已經撤除，以 JSON 文字表示，`null` 表示沒有 stopping。
     * @param removedAtStopped stopped 之後執行環境是否已經撤除，以 JSON 文字表示，`null` 表示沒有 stopped。
     * @param started 伺服器是否進入 started。
     * @return 報告 JSON。
     */
    private fun report(runId: String = RUN_ID, removedAtStopping: String = "true", removedAtStopped: String = "true", started: Boolean = false): String =
        """{"runId":"$runId","injected":true,"published":true,"removedAtStopping":$removedAtStopping,""" +
            """"removedAtStopped":$removedAtStopped,"started":$started,"errors":[]}"""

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
    }
}
