package com.doublemoon1119.mahjongcraft.buildlogic.publishing.compatibility

import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.Project
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.Internal
import org.gradle.api.tasks.TaskAction
import org.gradle.language.base.plugins.LifecycleBasePlugin
import org.gradle.process.ExecOperations
import org.gradle.work.DisableCachingByDefault
import java.io.File
import javax.inject.Inject

/** 檢查已發布版本的存檔範例是否都還保留著的任務名稱。 */
internal const val VERIFY_RELEASED_SAVES_TASK_NAME: String = "verifyReleasedSaves"

/** 玩家的世界存檔與牌譜由這條發布線的版本寫出。 */
private const val SAVE_RELEASE_TRAIN: String = "minecraft-mod"

/** 仍可直接升級到目前版本的最舊版本。不再支援從它升級時，改成下一個版本，並移除只為它保留的存檔與測試。 */
private const val OLDEST_UPGRADABLE_RELEASE: String = "0.4.0"

/** 放範例的資料夾，在模組資料夾之下。 */
private const val SAMPLES_DIRECTORY: String = "/format/samples/"

/** 存檔與牌譜範例的副檔名。玩家設定（`.toml`）、連線內容（`.bin`）與給人閱讀的描述（`.txt`）不是存檔。 */
private val SAVE_EXTENSIONS: List<String> = listOf(".json", ".json.gz", ".nbt", ".sqlite")

/**
 * 檢查每個仍可升級的已發布版本寫出的存檔範例，內容是否都還在 repository 中。
 *
 * - 範例取自各版本的 Git tag。目前的範例相同，或任何一個 `samples/v<版本>/` 中有同名且相同的檔案，就算保留。
 * - 只看正式版本，不看預覽版本。
 * - 只改變對局流程、存檔內容不變時不會發現；這種改動仍要依照貢獻指南加上測試。
 */
@DisableCachingByDefault(because = "Reads Git tags")
abstract class VerifyReleasedSavesTask @Inject constructor(private val exec: ExecOperations) : DefaultTask() {
    /** repository 根目錄。 */
    @get:Internal
    abstract val rootDirectory: DirectoryProperty

    /** 寫出存檔的發布線，也是 Git tag 的開頭。 */
    @get:Input
    abstract val releaseTrain: Property<String>

    /** 仍可直接升級到目前版本的最舊版本。 */
    @get:Input
    abstract val oldestRelease: Property<String>

    /** 一次列出所有沒有保留的存檔。 */
    @TaskAction
    fun verify() {
        val root = rootDirectory.get().asFile
        val train = releaseTrain.get()
        val oldest = ReleaseVersion(oldestRelease.get())
        val releases = exec.git(root, listOf("tag", "--list", "$train/v*")) { "Could not list the Git tags" }.lines()
            .filter(String::isNotBlank)
            .map { ReleaseVersion(it.trim().substringAfter("/v")) }
            .filter { it.isStable && it >= oldest }
            .sorted()
        if (releases.none { it.text == oldest.text }) throw GradleException(missingTagMessage("$train/v${oldest.text}"))
        val missing = releases.flatMap { release ->
            val saves = savesAt(root, "$train/v${release.text}")
            saves.filterNot { (path, content) -> content in keptContents(root, path) }.keys.map { path -> release to path }
        }
        if (missing.isEmpty()) return
        throw GradleException(
            "Sample saves written by released versions were changed or removed. Keep each old one next to the current sample and add " +
                "a test that loads it, see \"Saves from Released Versions\" in docs/contributing/persistence.md:\n" +
                missing.joinToString("\n") { (release, path) ->
                    "  - $path of ${release.text}; keep it as ${frozenPath(path, release)}:\n" +
                        "      git show $train/v${release.text}:$path > ${frozenPath(path, release)}"
                },
        )
    }

    /**
     * 取得一個 tag 中的全部存檔範例。
     *
     * @param root repository 根目錄。
     * @param tag Git tag 的名稱。
     * @return 相對於 [root] 的路徑，與內容的 Git 識別碼。當時已經是為更舊版本保留的檔案不算在內。
     */
    private fun savesAt(root: File, tag: String): Map<String, String> =
        exec.git(root, listOf("ls-tree", "-r", "-z", "refs/tags/$tag")) { "Could not list the files of $tag" }.split('\u0000').filter(String::isNotEmpty)
            .associate { it.substringAfter('\t') to it.substringBefore('\t').substringAfterLast(' ') }
            .filterKeys(::isSaveSample)

    /**
     * 取得目前與一份範例同名的檔案內容：目前的範例，以及為各版本保留的檔案。
     *
     * @param root repository 根目錄。
     * @param path 範例相對於 [root] 的路徑。
     * @return 各檔案內容的 Git 識別碼。
     */
    private fun keptContents(root: File, path: String): Set<String> {
        val current = root.resolve(path)
        val frozen = current.parentFile.listFiles().orEmpty().filter { it.isDirectory && it.name.startsWith("v") }.map { it.resolve(current.name) }
        val files = (frozen + current).filter(File::isFile).map { it.relativeTo(root).invariantSeparatorsPath }
        if (files.isEmpty()) return emptySet()
        return exec.git(root, listOf("hash-object", "--") + files) { "Could not read the samples of $path" }.lines().filter(String::isNotBlank).toSet()
    }
}

/** 是否為存檔範例，不含為舊版本保留在子資料夾中的檔案。 */
private fun isSaveSample(path: String): Boolean =
    SAMPLES_DIRECTORY in path && '/' !in path.substringAfter(SAMPLES_DIRECTORY) && SAVE_EXTENSIONS.any(path::endsWith)

/** 為 [release] 保留 [path] 這份範例時的位置。 */
private fun frozenPath(path: String, release: ReleaseVersion): String = "${path.substringBeforeLast('/')}/v${release.text}/${path.substringAfterLast('/')}"

/** 在根專案登記 [VERIFY_RELEASED_SAVES_TASK_NAME]。它需要已發布版本的 Git tag，所以不接到 `check`，由 CI 執行。 */
fun Project.registerReleasedSavesCheck() {
    tasks.register(VERIFY_RELEASED_SAVES_TASK_NAME, VerifyReleasedSavesTask::class.java) {
        group = LifecycleBasePlugin.VERIFICATION_GROUP
        description = "Verifies that the sample saves of every released version that can still be upgraded are kept."
        rootDirectory.set(layout.projectDirectory)
        releaseTrain.set(SAVE_RELEASE_TRAIN)
        oldestRelease.set(OLDEST_UPGRADABLE_RELEASE)
    }
}
