package com.doublemoon1119.mahjongcraft.buildlogic.publishing.compatibility

import com.doublemoon1119.mahjongcraft.buildlogic.platform.PlatformTarget
import com.doublemoon1119.mahjongcraft.buildlogic.platform.PlatformTargetCatalog
import com.doublemoon1119.mahjongcraft.buildlogic.platform.modulePathToProjectPath
import com.doublemoon1119.mahjongcraft.buildlogic.publishing.VERSION_ALIAS_SUFFIX
import com.doublemoon1119.mahjongcraft.buildlogic.publishing.versionAliasOf
import com.doublemoon1119.mahjongcraft.buildlogic.publishing.versionLineDirectories
import com.doublemoon1119.mahjongcraft.buildlogic.publishing.versionLineVersions
import com.doublemoon1119.mahjongcraft.buildlogic.verification.parseReasonedBlocks
import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.Project
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.provider.MapProperty
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.Internal
import org.gradle.api.tasks.TaskAction
import org.gradle.language.base.plugins.LifecycleBasePlugin
import org.gradle.process.ExecOperations
import org.gradle.work.DisableCachingByDefault
import java.io.File
import javax.inject.Inject

/** 檢查版本、更新說明與 API 相容性的任務名稱。 */
internal const val VERIFY_RELEASE_POLICY_TASK_NAME: String = "verifyReleasePolicy"

/** 確認過、可以保留的簽章改動清單，相對於根專案。 */
private const val ACCEPTED_API_CHANGES: String = "config/api-compatibility/accepted.txt"

/** 放簽章檔的資料夾名稱，在模組資料夾之下。 */
private const val DUMP_DIRECTORY: String = "api"

/** 平台模組所在的資料夾。 */
private const val PLATFORM_DIRECTORY: String = "platform/"

/**
 * 檢查每條版本線的版本號碼、更新說明與公開 API 是否符合版本規則，不需要編譯。
 *
 * - 版本與更新說明一致，見 [versionProblems]。
 * - 版本承諾與上一個版本相容時，從它的 Git tag 讀取當時的簽章檔並比對，見 [apiProblems]。簽章檔是否與程式一致由 `checkKotlinAbi` 檢查。
 * - 沒有任何簽章檔，也從未有過 Git tag 的版本線只隨平台安裝檔提供，沒有要比對的 API。
 * - 確認不影響既有程式的改動可以列在 [acceptedChanges]；清單中已經沒有對應改動的項目會失敗。
 */
@DisableCachingByDefault(because = "Reads Git tags")
abstract class VerifyReleasePolicyTask @Inject constructor(private val exec: ExecOperations) : DefaultTask() {
    /** repository 根目錄。 */
    @get:Internal
    abstract val rootDirectory: DirectoryProperty

    /** 每條版本線的版本，key 為 `libs` version catalog 的版本名稱。 */
    @get:Input
    abstract val versions: MapProperty<String, String>

    /** 確認過、可以保留的簽章改動清單。 */
    @get:Internal
    abstract val acceptedChanges: RegularFileProperty

    /** 一次列出所有版本線的問題。 */
    @TaskAction
    fun verify() {
        val root = rootDirectory.get().asFile
        val targets = PlatformTargetCatalog.loadAll(root)
        val directories = versionLineDirectories(targets)
        val lines = versions.get().toSortedMap().map { (alias, version) ->
            val directory = directories.getValue(alias)
            val changelog = root.resolve(directory).resolve("CHANGELOG.md")
            VersionLine(
                id = alias.removeSuffix(VERSION_ALIAS_SUFFIX),
                version = ReleaseVersion(version),
                changelogPath = changelog.relativeTo(root).invariantSeparatorsPath,
                changelog = changelog.readText(),
                dumps = currentDumps(root, root.resolve(directory)).filterKeys { dumpOwner(it, targets) == alias },
            )
        }
        val taggedVersions = lines.associateWith { taggedVersions(root, it) }
        val problems = lines.flatMap { line -> versionProblems(line, taggedVersions.getValue(line)).map { "${line.id}: $it" } }
        val changes = lines.flatMap { line ->
            val baseline = line.baseline ?: return@flatMap emptyList()
            if (line.dumps.isEmpty() && taggedVersions.getValue(line).isEmpty()) return@flatMap emptyList()
            logger.lifecycle("${line.id} ${line.version}: comparing the API with ${line.tagOf(baseline)}")
            apiProblems(dumpsAt(line.tagOf(baseline), line.id + VERSION_ALIAS_SUFFIX, directories, targets), line.dumps) { path -> sealedTypesOf(root.resolve(moduleOf(path))) }
        }
        val accepted = acceptedChanges.get().asFile.takeIf(File::isFile)?.readText().orEmpty().let { parseReasonedBlocks(it, name = ACCEPTED_API_CHANGES) }.flatMap { it.values }
        val incompatible = changes - accepted.toSet()
        val stale = accepted - changes.toSet()
        if (problems.isEmpty() && incompatible.isEmpty() && stale.isEmpty()) return
        val message = buildList {
            addAll(problems)
            addAll(incompatible.map { "incompatible API change: $it" })
            addAll(stale.map { "$ACCEPTED_API_CHANGES accepts a change that no longer exists: $it" })
        }
        throw GradleException("The versions do not follow docs/contributing/versioning.md:\n" + message.joinToString("\n") { "  - $it" })
    }

