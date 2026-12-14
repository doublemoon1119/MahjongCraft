package com.doublemoon1119.mahjongcraft.buildlogic.platform.minecraft.autotest

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.provider.MapProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.Internal
import org.gradle.api.tasks.TaskAction
import org.gradle.work.DisableCachingByDefault
import java.io.File
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/**
 * 總任務 `autotest` 與 [AUTOTEST_SERVER_TASK] 的總報告。
 *
 * - 依這一輪的清單（[manifestFile]）與各報告結束那一段的紀錄（[endRecords]）找到這一輪的報告，彙整成一份 Markdown。
 * - 紀錄或報告不屬於這一輪、或那一段沒有寫完報告時，記為沒有報告並寫明原因。
 * - 任何報告不是通過，或有目標沒有報告時，讓建置失敗。
 * - [endRecords] 為空時不視為失敗，總報告寫明沒有要執行的測試。
 * - 總報告寫在 [outputRoot] 底下以開始時間命名的資料夾，只保留最近 [keep] 份。Markdown 之外另寫 `summary.json`，供 CI 的
 *   收集程式判斷這一輪的報告是否齊全；兩者都以暫存檔整個取代，`summary.json` 最後寫。
 * - 每份報告複製到總報告資料夾中以報告名稱命名的子資料夾（[AutotestSummary.folderName]），總報告以相對路徑連過去。
 * - [diagnosticRoots] 中這次執行期間修改過的檔案複製到同一個子資料夾，沒有報告的目標也一樣。
 * - 複製報告或診斷檔案失敗時仍寫出總報告，失敗列在提醒事項中；判定只依讀到的報告。
 *
 * @property endRecords 報告名稱對結束那個測試的那一段的紀錄名稱（[AutotestRun.recordName]）。
 * @property diagnosticRoots 報告名稱對診斷資料夾的絕對路徑，例如遊戲的紀錄檔資料夾。
 * @property startFile 總任務開始時記下開始時間的檔案。
 * @property manifestFile 這一輪的清單。
 * @property outputRoot 總報告的根資料夾。
 * @property keep 保留最近幾份總報告。
 */
@DisableCachingByDefault(because = "Summarizes reports written by game runs")
abstract class AutotestSummaryTask : DefaultTask() {
    @get:Internal
    abstract val endRecords: MapProperty<String, String>

    @get:Internal
    abstract val diagnosticRoots: MapProperty<String, String>

    @get:Internal
    abstract val startFile: RegularFileProperty

    @get:Internal
    abstract val manifestFile: RegularFileProperty

    @get:Internal
    abstract val outputRoot: DirectoryProperty

    @get:Internal
    abstract val keep: Property<Int>

    /** 寫出總報告。有任何報告不是通過，或有目標沒有報告時，讓建置失敗。 */
    @TaskAction
    fun summarize() {
        val startedAt = startFile.get().asFile.readText().trim()
        val manifest = manifestFile.get().asFile
        val runId = AutotestRun.readRunId(manifest)
        val results = endRecords.get().toSortedMap().map { (label, record) ->
            AutotestSummary.read(label = label, recordName = record, manifest = manifest, runId = runId)
        }
        val root = outputRoot.get().asFile
        val output = root.resolve(startedAt).apply { mkdirs() }
        val copyFailures = results.mapNotNull { entry ->
            entry.report?.let { report ->
                runCatching { report.copyRecursively(output.resolve(AutotestSummary.folderName(entry.label)), overwrite = true) }
                    .exceptionOrNull()?.let { "Copying the report of ${entry.label} failed: $it" }
            }
        } + diagnosticRoots.get().mapNotNull { (label, directory) ->
            runCatching { AutotestSummary.copyDiagnostics(File(directory), output.resolve(AutotestSummary.folderName(label)), startedAt) }
                .exceptionOrNull()?.let { "Copying the diagnostics of $label failed: $it" }
        }
        copyFailures.forEach { logger.warn(it) }
        val summary = output.resolve("summary.md")
        val markdown = AutotestSummary.markdown(startedAt = startedAt, runId = runId, entries = results, extraNotes = copyFailures)
        AutotestRun.writeAtomically(summary, markdown)
        AutotestRun.writeAtomically(output.resolve("summary.json"), AutotestSummary.json(startedAt = startedAt, runId = runId, entries = results))
        root.listFiles().orEmpty().filter { it.isDirectory && AutotestSummary.isReportFolder(it.name) }
            .sortedByDescending { it.name }
            .drop(keep.get())
            .forEach(File::deleteRecursively)
        logger.lifecycle("Automated test summary: {}", summary.absolutePath)
        val failed = results.filter { it.status != PASSED }
        if (failed.isNotEmpty()) {
            throw GradleException("Automated tests did not pass: ${failed.joinToString { "${it.label} ${it.status}" }}. See ${summary.absolutePath}")
        }
    }

