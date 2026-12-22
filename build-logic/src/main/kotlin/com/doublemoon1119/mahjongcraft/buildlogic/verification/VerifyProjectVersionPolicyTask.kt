package com.doublemoon1119.mahjongcraft.buildlogic.verification

import com.doublemoon1119.mahjongcraft.buildlogic.platform.PlatformTargetCatalog
import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.provider.ListProperty
import org.gradle.api.provider.MapProperty
import org.gradle.api.tasks.Internal
import org.gradle.api.tasks.TaskAction
import java.io.File

/**
 * 驗證所有載入的 project 都符合 repository 的版本政策，包括 root 與 testing 專案的固定版本。
 *
 * - 平台模組依所屬 target 宣告的發布線取得版本，每條發布線都要在 version catalog 中有版本。
 * - `platform/` 與 `example/platform/` 底下有建置檔的模組都要列在某個 target 中，否則沒有發布線。
 */
abstract class VerifyProjectVersionPolicyTask : DefaultTask() {
    /** repository 根目錄。 */
    @get:Internal
    abstract val rootDirectory: DirectoryProperty

    /** 依 project path 索引的實際版本。 */
    @get:Internal
    abstract val projectVersions: MapProperty<String, String>

    /** 整份 target catalog 中平台模組所屬的發布線，key 為 project path。 */
    @get:Internal
    abstract val releaseTrains: MapProperty<String, String>

    /** target 宣告的所有發布線，包括只列出規則模組的 target。 */
    @get:Internal
    abstract val declaredReleaseTrains: ListProperty<String>

    /** target 列出的所有模組路徑，相對於 repository 根目錄。 */
    @get:Internal
    abstract val listedModules: ListProperty<String>

    /** version catalog 中各版本線的版本，key 為 catalog 的版本名稱。 */
    @get:Internal
    abstract val releaseTrainVersions: MapProperty<String, String>

    /** 比對 project path、target 宣告的發布線與 version catalog。 */
    @TaskAction
    fun verifyVersions() {
        val versions = releaseTrainVersions.get()
        val trains = releaseTrains.get()
        val missingTrains = declaredReleaseTrains.get()
            .map(PlatformTargetCatalog::releaseTrainVersionAlias)
            .filter { it !in versions }
            .map { alias -> "release train ${alias.removeSuffix("-version")} has no $alias in gradle/libs.versions.toml" }
        val unlisted = unlistedPlatformModules(rootDirectory.get().asFile, listedModules.get())
            .map { path -> "$path has a build file but no target lists it, so it has no release train" }
        val violations = projectVersions.get().mapNotNull { (path, actual) ->
            val expected = when {
                path == ":" -> "0.0.0-dev"
                path == ":mahjong-logic" || path.startsWith(":mahjong-logic:") -> versions.getValue("logic-version")
                path == ":mahjong-ai" -> versions.getValue("ai-version")
                path == ":mahjong-extension" || path.startsWith(":mahjong-extension:") -> versions.getValue("extension-api-version")
                path == ":mahjong-rules" || path.startsWith(":mahjong-rules:") -> versions.getValue("rules-version")
                path == ":mahjong-flow" || path.startsWith(":mahjong-flow:") -> versions.getValue("flow-version")
                path == ":mahjong-format" || path.startsWith(":mahjong-format:") -> versions.getValue("format-version")
                path == ":mahjong-storage" || path.startsWith(":mahjong-storage:") -> versions.getValue("storage-version")
                path in trains -> versions[PlatformTargetCatalog.releaseTrainVersionAlias(trains.getValue(path))] ?: return@mapNotNull null
                path == ":example" || path.startsWith(":example:") -> versions.getValue("extension-api-version")
                else -> return@mapNotNull "$path has no version policy"
            }
            if (actual == expected) null else "$path: expected $expected, found $actual"
        }
        val all = missingTrains + unlisted + violations
        if (all.isNotEmpty()) {
            throw GradleException("Project version policy violations:\n" + all.joinToString("\n") { "  - $it" })
        }
    }

    /**
     * 找出 `platform/` 與 `example/platform/` 底下有建置檔、卻沒有列在任何 target 的模組。沒有載入的模組也會檢查。
     *
     * @param root repository 根目錄。
     * @param listed 列在 target 中的模組路徑。以磁碟上的資料夾比對，名稱對應到同一個 Gradle project 的另一個資料夾、或在區分
     *   大小寫的檔案系統上只差大小寫的資料夾，都不算列出。
     * @return 沒有列出的模組路徑，相對於 repository 根目錄。
     */
    private fun unlistedPlatformModules(root: File, listed: List<String>): List<String> {
        val listedDirectories = listed.mapTo(mutableSetOf()) { root.resolve(it).canonicalFile }
        return listOf("platform", "example/platform").flatMap { base ->
            root.resolve(base).walkTopDown()
                .onEnter { it.name != "build" && !it.name.startsWith(".") }
                .filter { it.isFile && it.name in BUILD_FILE_NAMES }
                .map(File::getParentFile)
                .filter { directory -> directory != root.resolve(base) && directory.canonicalFile !in listedDirectories }
                .map { directory -> directory.relativeTo(root).invariantSeparatorsPath }
                .toList()
        }.distinct().sorted()
    }

    private companion object {
        /** 代表一個模組的建置檔名稱。 */
        val BUILD_FILE_NAMES = setOf("build.gradle.kts", "build.gradle")
    }
}
