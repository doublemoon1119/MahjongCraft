package com.doublemoon1119.mahjongcraft.buildlogic.verification

import com.doublemoon1119.mahjongcraft.buildlogic.KOTLIN_API_VERSION_ALIAS
import com.doublemoon1119.mahjongcraft.buildlogic.catalogVersion
import com.doublemoon1119.mahjongcraft.buildlogic.isTestFixturesModule
import com.doublemoon1119.mahjongcraft.buildlogic.platform.PlatformTarget
import com.doublemoon1119.mahjongcraft.buildlogic.platform.PlatformTargetCatalog
import com.doublemoon1119.mahjongcraft.buildlogic.platform.VerifyProvidedVersionsTask
import com.doublemoon1119.mahjongcraft.buildlogic.platform.minecraft.resources.SortMinecraftLangFilesTask
import com.doublemoon1119.mahjongcraft.buildlogic.platform.minecraft.resources.VerifyMinecraftLangFileKeyOrderTask
import com.doublemoon1119.mahjongcraft.buildlogic.platform.minecraft.resources.VerifyMinecraftLangKeysUsedTask
import com.doublemoon1119.mahjongcraft.buildlogic.publishing.versionLineVersions
import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.api.artifacts.VersionCatalogsExtension
import org.jetbrains.kotlin.gradle.dsl.KotlinMultiplatformExtension
import org.jetbrains.kotlin.gradle.dsl.KotlinProjectExtension
import org.jetbrains.kotlin.gradle.dsl.KotlinSingleTargetExtension
import org.jetbrains.kotlin.gradle.plugin.KotlinCompilation
import java.io.File

/**
 * 在 root project 集中註冊 repository 層級的驗證，以及語系檔排序任務。
 *
 * 各任務需要的 project 資料都在設定階段以 provider 交給任務屬性，執行時不讀取 `Task.project`，
 * 因此相容於 configuration cache。
 */
