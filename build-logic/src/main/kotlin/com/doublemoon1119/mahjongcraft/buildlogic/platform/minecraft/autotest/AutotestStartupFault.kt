package com.doublemoon1119.mahjongcraft.buildlogic.platform.minecraft.autotest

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
     * @property scopeId 注入時那一次開啟的 Koin scope ID。沒有發布時為 null。
     * @property cleanup 那一次開啟清理完成時的結果。沒有清理時為 null。
     * @property removedAtStopping stopping 之後執行環境是否已經撤除，只作診斷。沒有 stopping 時為 null。
     * @property removedAtStopped stopped 之後執行環境是否已經撤除，只作診斷。沒有 stopped 時為 null。
     * @property started 伺服器是否意外進入 started。
     * @property errors 本 mod 記錄的錯誤。
     */
    @Serializable
    data class Report(
        val runId: String,
        val injected: Boolean,
        val published: Boolean,
        val scopeId: String?,
        val cleanup: Cleanup?,
        val removedAtStopping: Boolean?,
        val removedAtStopped: Boolean?,
        val started: Boolean,
        val errors: List<String>,
    )

    /**
     * 注入的那一次開啟清理完成時的結果。
     *
     * @property removedFromHolder 清理時是否由它自己從發布槽撤除。
     * @property scopeRetained 清理後 Koin 是否仍保留這個 scope ID。
     * @property failures 清理中發生的失敗摘要。
     * @property lifecycleFailures 同一次生命週期處理中、清理之前已收集的失敗摘要，例如停止步驟的失敗。
     */
    @Serializable
    data class Cleanup(
        val removedFromHolder: Boolean,
        val scopeRetained: Boolean,
        val failures: List<String>,
        val lifecycleFailures: List<String>,
    )

    /**
     * 在伺服器程序結束後判定執行目錄中的證據。
     *
     * - 報告屬於本輪，而且已注入、注入時已發布並帶 scope ID。
     * - 同一個 scope 已經清理：清理時由它自己從發布槽撤除、Koin 不再保留這個 scope ID、清理與之前的停止處理都沒有失敗。
     *   stopping 與 stopped 時的撤除
     *   狀態只寫進失敗訊息作診斷。
     * - 伺服器沒有進入 started，本 mod 沒有記錄錯誤。
     * - 至少一份崩潰報告中有一行，去掉行首空白與可有可無的 `Caused by: ` 前綴後，正好是注入的例外與帶本輪識別碼的訊息。
     *
     * 讀取檔案或解析報告失敗時往外拋出。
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
            if (report.published && report.scopeId == null) add("The report has no scope ID for the published world runtime")
            val events = "after stopping: ${report.removedAtStopping}, after stopped: ${report.removedAtStopped}"
            val cleanup = report.cleanup
            if (cleanup == null) {
                add("The world runtime of scope ${report.scopeId} was not cleaned up ($events)")
            } else {
                if (!cleanup.removedFromHolder) add("The cleanup of scope ${report.scopeId} did not remove the world runtime from the holder ($events)")
                if (cleanup.scopeRetained) add("Koin still keeps scope ${report.scopeId} after the cleanup")
                if (cleanup.failures.isNotEmpty()) add("The cleanup of scope ${report.scopeId} failed: ${cleanup.failures.joinToString(" | ")}")
                if (cleanup.lifecycleFailures.isNotEmpty()) {
                    add("Stopping scope ${report.scopeId} failed before its cleanup: ${cleanup.lifecycleFailures.joinToString(" | ")}")
                }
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
