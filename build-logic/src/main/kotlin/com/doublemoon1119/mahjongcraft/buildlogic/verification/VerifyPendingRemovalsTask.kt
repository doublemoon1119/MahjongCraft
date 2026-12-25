package com.doublemoon1119.mahjongcraft.buildlogic.verification

import com.doublemoon1119.mahjongcraft.buildlogic.platform.PlatformTargetCatalog
import com.doublemoon1119.mahjongcraft.buildlogic.publishing.versionAliasOfSource
import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.provider.ListProperty
import org.gradle.api.provider.MapProperty
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.Internal
import org.gradle.api.tasks.TaskAction
import java.io.File

/**
 * 檢查標記 `@RemoveIn` 的相容程式有沒有在指定的版本移除。
 *
 * - 掃描每條版本線的正式原始碼，不論模組有沒有載入。版本取自模組所屬的版本線。
 * - 模組的版本到達標記的版本時失敗，列出每一處的位置與要做的事。還沒到時只列出來。
 * - 參數不是直接寫成字串，或模組不屬於任何版本線時也失敗，不會略過。
 */
abstract class VerifyPendingRemovalsTask : DefaultTask() {
    /** repository 根目錄。 */
    @get:Internal
    abstract val rootDirectory: DirectoryProperty

    /** 要掃描的版本線資料夾。 */
    @get:Internal
    abstract val scannedDirectories: ListProperty<File>

    /** 每條版本線的版本，key 為 `libs` version catalog 的版本名稱。 */
    @get:Input
    abstract val versions: MapProperty<String, String>

    /** 一次列出所有到期或讀不出來的標記。 */
    @TaskAction
    fun verify() {
        val root = rootDirectory.get().asFile
        val targets = PlatformTargetCatalog.loadAll(root)
        val problems = mutableListOf<String>()
        scannedDirectories.get().flatMap(::productionSources).forEach { source ->
            val path = source.relativeTo(root).invariantSeparatorsPath
            val removals = pendingRemovals(source.readText())
            if (removals.isEmpty()) return@forEach
            val version = versionAliasOfSource(path, targets)?.let(versions.get()::get)
            removals.forEach { removal ->
                val place = "$path:${removal.line}"
                when {
                    removal.version == null -> problems += "$place: write it as @RemoveIn(\"<version>\", \"<what to do then>\"), without constants or an import alias"
                    version == null -> problems += "$place: the module belongs to no version line"
                    removal.isDue(version) -> problems += "$place: due in ${removal.version}, now $version: ${removal.action}"
                    else -> logger.lifecycle("$place: to be removed in ${removal.version}: ${removal.action}")
                }
            }
        }
        if (problems.isNotEmpty()) {
            throw GradleException("Compatibility code marked with @RemoveIn needs attention:\n" + problems.joinToString("\n") { "  - $it" })
        }
    }

    /** 取得資料夾底下各模組的正式 Kotlin 原始碼，不含測試與建置產物。 */
    private fun productionSources(directory: File): List<File> {
        fun inSources(file: File) = "/src/" in "/" + file.relativeTo(directory).invariantSeparatorsPath
        // 建置產物的 build 資料夾在 src 之外，套件也可以叫 build。
        return directory.walkTopDown()
            .onEnter { (it.name != "build" || inSources(it)) && !(it.parentFile.name == "src" && it.name.endsWith("test", ignoreCase = true)) }
            .filter { it.isFile && it.extension == "kt" && inSources(it) }
            .sorted().toList()
    }
}