    private companion object {
        /** 報告通過的結果。 */
        const val PASSED = "passed"
    }
}

/**
 * 總報告中的一份報告。
 *
 * @property label 報告名稱，例如 `minecraft_v1.20.1_fabric client`。
 * @property status 結果：報告的整體結果，或沒有這次的報告時為 `missing`。
 * @property report 模組寫出的報告資料夾。沒有這次的報告時為 null。
 * @property notes 報告中的提醒事項。
 * @property failures 未通過的步驟與檢查。
 * @property timings 各步驟的量測值（耗時、次數與時刻），每行一組，依步驟順序。沒有量測時為空。
 */
internal data class AutotestSummaryEntry(
    val label: String,
    val status: String,
    val report: File?,
    val notes: List<String>,
    val failures: List<String>,
    val timings: List<String>,
)

/** 讀取各目標的報告並寫成總報告。 */
internal object AutotestSummary {
    /** 報告與總報告資料夾名稱的格式，與開始時間相同。 */
    private val FOLDER_NAME = Regex("""\d{4}-\d{2}-\d{2}_\d{2}-\d{2}-\d{2}""")

    /** 報告的整體結果可能的值。 */
    private val REPORT_STATUSES = setOf("passed", "failed", "skipped", "aborted")

    /** 沒有這次報告時的結果。 */
    const val MISSING: String = "missing"

    /** 所選目標沒有任何要彙整的自動測試時，總報告中的說明。 */
    const val NOTHING_TO_RUN: String = "The selected targets have no automated tests to run."

    /** 報告與總報告資料夾名稱的時間格式。 */
    private val FOLDER_TIME: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd_HH-mm-ss")

    /** 報告名稱中要換成 `-` 的連續空白。 */
    private val LABEL_WHITESPACE = Regex("""\s+""")

    /**
     * 一份報告在總報告資料夾中的子資料夾名稱：報告名稱中的空白改成 `-`，例如 `minecraft_v1.20.1_fabric-server`。
     *
     * @param label 報告名稱。
     * @return 子資料夾名稱。
     */
    fun folderName(label: String): String = label.trim().replace(LABEL_WHITESPACE, "-")

    /**
     * 把診斷資料夾中這次執行期間修改過的檔案複製到目的資料夾，保留診斷資料夾自己的名稱與內部結構。
     *
     * - 例如紀錄檔資料夾 `logs` 複製成目的資料夾下的 `logs`。
     * - 比 [startedAt] 早的檔案是先前執行留下的，不複製。
     * - 診斷資料夾不存在時不做任何事。
     *
     * @param source 診斷資料夾。
     * @param destination 目的資料夾。
     * @param startedAt 總任務開始的時間，與報告資料夾名稱相同的格式。
     */
    fun copyDiagnostics(source: File, destination: File, startedAt: String) {
        if (!source.isDirectory) return
        val startMillis = LocalDateTime.parse(startedAt, FOLDER_TIME).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        source.walkTopDown().filter { it.isFile && it.lastModified() >= startMillis }.forEach { file ->
            file.copyTo(destination.resolve(source.name).resolve(file.relativeTo(source)), overwrite = true)
        }
    }

    /**
     * 名稱是否是報告時間格式的資料夾。
     *
     * @param name 資料夾名稱。
     * @return 符合時為 true。
     */
    fun isReportFolder(name: String): Boolean = FOLDER_NAME.matches(name)