class RepositoryVerificationPlugin : Plugin<Project> {
    /** 註冊驗證任務並統一串接至 root `check`。 */
    override fun apply(project: Project) {
        require(project == project.rootProject) { "mahjongcraft.repository-verification can only be applied to the root project" }
        project.pluginManager.apply("base")
        val rootDirectory = project.layout.projectDirectory
        val verifyNoDocsTempReferences = project.tasks.register(
            "verifyNoDocsTempReferences",
            VerifyNoDocsTempReferencesTask::class.java,
        ) {
            group = "verification"
            description = "Fails if any Kotlin source references a file under the gitignored docs/temp directory."
            this.rootDirectory.set(rootDirectory)
            projectDirectories.set(project.provider { project.rootProject.allprojects.map { it.projectDir } })
        }
        val verifyJsonFormatBoundary = project.tasks.register(
            "verifyJsonFormatBoundary",
            VerifyJsonFormatBoundaryTask::class.java,
        ) {
            group = "verification"
            description = "Fails if modules outside the serialization boundary use kotlinx.serialization.json in production code."
            this.rootDirectory.set(rootDirectory)
            guardedProjectDirectories.set(
                project.provider {
                    project.rootProject.allprojects.filter { it.path in JSON_FREE_PROJECT_PATHS }.map { it.projectDir }
                },
            )
        }
        val verifySerialNames = project.tasks.register(
            "verifySerialNames",
            VerifySerialNamesTask::class.java,
        ) {
            group = "verification"
            description = "Fails if a @Serializable declaration in a format module has no @SerialName."
            this.rootDirectory.set(rootDirectory)
            formatProjectDirectories.set(
                project.provider {
                    project.rootProject.allprojects.filter { it.path in FORMAT_PROJECT_PATHS }.map { it.projectDir }
                },
            )
        }
        val verifyProjectVersionPolicy = project.tasks.register(
            "verifyProjectVersionPolicy",
            VerifyProjectVersionPolicyTask::class.java,
        ) {
            group = "verification"
            description = "Verifies every loaded project uses its declared MahjongCraft release-train version."
            this.rootDirectory.set(rootDirectory)
            projectVersions.set(project.provider { project.rootProject.allprojects.associate { it.path to it.version.toString() } })
            // 與 Settings plugin 指派版本時使用同一個解析，core-only 建置也檢查整份 catalog。
            val targets = project.provider { PlatformTargetCatalog.loadAll(project.rootDir) }
            releaseTrains.set(targets.map(PlatformTargetCatalog::releaseTrains))
            declaredReleaseTrains.set(targets.map { all -> all.map(PlatformTarget::releaseTrain).distinct().sorted() })
            listedModules.set(targets.map { all -> all.flatMap { it.modules + it.exampleModules }.distinct() })
            releaseTrainVersions.set(project.provider { versionLineVersions(project, declaredReleaseTrains.get()) })
        }
        val verifyModuleDependencies = project.tasks.register(
            "verifyModuleDependencies",
            VerifyModuleDependenciesTask::class.java,
        ) {
            group = "verification"
            description = "Fails if a module depends on a built-in rule, a test fixture module or a platform's module against the architecture rules."
            productionDependencies.set(project.provider { project.declaredProjectDependencies(production = true) })
            allDependencies.set(project.provider { project.declaredProjectDependencies(production = false) })
            testFixtureProjects.set(
                project.provider {
                    project.rootProject.allprojects
                        .filter { it.isTestFixturesModule() }
                        .mapTo(sortedSetOf()) { it.path }
                },
            )
            projectPlatforms.set(
                project.provider {
                    project.rootProject.allprojects.mapNotNull { module ->
                        owningPlatform(module.projectDir.relativeTo(project.rootDir).invariantSeparatorsPath)?.let { module.path to it }
                    }.toMap()
                },
            )
        }
        val verifyModuleReadmes = project.tasks.register("verifyModuleReadmes", VerifyModuleReadmesTask::class.java) {
            group = "verification"
            description = "Verifies that every module and platform index has an exact README.md file."
            this.rootDirectory.set(rootDirectory)
            expectedReadmes.set(project.provider { expectedModuleReadmes(project) })
        }
        val verifyChangelogs = project.tasks.register("verifyChangelogs", VerifyChangelogsTask::class.java) {
            group = "verification"
            description = "Verifies that every version line has a CHANGELOG.md in the format of the versioning guide."
            this.rootDirectory.set(rootDirectory)
            versionLineDirectories.set(VERSION_LINE_DIRECTORIES.map { rootDirectory.dir(it).asFile }.toSet())
            // 平台發行版的更新說明給玩家看，以兩種語言撰寫；函式庫的給開發者看，只有英文。
            bilingualDirectories.set(VERSION_LINE_DIRECTORIES.filter { it.startsWith("platform/") }.map { rootDirectory.dir(it).asFile }.toSet())
        }
        val verifyPendingRemovals = project.tasks.register("verifyPendingRemovals", VerifyPendingRemovalsTask::class.java) {
            group = "verification"
            description = "Fails if compatibility code marked with @RemoveIn is still there in the version that should remove it."
            this.rootDirectory.set(rootDirectory)
            scannedDirectories.set(VERSION_LINE_DIRECTORIES.map { rootDirectory.dir(it).asFile })
            versions.set(project.provider { versionLineVersions(project, PlatformTargetCatalog.loadAll(project.rootDir).map(PlatformTarget::releaseTrain).distinct()) })
        }
        val verifyMarkdownLinks = project.tasks.register("verifyMarkdownLinks", VerifyMarkdownLinksTask::class.java) {
            group = "verification"
            description = "Verifies that relative links in Markdown files reach an existing file and heading."
            this.rootDirectory.set(rootDirectory)
        }
        val verifyTutorialVersions = project.tasks.register("verifyTutorialVersions", VerifyTutorialVersionsTask::class.java) {
            group = "verification"
            description = "Verifies that the versions on the tutorial pages are those of the version catalogs."
        }
        project.tasks.register("updateTutorialVersions", UpdateTutorialVersionsTask::class.java) {
            group = "documentation"
            description = "Writes the versions of the version catalogs into the tutorial pages."
        }
        project.tasks.withType(TutorialVersionsTask::class.java).configureEach {
            this.rootDirectory.set(rootDirectory)
            pages.from(project.fileTree(rootDirectory.dir("docs/tutorial")) { include("**/*.md") })
            libraryCatalog.set(rootDirectory.file("gradle/libs.versions.toml"))
            minecraftCatalog.set(rootDirectory.file("gradle/platform/minecraft/$TUTORIAL_MINECRAFT_VERSION/versions.toml"))
        }
        val verifyProvidedVersions = project.tasks.register("verifyProvidedVersions", VerifyProvidedVersionsTask::class.java) {
            group = "verification"
            description = "Verifies that no version exceeds what a platform target provides at run time."
            val providedVersions = project.provider {
                PlatformTargetCatalog.loadAll(project.rootDir).associate { it.id to it.providedVersions }
            }
            this.providedVersions.set(providedVersions)
            kotlinApiVersion.set(project.provider { project.catalogVersion(KOTLIN_API_VERSION_ALIAS) })
            catalogVersions.set(providedVersions.map { catalogVersionsOf(project, it.values.flatMap(Map<String, String>::keys).toSet()) })
        }
        val sortedLangDirectories = SORTED_MINECRAFT_LANG_DIRECTORIES.map { rootDirectory.dir(it).asFile }
        project.tasks.register("sortMinecraftLangFiles", SortMinecraftLangFilesTask::class.java) {
            group = "formatting"
            description = "Sorts MahjongCraft Minecraft language files by translation key."
            langDirectories.set(sortedLangDirectories)
        }
        val verifyMinecraftLangFileKeyOrder = project.tasks.register(
            "verifyMinecraftLangFileKeyOrder",
            VerifyMinecraftLangFileKeyOrderTask::class.java,
        ) {
            group = "verification"
            description = "Verifies MahjongCraft Minecraft language files are sorted by translation key."
            this.rootDirectory.set(rootDirectory)
            langDirectories.set(sortedLangDirectories)
        }
        val verifyMinecraftLangKeysUsed = project.tasks.register(
            "verifyMinecraftLangKeysUsed",
            VerifyMinecraftLangKeysUsedTask::class.java,
        ) {
            group = "verification"
            description = "Verifies every Minecraft language key is referenced in full by production sources or resources."
            this.rootDirectory.set(rootDirectory)
            langDirectories.set(MINECRAFT_LANG_DIRECTORIES.map { rootDirectory.dir(it).asFile })
        }
        registerDuplicateCodeCheck(project)
        project.tasks.named("check").configure {
            dependsOn(
                verifyNoDocsTempReferences,
                verifyJsonFormatBoundary,
                verifySerialNames,
                verifyProjectVersionPolicy,
                verifyModuleDependencies,
                verifyModuleReadmes,
                verifyChangelogs,
                verifyPendingRemovals,
                verifyMarkdownLinks,
                verifyTutorialVersions,
                verifyProvidedVersions,
                verifyMinecraftLangFileKeyOrder,
                verifyMinecraftLangKeysUsed,
            )
        }
    }
}

