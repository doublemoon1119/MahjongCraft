package com.doublemoon1119.mahjongcraft.buildlogic.platform.minecraft.autotest

import com.doublemoon1119.mahjongcraft.buildlogic.platform.PlatformTarget
import com.doublemoon1119.mahjongcraft.buildlogic.platform.PlatformTargetCatalog
import com.doublemoon1119.mahjongcraft.buildlogic.platform.minecraft.autotestSystemProperties
import com.doublemoon1119.mahjongcraft.buildlogic.platform.modulePathToProjectPath
import org.gradle.api.GradleException
import org.gradle.api.Project
import org.gradle.api.tasks.TaskProvider

/**
 * 在根專案登記總任務 [AUTOTEST_SERVER_TASK]、[AUTOTEST_CLIENT_TASK] 與 `autotest`。
 *
 * - [AUTOTEST_SERVER_TASK] 執行所選目標各模組的伺服器自動測試，也就是各模組的同名任務。它不需要 `mahjongcraftAutotest`。
 * - [AUTOTEST_CLIENT_TASK] 執行所選目標各模組的用戶端自動測試，也就是各模組的同名任務。用戶端的執行目錄與啟動參數由
 *   `mahjongcraftAutotest` 決定，所以只有設定了它時才登記。
 * - `autotest` 執行所選目標全部模組的自動測試，也就是各模組的 [AUTOTEST_TARGET_TASK]。只有設定了 `mahjongcraftAutotest`
 *   時才登記。
 * - 同時執行的遊戲數量受 `mahjongcraftAutotestParallel` 限制。
 * - 全部結束後由 [AutotestSummaryTask] 寫出總報告，各份報告與診斷資料收在同一個資料夾：
 *   - [AUTOTEST_SERVER_TASK]：`build/reports/autotest-server/<開始時間>/summary.md`。
 *   - [AUTOTEST_CLIENT_TASK]：`build/reports/autotest-client/<開始時間>/summary.md`。
 *   - `autotest`：`build/reports/autotest/<開始時間>/summary.md`。
 * - 所選目標沒有對應的自動測試時，總任務不啟動任何遊戲並成功。
 * - [AUTOTEST_COMPARE_TASK] 不執行遊戲，比對 [AUTOTEST_SERVER_TASK] 已寫出的兩邊報告（[AutotestCompareTask]），兩邊各輪的識別碼
 *   由 `mahjongcraftCompareA`、`mahjongcraftCompareB` 指定，模式由 `mahjongcraftCompareModes` 指定。選填的
 *   `mahjongcraftCompareTargets`（目標目錄的識別碼，以逗號分隔）只比對其中幾個目標，`mahjongcraftCompareRevision` 要求兩邊都測
 *   這個完整提交。結果寫在 `build/reports/autotest-compare/`。
 * - [AUTOTEST_CLIENT_COMPARE_TASK] 以同樣的屬性比對 [AUTOTEST_CLIENT_TASK] 已寫出的兩邊報告，結果寫在
 *   `build/reports/autotest-compare-client/`。
 */
fun Project.registerAutotestAggregate() {
    registerAutotestCompare(
        name = AUTOTEST_COMPARE_TASK,
        kind = AutotestCompareTask.KIND_SERVER,
        summaryFolder = "reports/autotest-server",
        outputFolder = "reports/autotest-compare",
    )
    registerAutotestCompare(
        name = AUTOTEST_CLIENT_COMPARE_TASK,
        kind = AutotestCompareTask.KIND_CLIENT,
        summaryFolder = "reports/autotest-client",
        outputFolder = "reports/autotest-compare-client",
    )
    registerAutotestSummary(
        name = AUTOTEST_SERVER_TASK,
        summary = "Runs every selected target's automated server test and writes a summary.",
        moduleTask = AUTOTEST_SERVER_TASK,
        outputFolder = "reports/autotest-server",
    )
    if (autotestSystemProperties().isEmpty()) return
    registerAutotestSummary(
        name = AUTOTEST_CLIENT_TASK,
        summary = "Runs every selected target's automated client test and writes a summary.",
        moduleTask = AUTOTEST_CLIENT_TASK,
        outputFolder = "reports/autotest-client",
    )
    registerAutotestSummary(
        name = "autotest",
        summary = "Runs every selected target's automated tests and writes a summary.",
        moduleTask = AUTOTEST_TARGET_TASK,
        outputFolder = "reports/autotest",
    )
}