    /**
     * 讀取一個目標在這一輪的報告。
     *
     * - 依結束那個測試的那一段的紀錄找到報告資料夾。
     * - 紀錄屬於別輪或別的模組與段、那一段沒有寫完報告、報告不存在或屬於別輪時，記為沒有報告並寫明原因。
     *
     * @param label 報告名稱。
     * @param recordName 結束那個測試的那一段的紀錄名稱。
     * @param manifest 這一輪的清單。
     * @param runId 這一輪的識別碼。清單不存在或無法解讀時為 null。
     * @return 總報告中的一份報告。
     */
    fun read(label: String, recordName: String, manifest: File, runId: String?): AutotestSummaryEntry {
        val missing = { reason: String -> AutotestSummaryEntry(label, MISSING, null, emptyList(), listOf(reason), emptyList()) }
        if (runId == null) return missing("This run has no readable manifest at $manifest")
        val recordFile = AutotestRun.recordFile(manifest, recordName)
        val record = AutotestRun.readRecord(recordFile) ?: return missing("No readable record of this run at $recordFile")
        if (record.runId != runId) return missing("The record at $recordFile belongs to run ${record.runId}")
        if (AutotestRun.recordName(record.target, record.phase) != recordName) return missing("The record at $recordFile is for ${record.target} ${record.phase}")
        if (record.state != AutotestRun.FINISHED) {
            return missing("${record.target} ${record.phase} stopped before its report was written (last state ${record.state}, pid ${record.pid})")
        }
        val folder = record.reportFolder?.let(::File) ?: return missing("The record at $recordFile has no report folder")
        val reportRoot = File(record.runDirectory, "autotest")
        val inRoot = runCatching { folder.canonicalFile.parentFile == reportRoot.canonicalFile }.getOrDefault(false)
        if (!reportRoot.isAbsolute || !inRoot) return missing("The report folder $folder is not in $reportRoot")
        val reportFile = folder.resolve("report.json").takeIf(File::isFile) ?: return missing("No report.json in $folder")
        if (!folder.resolve("report.md").isFile) return missing("No report.md in $folder")
        val report = runCatching { Json.parseToJsonElement(reportFile.readText()).jsonObject }.getOrNull()
            ?: return missing("The report $reportFile cannot be read")
        if ((report["runId"] as? JsonPrimitive)?.takeIf { it.isString }?.content != runId) return missing("The report $reportFile belongs to another run")
        if ((report["target"] as? JsonPrimitive)?.content != record.target) return missing("The report $reportFile is not for ${record.target}")
        return runCatching { readReport(label = label, folder = folder, report = report) }
            .getOrElse { missing("The report $reportFile is malformed: $it") }
    }

    /**
     * 讀出已確認屬於這一輪的報告的結果、提醒事項、未通過的檢查與量測值。
     *
     * @param label 報告名稱。
     * @param folder 報告資料夾。
     * @param report 報告內容。
     * @return 總報告中的一份報告。
     * @throws NoSuchElementException 報告缺少欄位時拋出。
     * @throws IllegalArgumentException 欄位型別不符，或整體結果不是已知的值時拋出。
     */
    private fun readReport(label: String, folder: File, report: JsonObject): AutotestSummaryEntry {
        val failures = report.getValue("steps").jsonArray.map { it.jsonObject }.flatMap { step ->
            val id = step.string("id")
            val stepStatus = step.string("status")
            val checks = step.getValue("checks").jsonArray.map { it.jsonObject }.filterNot { it.getValue("passed").jsonPrimitive.boolean }
                .map { check -> "$id: ${check.string("name")}" + (check["detail"] as? JsonPrimitive)?.takeIf { it.isString }?.content?.let { " - $it" }.orEmpty() }
            when {
                checks.isNotEmpty() -> checks
                stepStatus == "failed" || stepStatus == "aborted" -> listOf("$id: $stepStatus")
                else -> emptyList()
            }
        }
        val notes = (report["notes"] as? JsonArray).orEmpty().map { it.jsonPrimitive.content }
        val timings = report.getValue("steps").jsonArray.map { it.jsonObject }.flatMap { step ->
            (step["timings"] as? JsonArray).orEmpty().map { it.jsonObject }.map { timing ->
                val values = timing.getValue("values").jsonObject.entries.joinToString { (key, value) -> "$key ${value.jsonPrimitive.content}" }
                "${step.string("id")} / ${timing.string("name")}: $values"
            }
        }
        val status = requireNotNull((report["status"] as? JsonPrimitive)?.takeIf { it.isString }?.content?.takeIf { it in REPORT_STATUSES }) {
            "unknown status ${report["status"]}"
        }
        return AutotestSummaryEntry(label, status, folder, notes, failures, timings)
    }