/**
 * 註冊 `verifyDuplicateCode`，不串接到 `check`：一般開發與本機 lint 不執行，由完整驗證與 CI 的獨立工作執行。
 *
 * @param project root project。
 */
private fun registerDuplicateCodeCheck(project: Project) {
    val scanner = project.configurations.create("duplicateCodeScanner") {
        isCanBeConsumed = false
        isCanBeResolved = true
        description = "PMD libraries that the duplicate code check loads in an isolated classloader."
        // 只在執行檢查、解析 classpath 時才讀取版本目錄，沒有 PMD 版本的 project 仍可套用這個外掛。
        defaultDependencies {
            val catalog = project.extensions.getByType(VersionCatalogsExtension::class.java).named("libs")
            listOf("pmd-core", "pmd-kotlin").forEach { alias -> add(project.dependencies.create(catalog.findLibrary(alias).get().get())) }
        }
    }
    project.tasks.register("verifyDuplicateCode", VerifyDuplicateCodeTask::class.java) {
        group = "verification"
        description = "Fails on duplicate code in production Kotlin sources that the allow list does not explain."
        sourceDirectories.from(project.provider { productionKotlinSourceDirectories(project) })
        allowList.set(project.layout.projectDirectory.file(DUPLICATE_CODE_ALLOW_LIST))
        minimumTokens.set(DUPLICATE_CODE_MINIMUM_TOKENS)
        rootDirectory.set(project.layout.projectDirectory)
        scannerClasspath.from(scanner)
        reportDirectory.set(project.layout.buildDirectory.dir("reports/duplicate-code"))
    }
}

/**
 * 每個已載入 Kotlin project 的正式原始碼目錄。
 *
 * - 取每個 Kotlin target 名為 `main` 的 compilation，也就是 Kotlin Gradle plugin 用來產出正式成品的編譯，連同它依賴的
 *   source set，例如 `commonMain` 與 `jvmMain`；測試 compilation 的 source set 不在其中。
 * - 排除 project build 目錄中產生的原始碼。
 * - 多個 project 共用的目錄只列一次。
 *
 * @param project root project。
 * @return 依路徑排序的目錄。
 */