/**
 * 記下開始時間並開始新的一輪的根專案任務，沒有時建立。各個總任務與各個自動測試遊戲共用同一個。
 *
 * - Gradle 屬性 `mahjongcraftAutotestRunId` 指定這一輪的識別碼，沒有指定時在執行時產生。
 *
 * @return 任務。
 */
private fun Project.autotestStart(): TaskProvider<AutotestStartTask> = if (AUTOTEST_START_TASK in tasks.names) {
    tasks.named(AUTOTEST_START_TASK, AutotestStartTask::class.java)
} else {
    tasks.register(AUTOTEST_START_TASK, AutotestStartTask::class.java) {
        startFile.set(layout.buildDirectory.file("autotest/start.txt"))
        manifestFile.set(layout.buildDirectory.file(AutotestRun.MANIFEST_PATH))
        repositoryDirectory.set(layout.projectDirectory)
        runId.set(providers.gradleProperty("mahjongcraftAutotestRunId"))
    }
}

/**
 * 登記一個彙整各模組自動測試的總任務。
 *
 * - 總報告只保留最近幾份，份數由 `mahjongcraftAutotestKeep` 指定，預設 10。
 *
 * @param name 總任務名稱。
 * @param summary 總任務的說明。
 * @param moduleTask 各模組中要執行並彙整的 [AutotestTargetTask] 名稱。
 * @param outputFolder 總報告的根資料夾，相對於根專案的建置資料夾。
 */
private fun Project.registerAutotestSummary(
    name: String,
    summary: String,
    moduleTask: String,
    outputFolder: String,
) {
    val start = autotestStart()
    val targets = subprojects.map { project -> project.tasks.withType(AutotestTargetTask::class.java).matching { it.name == moduleTask } }
    val keep = providers.gradleProperty("mahjongcraftAutotestKeep").map(String::toInt).orElse(DEFAULT_SUMMARY_KEEP)
    tasks.register(name, AutotestSummaryTask::class.java) {
        group = "verification"
        description = summary
        dependsOn(start, targets)
        startFile.set(start.flatMap { it.startFile })
        manifestFile.set(start.flatMap { it.manifestFile })
        endRecords.putAll(provider { targets.flatMap { tasks -> tasks.flatMap { it.endRecords.get().entries } }.associate { it.key to it.value } })
        diagnosticRoots.putAll(
            provider { targets.flatMap { tasks -> tasks.flatMap { it.diagnosticRoots.get().entries } }.associate { it.key to it.value } },
        )
        outputRoot.set(layout.buildDirectory.dir(outputFolder))
        this.keep.set(keep)
    }
}

/**
 * 目標目錄中有伺服器自動測試的目標：每個有 `loader` 屬性的目標，由名稱等於載入器的模組執行伺服器自動測試，報告以該模組的
 * 專案名稱標示，例如 `platform/minecraft/v1.21.1/fabric` 是 `minecraft_v1.21.1_fabric`。
 *
 * @param catalog 整份目標目錄。
 * @return 目標的識別碼與報告中的名稱，依目錄順序。
 * @throws GradleException 一個目標沒有、或有多個名稱等於載入器的模組，或兩個目標對到同一個名稱時拋出。
 */
