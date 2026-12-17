package com.doublemoon1119.mahjongcraft.buildlogic.verification

import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.file.ConfigurableFileCollection
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.Classpath
import org.gradle.api.tasks.IgnoreEmptyDirectories
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.InputFile
import org.gradle.api.tasks.InputFiles
import org.gradle.api.tasks.Internal
import org.gradle.api.tasks.OutputDirectory
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction
import org.gradle.work.DisableCachingByDefault
import org.gradle.workers.WorkerExecutor
import javax.inject.Inject
import kotlin.time.measureTime

/**
 * 找出正式原始碼中新出現的重複程式碼。
 *
 * - 掃描 [sourceDirectories] 的 Kotlin 檔，至少 [minimumTokens] 個相同 token 才算重複。
 * - 一組重複的每一處都符合 [allowList] 的同一項時保留，其餘都是新出現的重複，使任務失敗。
 * - 清單中已經沒有重複可保留的項目也使任務失敗，清單不會留下過時的項目。
 * - 每次都在 [reportDirectory] 寫出完整報告，列出所有重複、保留的原因與掃描時間。
 */
@DisableCachingByDefault(because = "The scan is fast compared with storing and restoring its report")
abstract class VerifyDuplicateCodeTask @Inject constructor(private val workers: WorkerExecutor) : DefaultTask() {
    /** 要掃描的正式原始碼目錄。 */
    @get:InputFiles
    @get:IgnoreEmptyDirectories
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val sourceDirectories: ConfigurableFileCollection

    /** 刻意保留的重複清單，格式見 [DuplicateCodeAllowList]。 */
    @get:InputFile
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val allowList: RegularFileProperty

    /** 至少要有多少個相同的 token 才算重複。 */
    @get:Input
    abstract val minimumTokens: Property<Int>

    /** repository 根目錄，報告中的路徑相對於它。 */
    @get:Internal
    abstract val rootDirectory: DirectoryProperty

    /** 執行 PMD 的 classpath，在獨立的 classloader 載入。 */
    @get:Classpath
    abstract val scannerClasspath: ConfigurableFileCollection

    /** 報告目錄：掃描結果與完整報告。 */
    @get:OutputDirectory
    abstract val reportDirectory: DirectoryProperty

    /** 掃描後依清單分類，寫出報告；有新的重複或過時的項目時失敗。 */
    @TaskAction
    fun verify() {
        val results = reportDirectory.file(SCAN_RESULT_FILE).get().asFile
        val duration = measureTime {
            workers.classLoaderIsolation { classpath.from(scannerClasspath) }.submit(DuplicateCodeScan::class.java) {
                sourceDirectories.from(this@VerifyDuplicateCodeTask.sourceDirectories)
                rootDirectory.set(this@VerifyDuplicateCodeTask.rootDirectory)
                minimumTokens.set(this@VerifyDuplicateCodeTask.minimumTokens)
                output.set(results)
            }
            workers.await()
        }
        val groups = DuplicateCodeGroup.readAll(results)
        val allowFile = allowList.get().asFile
        val verdict = DuplicateCodeAllowList.parse(allowFile.readText()).evaluate(groups)
        val report = reportDirectory.file(REPORT_FILE).get().asFile
        report.writeText(
            DuplicateCodeReport.render(
                verdict = verdict,
                minimumTokens = minimumTokens.get(),
                directoryCount = sourceDirectories.files.count { it.isDirectory },
                duration = duration,
            ),
        )
        logger.lifecycle("Duplicate code: ${groups.size} groups, ${verdict.unexpected.size} new, ${verdict.stale.size} stale allow-list entries, scanned in $duration")
        if (verdict.passed) return
        throw GradleException(
            buildString {
                if (verdict.unexpected.isNotEmpty()) {
                    append("New duplicate code; merge it, or add an entry with its reason to ${allowFile.relativeTo(rootDirectory.get().asFile).invariantSeparatorsPath}:")
                    verdict.unexpected.forEach { append("\n").append(it) }
                }
                if (verdict.stale.isNotEmpty()) {
                    if (isNotEmpty()) append("\n")
                    append("Allow-list entries that no longer match any duplicate; remove them:")
                    verdict.stale.forEach { append("\n  ").append(it) }
                }
                append("\nFull report: ${report.absolutePath}")
            },
        )
    }

    private companion object {
        /** worker 寫出的掃描結果。 */
        const val SCAN_RESULT_FILE = "scan.txt"

        /** 完整報告。 */
        const val REPORT_FILE = "report.txt"
    }
}