private fun productionKotlinSourceDirectories(project: Project): List<File> = project.rootProject.allprojects.flatMap { candidate ->
    val compilations: List<KotlinCompilation<*>> = when (val kotlin = candidate.extensions.findByType(KotlinProjectExtension::class.java)) {
        is KotlinMultiplatformExtension -> kotlin.targets.mapNotNull { it.compilations.findByName(KotlinCompilation.MAIN_COMPILATION_NAME) }
        is KotlinSingleTargetExtension<*> -> listOfNotNull(kotlin.target.compilations.findByName(KotlinCompilation.MAIN_COMPILATION_NAME))
        else -> emptyList()
    }
    val buildDirectory = candidate.layout.buildDirectory.get().asFile
    compilations.flatMap { it.allKotlinSourceSets }.flatMap { it.kotlin.srcDirs }.filterNot { it.startsWith(buildDirectory) }
}.distinct().sorted()

/** 刻意保留的重複程式碼清單，相對於 root project。 */
private const val DUPLICATE_CODE_ALLOW_LIST: String = "config/duplicate-code/allowed.txt"

/** 算作重複的最少 token 數。 */
private const val DUPLICATE_CODE_MINIMUM_TOKENS: Int = 100

/** Minecraft 平台語系檔目錄，相對於 root project。 */
private const val MINECRAFT_LANG_DIRECTORY: String = "platform/minecraft/common/src/jvmMain/resources/assets/mahjongcraft/lang"

/** 開發專用 debug 模組的語系檔目錄，相對於 root project。 */
private const val DEBUG_MINECRAFT_LANG_DIRECTORY: String = "platform/minecraft/common-debug/src/jvmMain/resources/assets/mahjongcraft/lang"

/** 內建規則的 Minecraft 顯示模組的語系檔目錄，相對於 root project。 */
private val RULE_MINECRAFT_LANG_DIRECTORIES: List<String> = listOf("riichi", "taiwan", "sichuan", "guobiao", "hongkong").map { rule ->
    "mahjong-rules/$rule/platform/minecraft/common/src/jvmMain/resources/assets/mahjongcraft/lang"
}

/** 依 key 排序的語系檔目錄：MahjongCraft 本體、內建規則與開發專用 debug 模組，相對於 root project。 */
private val SORTED_MINECRAFT_LANG_DIRECTORIES: List<String> =
    listOf(MINECRAFT_LANG_DIRECTORY) + RULE_MINECRAFT_LANG_DIRECTORIES + DEBUG_MINECRAFT_LANG_DIRECTORY

/** 檢查 key 是否有使用的語系檔目錄：MahjongCraft 本體、內建規則、開發專用 debug 模組與範例擴充，相對於 root project。 */
private val MINECRAFT_LANG_DIRECTORIES: List<String> = SORTED_MINECRAFT_LANG_DIRECTORIES +
    "example/platform/minecraft/common/src/jvmMain/resources/assets/mahjongcraft_example/lang"

/** 正式程式碼不得使用 JSON 型別的 project。序列化格式只屬於存檔、網路 DTO 與平台轉接層。 */
private val JSON_FREE_PROJECT_PATHS: Set<String> = setOf(
    ":mahjong-logic:mahjong-logic",
    ":mahjong-ai",
    ":mahjong-flow:mahjong-flow-common",
    ":mahjong-flow:mahjong-flow-server",
    ":mahjong-flow:mahjong-flow-server-api",
    ":mahjong-flow:mahjong-flow-client",
    ":mahjong-extension:mahjong-extension-api",
    ":mahjong-rules:riichi:mahjong-rules-riichi",
    ":mahjong-rules:taiwan:mahjong-rules-taiwan",
    ":mahjong-rules:sichuan:mahjong-rules-sichuan",
    ":mahjong-rules:guobiao:mahjong-rules-guobiao",
    ":mahjong-rules:hongkong:mahjong-rules-hongkong",
    ":mahjong-rules:hongkong:mahjong-rules-hongkong",
    ":example:example-rule",
)

/** 資料格式模組；其中每個 `@Serializable` 宣告都要有明確的 `@SerialName`。 */
private val FORMAT_PROJECT_PATHS: Set<String> = setOf(
    ":mahjong-format:mahjong-format-protocol",
    ":mahjong-format:mahjong-format-persistence",
    ":mahjong-rules:riichi:mahjong-rules-riichi",
    ":mahjong-rules:taiwan:mahjong-rules-taiwan",
    ":mahjong-rules:sichuan:mahjong-rules-sichuan",
    ":mahjong-rules:guobiao:mahjong-rules-guobiao",
    ":mahjong-rules:hongkong:mahjong-rules-hongkong",
    ":mahjong-rules:hongkong:mahjong-rules-hongkong",
)

/** 每條版本線的資料夾，相對於 repository 根目錄；與版本指南的版本線表格一致。 */
private val VERSION_LINE_DIRECTORIES: List<String> = listOf(
    "mahjong-logic",
    "mahjong-ai",
    "mahjong-flow",
    "mahjong-format",
    "mahjong-extension",
    "mahjong-rules",
    "mahjong-storage",
    "platform/minecraft",
)