    /**
     * 總報告的 Markdown：每份報告的結果與連結，接著列出提醒事項、未通過的檢查與各報告的量測值。
     *
     * - 連結是相對於總報告的路徑，指向收在 [folderName] 子資料夾中的報告。
     * - 沒有任何報告要彙整時寫明沒有要執行的測試。
     *
     * @param startedAt 總任務開始的時間。
     * @param runId 這一輪的識別碼。沒有清單時為 null。
     * @param entries 各份報告。
     * @param extraNotes 報告以外的提醒事項，例如複製診斷檔案失敗。
     * @return Markdown 文字。
     */
    fun markdown(startedAt: String, runId: String?, entries: List<AutotestSummaryEntry>, extraNotes: List<String> = emptyList()): String = buildString {
        appendLine("# Automated test summary")
        appendLine()
        appendLine("- Started: $startedAt")
        appendLine("- Run: ${runId ?: "no manifest"}")
        appendLine("- Result: ${if (entries.all { it.status == "passed" }) "PASSED" else "FAILED"}")
        appendLine()
        if (entries.isEmpty()) appendLine("- $NOTHING_TO_RUN")
        entries.forEach { entry ->
            val link = entry.report?.let { " ([report](${folderName(entry.label)}/report.md))" }.orEmpty()
            appendLine("- ${entry.status.uppercase()} ${entry.label}$link")
        }
        (entries.flatMap { it.notes } + extraNotes).distinct().takeIf { it.isNotEmpty() }?.let { notes ->
            appendLine()
            appendLine("## Notes")
            appendLine()
            notes.forEach { appendLine("- $it") }
        }
        entries.filter { it.failures.isNotEmpty() }.forEach { entry ->
            appendLine()
            appendLine("## ${entry.label}: ${entry.status.uppercase()}")
            appendLine()
            entry.failures.forEach { appendLine("- [ ] $it") }
        }
        entries.filter { it.timings.isNotEmpty() }.forEach { entry ->
            appendLine()
            appendLine("## ${entry.label}: timings")
            appendLine()
            entry.timings.forEach { appendLine("- $it") }
        }
    }

    /**
     * 供 CI 收集程式讀的總報告：這一輪的識別碼、報告是否齊全、是否全部通過，以及每份報告的結果與沒有報告的原因。
     *
     * @param startedAt 總任務開始的時間。
     * @param runId 這一輪的識別碼。沒有清單時為 null。
     * @param entries 各份報告。
     * @return JSON 文字。
     */
    fun json(startedAt: String, runId: String?, entries: List<AutotestSummaryEntry>): String = buildJsonObject {
        put("runId", JsonPrimitive(runId))
        put("startedAt", JsonPrimitive(startedAt))
        put("complete", JsonPrimitive(entries.none { it.status == MISSING }))
        put("passed", JsonPrimitive(entries.all { it.status == "passed" }))
        put(
            "entries",
            JsonArray(
                entries.map { entry ->
                    buildJsonObject {
                        put("label", JsonPrimitive(entry.label))
                        put("status", JsonPrimitive(entry.status))
                        put("reason", JsonPrimitive(entry.failures.singleOrNull().takeIf { entry.status == MISSING }))
                    }
                },
            ),
        )
    }.toString()

    /**
     * 物件中的文字欄位。
     *
     * @receiver JSON 物件。
     * @param key 欄位名稱。
     * @return 欄位的文字。
     */
    private fun JsonObject.string(key: String): String = getValue(key).jsonPrimitive.content
}