    /** 取得版本線每個有 Git tag 的版本。 */
    private fun taggedVersions(root: File, line: VersionLine): List<ReleaseVersion> =
        exec.git(root, listOf("tag", "--list", "${line.id}/v*")) { "Could not list the Git tags" }.lines().filter(String::isNotBlank).map { ReleaseVersion(it.trim().substringAfter("/v")) }

    /** 從模組的正式原始碼找出 sealed 型別。 */
    private fun sealedTypesOf(module: File): Set<String> = module.resolve("src").listFiles().orEmpty().filterNot { it.name.endsWith("test", ignoreCase = true) }
        .flatMap { sources -> sources.walk().filter { it.extension == "kt" } }
        .flatMap { sealedTypes(it.readText()) }.toSet()

    /** 讀取一個資料夾底下目前的全部簽章檔，key 為相對於 [root] 的路徑。 */
    private fun currentDumps(root: File, directory: File): Map<String, String> = directory.walk()
        .onEnter { it.name != "build" && it.name != "src" }
        .filter { it.isFile && it.extension == "api" && it.parentFile.name == DUMP_DIRECTORY }
        .associate { it.relativeTo(root).invariantSeparatorsPath to it.readText() }

    /**
     * 讀取一個 tag 中，屬於指定版本線的全部簽章檔。
     *
     * 平台模組在那之後移除時，已經查不到它屬於哪條發布線，這時算在同一個平台資料夾的版本線中，移除才不會被略過。
     */
    private fun dumpsAt(tag: String, alias: String, directories: Map<String, String>, targets: List<PlatformTarget>): Map<String, String> {
        val root = rootDirectory.get().asFile
        val paths = exec.git(root, listOf("ls-tree", "-r", "--name-only", "refs/tags/$tag", "--", directories.getValue(alias))) { missingTagMessage(tag) }
        return paths.lines().filter { it.endsWith(".api") && it.substringBeforeLast('/').endsWith("/$DUMP_DIRECTORY") }
            .filter { path -> dumpOwner(path, targets).let { it == alias || it == null } }
            .associateWith { path -> exec.git(root, listOf("show", "refs/tags/$tag:$path")) { "Could not read $path from $tag" } }
    }
}

/** 取得簽章檔所屬模組的資料夾，相對於 repository 根目錄。 */
private fun moduleOf(path: String): String = path.substringBeforeLast("/$DUMP_DIRECTORY/")

/**
 * 找出一個簽章檔屬於哪條版本線。
 *
 * @param path 相對於 repository 根目錄的路徑。
 * @param targets catalog 中全部的 target。
 * @return `libs` version catalog 的版本名稱；沒有 target 使用的平台模組為 null。
 */
private fun dumpOwner(path: String, targets: List<PlatformTarget>): String? {
    val module = moduleOf(path)
    val project = if (module.startsWith(PLATFORM_DIRECTORY)) modulePathToProjectPath(module) else ":" + module.replace('/', ':')
    return versionAliasOf(project, PlatformTargetCatalog.releaseTrains(targets))
}

/** 在根專案登記 [VERIFY_RELEASE_POLICY_TASK_NAME]。它需要已發布版本的 Git tag，所以不接到 `check`，由 CI 執行。 */
fun Project.registerReleasePolicyCheck() {
    tasks.register(VERIFY_RELEASE_POLICY_TASK_NAME, VerifyReleasePolicyTask::class.java) {
        group = LifecycleBasePlugin.VERIFICATION_GROUP
        description = "Verifies versions, changelogs and API compatibility with the last release of each version line."
        rootDirectory.set(layout.projectDirectory)
        versions.set(
            provider { versionLineVersions(this@registerReleasePolicyCheck, PlatformTargetCatalog.loadAll(rootDir).map(PlatformTarget::releaseTrain).distinct()) },
        )
        acceptedChanges.set(layout.projectDirectory.file(ACCEPTED_API_CHANGES))
    }
}
