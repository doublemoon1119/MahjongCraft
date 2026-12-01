package com.doublemoon1119.mahjongcraft.buildlogic

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File

/**
 * 啟動故障測試在執行目錄中的檔案，以及伺服器結束後的判定。
 *
 * 伺服器端由 debug 模組寫出報告，欄位名稱與 [Report] 相同。
 */
internal object AutotestStartupFault {
    /** 故障測試在執行目錄中的資料夾，放本輪識別碼與報告。 */
    const val OUTPUT_FOLDER: String = "autotest-startup-fault"

    /** 本輪識別碼的檔名。 */
    const val RUN_ID_FILE: String = "run-id.txt"

    /** 報告的檔名。 */
    const val REPORT_FILE: String = "report.json"

    /** 原版寫出崩潰報告的資料夾。 */
    const val CRASH_REPORT_FOLDER: String = "crash-reports"

    /** 注入的例外的完整類別名稱，崩潰報告的例外標頭應該出現它。 */
    const val INJECTED_EXCEPTION: String = "com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.autotest.AutotestInjectedStartupFailure"

    /** 注入的例外訊息，後面接本輪識別碼。 */
    const val INJECTED_MESSAGE: String = "Injected startup failure for autotest run "

    /** 例外鏈中原因的標頭前綴。 */
    private const val CAUSED_BY = "Caused by: "

    /** 讀報告時略過伺服器端多出的欄位。 */
    private val json = Json { ignoreUnknownKeys = true }

    /**
     * 伺服器寫出的證據。
     *
     * @property runId 本輪識別碼。
     * @property injected 是否已經注入失敗。
     * @property published 注入時執行環境是否已經發布。
     * @property removedAtStopping stopping 之後執行環境是否已經撤除。沒有 stopping 時為 null。
     * @property removedAtStopped stopped 之後執行環境是否已經撤除。沒有 stopped 時為 null。
     * @property started 伺服器是否意外進入 started。
     * @property errors 本 mod 記錄的錯誤。
     */
    @Serializable
    data class Report(
        val runId: String,
        val injected: Boolean,
        val published: Boolean,
        val removedAtStopping: Boolean?,
        val removedAtStopped: Boolean?,
        val started: Boolean,
        val errors: List<String>,
    )

    /**
     * 在伺服器程序結束後判定執行目錄中的證據。
     *
     * - 報告屬於本輪，而且已注入、注入時已發布。
     * - stopping 與 stopped 至少觸發一個，觸發的每一個之後執行環境都已撤除。啟動失敗時原版的關服流程可能在途中出錯，有的載入器因此
     *   不觸發 stopped。
     * - 伺服器沒有進入 started，本 mod 沒有記錄錯誤。
     * - 有一份崩潰報告的例外標頭（崩潰的例外本身，或它的 `Caused by:` 原因）正好是注入的例外與帶本輪識別碼的訊息。
     *
     * @param runDirectory 啟動故障測試的執行目錄。
     * @return 沒有通過的項目。全部通過時為空。
     */
    fun failures(runDirectory: File): List<String> {
        val output = runDirectory.resolve(OUTPUT_FOLDER)
        val runIdFile = output.resolve(RUN_ID_FILE)
        if (!runIdFile.isFile) return listOf("$runIdFile is missing; the run directory was not prepared")
        val runId = runIdFile.readText().trim()
        val reportFile = output.resolve(REPORT_FILE)
        if (!reportFile.isFile) return listOf("$reportFile is missing; the server never reached the injection")
        val report = json.decodeFromString(Report.serializer(), reportFile.readText())
        val crashReports = runDirectory.resolve(CRASH_REPORT_FOLDER).listFiles().orEmpty().filter { it.isFile }
        return buildList {
            if (report.runId != runId) add("The report belongs to run ${report.runId}, not $runId")
            if (!report.injected) add("The startup failure was not injected")
            if (!report.published) add("The world runtime was not published when the failure was injected")
            val observed = listOfNotNull(report.removedAtStopping, report.removedAtStopped)
            if (observed.isEmpty() || !observed.all { it }) {
                add("The world runtime was not removed (after stopping: ${report.removedAtStopping}, after stopped: ${report.removedAtStopped})")
            }
            if (report.started) add("The server started despite the injected failure")
            if (report.errors.isNotEmpty()) add("MahjongCraft logged errors: ${report.errors.joinToString(" | ")}")
            val expected = "$INJECTED_EXCEPTION: $INJECTED_MESSAGE$runId"
            if (crashReports.none { report -> report.readLines().any { it.trimStart().removePrefix(CAUSED_BY) == expected } }) {
                add("No crash report in ${runDirectory.resolve(CRASH_REPORT_FOLDER)} has the exception header \"$expected\"")
            }
        }
    }
}