internal fun autotestServerTargets(catalog: List<PlatformTarget>): List<AutotestServerTarget> {
    val names = catalog.mapNotNull { target ->
        val loader = target.attributes["loader"] ?: return@mapNotNull null
        val modules = target.modules.filter { it.substringAfterLast('/') == loader }
        if (modules.size != 1) throw GradleException("Target ${target.id} needs exactly one $loader module: $modules")
        AutotestServerTarget(id = target.id, name = modulePathToProjectPath(modules.single()).substringAfterLast(':'))
    }
    // 兩個目標對到同一個報告名稱時，同一份報告會被兩個目標重複計算。
    val shared = names.groupBy({ it.name }, { it.id }).filterValues { it.size > 1 }
    if (shared.isNotEmpty()) throw GradleException("Targets share a server autotest report name: $shared")
    return names
}

/**
 * 用戶端報告中各目標的名稱：載入範例模組時用戶端測試由範例模組執行（見 [registerAutotestClientTasks]），報告以範例模組的
 * 專案名稱標示，例如 `example-minecraft_v1.21.1_fabric`。
 *
 * @param targets 目錄中各目標與載入器模組的名稱，見 [autotestServerTargets]。
 * @param projectExists 專案路徑是否存在。
 * @return 目標的識別碼與用戶端報告中的名稱，順序不變。
 */
internal fun autotestClientTargets(targets: List<AutotestServerTarget>, projectExists: (String) -> Boolean): List<AutotestServerTarget> =
    targets.map { target ->
        val example = exampleProjectPath(target.name)
        if (projectExists(example)) target.copy(name = example.removePrefix(":")) else target
    }

/** 比對兩邊伺服器自動測試報告的總任務名稱。 */
internal const val AUTOTEST_COMPARE_TASK: String = "compareAutotestServerRuns"

/** 比對兩邊用戶端自動測試報告的總任務名稱。 */
internal const val AUTOTEST_CLIENT_COMPARE_TASK: String = "compareAutotestClientRuns"

/** 預設保留的總報告份數，與各目標的報告相同。 */
private const val DEFAULT_SUMMARY_KEEP = 10

/**
 * 登記一個比對任務（[AutotestCompareTask]）。兩邊各輪的識別碼、模式、比對的目標與要求的提交都由同一組 Gradle 屬性指定。
 * 用戶端比對在載入範例模組時比對範例模組的報告，見 [autotestClientTargets]。
 *
 * @param name 任務名稱。
 * @param kind 報告的種類。
 * @param summaryFolder 總報告的根資料夾，相對於建置資料夾。
 * @param outputFolder 比對結果的根資料夾，相對於建置資料夾。
 */
private fun Project.registerAutotestCompare(name: String, kind: String, summaryFolder: String, outputFolder: String) {
    tasks.register(name, AutotestCompareTask::class.java) {
        group = "verification"
        description = "Compares two sets of automated $kind test runs without running the game."
        this.kind.set(kind)
        runsA.set(providers.gradleProperty("mahjongcraftCompareA"))
        runsB.set(providers.gradleProperty("mahjongcraftCompareB"))
        modes.set(providers.gradleProperty("mahjongcraftCompareModes"))
        val root = rootDir
        targets.set(
            provider {
                val catalogTargets = autotestServerTargets(PlatformTargetCatalog.loadAll(root))
                if (kind == AutotestCompareTask.KIND_CLIENT) {
                    autotestClientTargets(catalogTargets) { path -> rootProject.findProject(path) != null }
                } else {
                    catalogTargets
                }
            },
        )
        declaredTargets.set(providers.gradleProperty("mahjongcraftCompareTargets"))
        revision.set(providers.gradleProperty("mahjongcraftCompareRevision"))
        scenarioFile.set(layout.projectDirectory.file(AutotestScenarioDefinition.PATH))
        summaryRoot.set(layout.buildDirectory.dir(summaryFolder))
        outputRoot.set(layout.buildDirectory.dir(outputFolder))
    }
}
