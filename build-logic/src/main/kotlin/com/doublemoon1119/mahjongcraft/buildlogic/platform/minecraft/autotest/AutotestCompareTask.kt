package com.doublemoon1119.mahjongcraft.buildlogic.platform.minecraft.autotest

import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.provider.ListProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.Internal
import org.gradle.api.tasks.TaskAction
import org.gradle.work.DisableCachingByDefault
import java.io.File
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

/**
 * 比對兩邊的自動測試報告，不執行遊戲。[kind] 為 `server` 時比對伺服器報告（[AutotestComparison]），為 `client` 時比對用戶端
 * 報告（[AutotestClientComparison]）。
 *
 * - 應比對的目標是目標目錄中每個有載入器的目標（[autotestServerTargets]）；有 [declaredTargets] 時只比對其中宣告的目標，
 *   沒有涵蓋全部目標時結果標明是部分範圍。伺服器報告的步驟與每場證據的預期來自情境定義檔。
 * - 有 [revision] 時，兩邊的報告都必須測這個提交。
 * - 每邊以逗號分隔各輪的識別碼；每一輪只測一個目標，每個應比對的目標各一輪。
 * - 模式為兩個以逗號分隔的值，依序是 A 邊與 B 邊預期的刻模式，例如 `normal,accelerated`。
 * - 結果寫在 [outputRoot] 底下每次不同的資料夾（`<時間>-<A 的第一輪前綴>-<B 的第一輪前綴>`），有 `compare.md` 與
 *   `compare.json`；任務開始後才發現的輸入問題或驗證失敗也寫。沒有通過時讓建置失敗。
 *
 * @property kind 報告的種類，`server` 或 `client`；沒有設定時為 `server`。
 * @property runsA A 邊各輪的識別碼，以逗號分隔。
 * @property runsB B 邊各輪的識別碼，以逗號分隔。
 * @property modes 兩邊預期的刻模式，以逗號分隔。
 * @property targets 目標目錄中有自動測試的目標，依目錄順序；範圍內的第一個是跨目標比對的基準。
 * @property declaredTargets 只比對這些目標（目錄的識別碼，以逗號分隔）；沒有時比對全部。
 * @property revision 兩邊都必須測的完整提交；沒有時只要求兩邊相同。
 * @property scenarioFile 伺服器報告的情境定義檔；比對用戶端報告時不讀。
 * @property summaryRoot 總報告的根資料夾。
 * @property outputRoot 比對結果的根資料夾。
 */
@DisableCachingByDefault(because = "Compares reports written by earlier game runs")
abstract class AutotestCompareTask : DefaultTask() {
    @get:Internal
    abstract val kind: Property<String>

    init {
        kind.convention(KIND_SERVER)
    }

    @get:Internal
    abstract val runsA: Property<String>

    @get:Internal
    abstract val runsB: Property<String>

    @get:Internal
    abstract val modes: Property<String>

    @get:Internal
    abstract val targets: ListProperty<AutotestServerTarget>

    @get:Internal
    abstract val declaredTargets: Property<String>

    @get:Internal
    abstract val revision: Property<String>

    @get:Internal
    abstract val scenarioFile: RegularFileProperty

    @get:Internal
    abstract val summaryRoot: DirectoryProperty

    @get:Internal
    abstract val outputRoot: DirectoryProperty

    /** 比對並寫出結果；沒有通過時讓建置失敗。 */
    @TaskAction
    fun compare() {
        // 先建立結果資料夾：輸入有問題時也寫出結果檔。
        val output = uniqueFolder(outputRoot.get().asFile, "${LocalDateTime.now().format(FOLDER_TIME)}-${prefix(runsA.orNull)}-${prefix(runsB.orNull)}")
        val run = when (val reports = kind.get()) {
            KIND_SERVER -> AutotestComparison.run(
                runsA = runsA.orNull,
                runsB = runsB.orNull,
                modes = modes.orNull,
                targets = targets::get,
                declaredTargets = declaredTargets.orNull,
                revision = revision.orNull,
                scenarioFile = scenarioFile.get().asFile,
                summaryRoot = summaryRoot.get().asFile,
            )
            KIND_CLIENT -> AutotestClientComparison.run(
                runsA = runsA.orNull,
                runsB = runsB.orNull,
                modes = modes.orNull,
                targets = targets::get,
                declaredTargets = declaredTargets.orNull,
                revision = revision.orNull,
                summaryRoot = summaryRoot.get().asFile,
            )
            else -> throw GradleException("Unsupported report kind $reports; expected $KIND_SERVER or $KIND_CLIENT")
        }
        val result = run.result
        val markdown = output.resolve("compare.md")
        AutotestRun.writeAtomically(markdown, AutotestComparison.markdown(run))
        AutotestRun.writeAtomically(output.resolve("compare.json"), AutotestComparison.json(run))
        logger.lifecycle("Automated {} test comparison: {}", run.kind, markdown.absolutePath)
        if (!result.passed) throw GradleException("The automated ${run.kind} test runs do not match (${result.findings.size} findings). See ${markdown.absolutePath}")
    }

    internal companion object {
        /** 比對伺服器報告。 */
        const val KIND_SERVER: String = "server"

        /** 比對用戶端報告。 */
        const val KIND_CLIENT: String = "client"

        /** 結果資料夾名稱的時間格式。 */
        private val FOLDER_TIME: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd_HH-mm-ss")

        /** 資料夾名稱中每一邊識別碼的長度。 */
        private const val PREFIX_LENGTH = 8

        /**
         * 一邊第一輪識別碼的前 8 個字元，只留檔名安全的字元。
         *
         * @param runs 這一邊各輪的識別碼，以逗號分隔。
         * @return 前綴；沒有時為 `none`。
         */
        private fun prefix(runs: String?): String = runs?.substringBefore(',')?.filter { it.isLetterOrDigit() || it == '-' }?.take(PREFIX_LENGTH)?.ifEmpty { null } ?: "none"

        /**
         * 建立還不存在的資料夾，名稱已存在時加上序號。
         *
         * @param root 根資料夾。
         * @param name 名稱。
         * @return 新建立的資料夾。
         * @throws GradleException 根資料夾或新資料夾無法建立時拋出。
         */
        internal fun uniqueFolder(root: File, name: String): File {
            root.mkdirs()
            if (!root.isDirectory) throw GradleException("The comparison output folder $root cannot be created")
            var index = 1
            while (true) {
                val candidate = root.resolve(if (index == 1) name else "$name-$index")
                if (candidate.mkdir()) return candidate
                // 只有名稱已被使用時才換下一個序號；其他原因的失敗立刻回報。
                if (!candidate.exists()) throw GradleException("The comparison output folder $candidate cannot be created")
                index++
            }
        }
    }
}