/**
 * 從 `libs` version catalog 讀取指定名稱的版本。
 *
 * @param project 提供 root version catalog 的 project。
 * @param names 要讀取的版本名稱。
 * @return 以版本名稱為 key 的版本。catalog 沒有的名稱不在其中。
 */
private fun catalogVersionsOf(project: Project, names: Set<String>): Map<String, String> {
    val catalog = project.extensions.getByType(VersionCatalogsExtension::class.java).named("libs")
    return names.mapNotNull { name -> catalog.findVersion(name).orElse(null)?.let { name to it.requiredVersion } }.toMap()
}

/**
 * 取得目錄中的所有語系檔並依檔名排序。模組未載入時目錄仍在磁碟上，不受目前 target 選擇影響。
 *
 * @param dir 要搜尋語系檔的目錄。
 * @return 依檔名排序的 JSON 語系檔。目錄不存在時為空清單。
 */
internal fun minecraftLangFiles(dir: File): List<File> {
    if (!dir.isDirectory) return emptyList()
    return dir.listFiles { file -> file.isFile && file.extension == "json" }
        ?.sortedBy { it.name }
        ?: emptyList()
}

/**
 * 判斷語系檔內容是否已依 key 字典序排列。
 *
 * 換行符號不影響判斷：CRLF 與 LF 內容相同的檔案視為相同。
 *
 * @param text 要檢查的語系檔內容。
 * @return 條目已依 key 字典序排列時為 true。
 * @throws IllegalArgumentException [text] 不符合 [sortedLangFileText] 要求的首尾行與結尾換行格式。
 */
internal fun isLangFileSorted(text: String): Boolean = text.withLfLineEndings() == sortedLangFileText(text)

/**
 * 將語系檔內容依 key 字典序重排。
 *
 * - 每個條目固定佔一整行（`  "key": "value",`）。排序只搬動整行，不解析或改寫 value 內容與跳脫字元。
 * - 純文字轉換，不特定於任何平台的語系檔格式。
 * - 輸入可以是 CRLF 或 LF 換行，輸出一律使用 LF。
 * - 呼叫端需提供符合上述格式的內容。此函式只檢查首尾行與結尾換行，不驗證每筆條目或 JSON 語法。
 *
 * @param original 要排序的語系檔內容。
 * @return 依 key 字典序排列且使用 LF 換行的內容。
 * @throws IllegalArgumentException [original] 首行不是左大括號，或末尾不是右大括號加換行時拋出。
 */
internal fun sortedLangFileText(original: String): String {
    val lines = original.withLfLineEndings().split("\n")
    require(lines.firstOrNull() == "{" && lines.getOrNull(lines.size - 2) == "}" && lines.lastOrNull() == "") {
        "Language file does not match the expected single-entry-per-line format"
    }
    val entries = lines.subList(1, lines.size - 2).map { it.removeSuffix(",") }
    val sortedEntries = entries.sortedBy { line -> line.substringAfter('"').substringBefore('"') }
    val body = sortedEntries.mapIndexed { index, line -> if (index == sortedEntries.lastIndex) line else "$line," }
    return buildList {
        add("{")
        addAll(body)
        add("}")
        add("")
    }.joinToString("\n")
}

/** 將 CRLF 換行統一為 LF。 */
private fun String.withLfLineEndings(): String = replace("\r\n", "\n")

/**
 * 合併目前載入的 project、catalog 模組與非 Gradle 平台索引。
 *
 * @param project 用於取得 root、已載入專案及平台 catalog 的 project。
 * @return 所有應存在 README.md 的檔案路徑集合。
 */
internal fun expectedModuleReadmes(project: Project): Set<File> {
    val root = project.rootDir
    val targets = PlatformTargetCatalog.loadAll(root)
    val catalogModules = targets.flatMap(PlatformTarget::modules)
    val directories = buildSet {
        add(root)
        project.rootProject.allprojects.mapTo(this) { it.projectDir }
        catalogModules.mapTo(this) { root.resolve(it) }
        targets.flatMap(PlatformTarget::exampleModules).mapTo(this) { root.resolve(it) }
        add(root.resolve("build-logic"))
        add(root.resolve("platform"))
        add(root.resolve("platform/minecraft"))
        add(root.resolve("example"))
        add(root.resolve("example/platform"))
        add(root.resolve("example/platform/minecraft"))
    }
    return directories.mapTo(linkedSetOf()) { it.resolve("README.md") }
}
