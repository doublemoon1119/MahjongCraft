package com.doublemoon1119.mahjongcraft.buildlogic.platform.minecraft.autotest

import org.gradle.api.DefaultTask
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.Internal
import org.gradle.api.tasks.TaskAction
import org.gradle.work.DisableCachingByDefault
import java.time.Instant
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.UUID

/**
 * 一輪自動測試開始時執行：記下開始時間，並開始新的一輪（[AutotestRun.start]）。
 *
 * - 開始時間供總報告命名資料夾與挑選診斷檔案。
 * - 啟動任何遊戲前讀 [repositoryDirectory] 的版本（[AutotestRevision.read]）記進清單；這一輪執行期間工作樹不應改變。
 * - 沒有宣告輸出，每次執行建置都會執行，設定快取命中時也一樣，每一輪都有新的識別碼。
 *
 * @property startFile 記下開始時間的檔案。
 * @property manifestFile 這一輪的清單。
 * @property repositoryDirectory 受測工作樹的根資料夾。
 * @property runId 指定的識別碼，例如 CI 以工作與目標組成的識別碼。沒有指定時在執行時產生隨機的識別碼。
 */
@DisableCachingByDefault(because = "Records the current time and starts a new run")
abstract class AutotestStartTask : DefaultTask() {
    @get:Internal
    abstract val startFile: RegularFileProperty

    @get:Internal
    abstract val manifestFile: RegularFileProperty

    @get:Internal
    abstract val repositoryDirectory: DirectoryProperty

    @get:Internal
    abstract val runId: Property<String>

    /** 記下開始時間並開始新的一輪。 */
    @TaskAction
    fun record() {
        val file = startFile.get().asFile
        file.parentFile.mkdirs()
        file.writeText(LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd_HH-mm-ss")))
        val id = runId.orNull ?: UUID.randomUUID().toString()
        val revision = AutotestRevision.read(repositoryDirectory.get().asFile)
        AutotestRun.start(manifest = manifestFile.get().asFile, runId = id, startedAt = Instant.now(), revision = revision)
        logger.lifecycle("Automated test run {} of revision {} ({})", id, revision.revision ?: "unknown", revision.worktree)
    }
}
