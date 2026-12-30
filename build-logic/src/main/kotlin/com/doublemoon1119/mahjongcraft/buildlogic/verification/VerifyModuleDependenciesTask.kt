package com.doublemoon1119.mahjongcraft.buildlogic.verification

import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.Project
import org.gradle.api.artifacts.ProjectDependency
import org.gradle.api.provider.MapProperty
import org.gradle.api.provider.SetProperty
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.TaskAction

/**
 * 檢查模組之間的 Gradle 依賴方向，見 [moduleDependencyViolations]。
 *
 * 依賴在設定階段從各專案宣告的依賴收集，執行時不讀取 `Task.project`，因此相容於 configuration cache。
 */
abstract class VerifyModuleDependenciesTask : DefaultTask() {
    /** 各專案正式設定（名稱不含 `test`）宣告的專案依賴，以專案路徑表示。 */
    @get:Input
    abstract val productionDependencies: MapProperty<String, Set<String>>

    /** 各專案所有設定宣告的專案依賴，以專案路徑表示。 */
    @get:Input
    abstract val allDependencies: MapProperty<String, Set<String>>

    /** 只給測試使用的測試輔助模組的專案路徑。 */
    @get:Input
    abstract val testFixtureProjects: SetProperty<String>

    /** 屬於某個平台的專案的平台名稱，見 [owningPlatform]。 */
    @get:Input
    abstract val projectPlatforms: MapProperty<String, String>

    /** 執行檢查，有違規時列出每一條違規並失敗。 */
    @TaskAction
    fun verifyModuleDependencies() {
        val violations = moduleDependencyViolations(
            productionDependencies = productionDependencies.get(),
            allDependencies = allDependencies.get(),
            testFixtureProjects = testFixtureProjects.get(),
            projectPlatforms = projectPlatforms.get(),
        )
        if (violations.isNotEmpty()) {
            throw GradleException("Module dependencies break the architecture rules:\n" + violations.joinToString("\n") { "  - $it" })
        }
    }
}

/**
 * 找出違反模組依賴規則的依賴：
 *
 * - 核心模組的正式程式不依賴內建規則（`:mahjong-rules`）；核心模組的測試可以用內建規則跑。
 * - 內建規則以外的測試輔助模組（例如 `:mahjong-logic:mahjong-logic-testing`）不論正式或測試都不依賴內建規則。
 * - 測試輔助模組之外的專案，正式程式不依賴測試輔助模組。
 * - 平台的模組不論正式或測試，只有同一個平台的模組可以依賴。CI 因此可以略過沒有改到的平台。root project 只彙整各模組的報告，不受限制。
 *
 * @param productionDependencies 各專案正式設定宣告的專案依賴。
 * @param allDependencies 各專案所有設定宣告的專案依賴。
 * @param testFixtureProjects 測試輔助模組的專案路徑。
 * @param projectPlatforms 屬於某個平台的專案路徑對應的平台名稱；不在其中的專案由所有平台共用。
 * @return 每一條違規的說明，依專案路徑排序；沒有違規時為空清單。
 */
internal fun moduleDependencyViolations(
    productionDependencies: Map<String, Set<String>>,
    allDependencies: Map<String, Set<String>>,
    testFixtureProjects: Set<String>,
    projectPlatforms: Map<String, String>,
): List<String> = buildList {
    productionDependencies.toSortedMap().forEach { (project, dependencies) ->
        dependencies.sorted().forEach { dependency ->
            if (isCoreProject(project) && isUnder(dependency, RULES_PROJECT)) {
                add("$project: production code depends on the built-in rule module $dependency")
            }
            if (project !in testFixtureProjects && dependency in testFixtureProjects) {
                add("$project: production code depends on the test fixture module $dependency")
            }
        }
    }
    allDependencies.toSortedMap().filterKeys { it in testFixtureProjects && !isUnder(it, RULES_PROJECT) }.forEach { (project, dependencies) ->
        dependencies.filter { isUnder(it, RULES_PROJECT) }.sorted().forEach { dependency ->
            add("$project: a shared test fixture module depends on the built-in rule module $dependency")
        }
    }
    allDependencies.toSortedMap().filterKeys { it != ROOT_PROJECT }.forEach { (project, dependencies) ->
        dependencies.sorted().forEach { dependency ->
            val platform = projectPlatforms[dependency]
            if (platform != null && platform != projectPlatforms[project]) {
                add("$project: a module outside the platform $platform depends on its module $dependency")
            }
        }
    }
}

/**
 * 模組資料夾所屬的平台。
 *
 * - 平台的模組放在 `platform/<平台>`、`mahjong-rules/<規則>/platform/<平台>` 或 `example/platform/<平台>` 之下。
 * - 與 CI 的 `.github/actions/detect-changes/detect-platform-changes.sh` 使用相同的規則，兩者一起修改。
 *
 * @param directory 相對於 repository 根目錄的資料夾，以 `/` 分隔。
 * @return 平台資料夾的名稱；由所有平台共用時為 null。
 */
internal fun owningPlatform(directory: String): String? = PLATFORM_DIRECTORY.matchEntire(directory)?.groupValues?.get(1)

/**
 * 判斷專案是否是核心模組。
 *
 * @param path 專案路徑。
 * @return 是核心模組或其子專案時為 true。
 */
internal fun isCoreProject(path: String): Boolean = CORE_PROJECTS.any { isUnder(path, it) }

/**
 * 判斷專案路徑是否是指定專案或它的子專案。
 *
 * @param path 要判斷的專案路徑。
 * @param parent 上層專案路徑。
 * @return 相同或在其下時為 true。
 */
private fun isUnder(path: String, parent: String): Boolean = path == parent || path.startsWith("$parent:")

/**
 * 收集每個專案宣告的專案依賴。
 *
 * @param production 只收正式設定（名稱不含 `test`，不分大小寫）時為 true。
 * @return 專案路徑對應到它依賴的專案路徑；不含自己。
 */
internal fun Project.declaredProjectDependencies(production: Boolean): Map<String, Set<String>> =
    rootProject.allprojects.associate { project ->
        project.path to project.configurations
            .filter { !production || !it.name.contains("test", ignoreCase = true) }
            .flatMap { configuration -> configuration.dependencies.withType(ProjectDependency::class.java).map { it.path } }
            .filterTo(sortedSetOf()) { it != project.path }
    }

private const val RULES_PROJECT = ":mahjong-rules"

/** root project 的路徑。 */
private const val ROOT_PROJECT = ":"

/** 平台資料夾與它底下的資料夾，第一組是平台名稱。 */
private val PLATFORM_DIRECTORY = Regex("(?:mahjong-rules/[^/]+/|example/)?platform/([^/]+)(?:/.*)?")


/** 核心模組：不依賴任何承載平台或內建規則的函式庫。 */
private val CORE_PROJECTS: List<String> = listOf(
    ":mahjong-logic",
    ":mahjong-ai",
    ":mahjong-flow",
    ":mahjong-format",
    ":mahjong-extension",
    ":mahjong-storage",
)
