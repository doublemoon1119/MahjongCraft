package com.doublemoon1119.mahjongcraft.buildlogic.platform.minecraft.autotest

import com.doublemoon1119.mahjongcraft.buildlogic.platform.PlatformTarget
import com.doublemoon1119.mahjongcraft.buildlogic.platform.PlatformTargetCatalog
import com.doublemoon1119.mahjongcraft.buildlogic.platform.minecraft.AUTOTEST_UPGRADE_RUN_DIRECTORY
import com.doublemoon1119.mahjongcraft.buildlogic.targetIndex
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import org.gradle.api.GradleException
import org.gradle.api.Project
import org.gradle.api.logging.Logger
import org.gradle.api.tasks.JavaExec
import java.io.File
import java.time.Duration
import java.util.UUID

/**
 * 跨 Minecraft 版本開啟地圖的升級測試：較舊的 target 建立地圖，較新的 target 開啟同一份地圖並檢查 MahjongCraft 的資料。
 *
 * - [CREATE_TASK]：準備執行目錄，執行建立地圖的伺服器，依報告判定後把地圖與報告放到根專案的 `build/autotest-upgrade/<target ID>`。
 * - [CHECK_TASK]：以 Gradle 屬性 [SOURCE_PROPERTY] 指定建立地圖的 target，那個 target 必須列在這個 target 的升級來源。
 *   準備執行目錄並放入那份地圖，執行檢查的伺服器，依報告判定後把報告放到 `build/autotest-upgrade/<來源>-to-<target ID>`。
 * - 兩段各自在自己的 Gradle 執行中跑，每次只載入一個 target；地圖由同一個工作區的根專案 build 目錄交接。
 * - 兩段使用專用的執行目錄 [AUTOTEST_UPGRADE_RUN_DIRECTORY]，連接埠是伺服器自動測試的連接埠再加 [UPGRADE_PORT_OFFSET]。
 * - 遵守同時執行數的限制。伺服器超過 [UPGRADE_RUN_TIMEOUT] 還沒結束時由 Gradle 終止，判定任務因沒有報告而失敗。
 *
 * @param createRunTask 建立地圖的伺服器執行任務名稱。
 * @param checkRunTask 檢查地圖的伺服器執行任務名稱。
 * @throws GradleException `mahjongcraftAutotestServerPort` 不是有效的連接埠，或模組不只屬於一個 target 時拋出。
 */
fun Project.registerAutotestUpgradeTasks(createRunTask: String, checkRunTask: String) {
    val runDirectory = layout.projectDirectory.dir(AUTOTEST_UPGRADE_RUN_DIRECTORY).asFile
    val upgradeRoot = rootProject.layout.buildDirectory.dir(UPGRADE_OUTPUT_FOLDER).get().asFile
    val port = autotestServerPort(offset = UPGRADE_PORT_OFFSET)
    val repository = rootDir
    val index = targetIndex()
    val source = providers.gradleProperty(SOURCE_PROPERTY)
    val prepareCreate = tasks.register("prepareAutotestUpgradeCreate") {
        group = "verification"
        description = "Prepares the run directory of the world upgrade test's create phase."
        doNotTrackState("Deletes and rewrites a local run directory")
        doLast { AutotestUpgradeDirectories.prepare(runDirectory = runDirectory, port = port, logger = logger) }
    }
    val prepareCheck = tasks.register("prepareAutotestUpgradeCheck") {
        group = "verification"
        description = "Puts the world of the source target, given by -P$SOURCE_PROPERTY, into the check phase's run directory."
        doNotTrackState("Deletes and rewrites a local run directory")
        doLast {
            val sourceId = upgradeSource(source.orNull, ownTarget(repository, index))
            val created = upgradeRoot.resolve(sourceId)
            AutotestUpgradeDirectories.prepare(runDirectory = runDirectory, port = port, logger = logger, created = created)
        }
    }
    listOf(createRunTask to prepareCreate, checkRunTask to prepareCheck).forEach { (run, prepare) ->
        tasks.named(run) {
            dependsOn(prepare)
            (this as? JavaExec)?.timeout?.set(UPGRADE_RUN_TIMEOUT)
        }
        limitAutotestRun(run, startsRun = false)
    }
    tasks.register(CREATE_TASK) {
        group = "verification"
        description = "Creates a world for the world upgrade test and keeps it for the newer targets that upgrade from this one."
        dependsOn(createRunTask)
        doNotTrackState("Judges the evidence of the server it ran")
        doLast {
            val target = ownTarget(repository, index)
            AutotestUpgradeDirectories.collectCreated(runDirectory = runDirectory, destination = upgradeRoot.resolve(target.id))
            logger.lifecycle("World upgrade test: created a world on {} in {}", target.id, upgradeRoot.resolve(target.id))
        }
    }
    tasks.register(CHECK_TASK) {
        group = "verification"
        description = "Opens the world created by the target given with -P$SOURCE_PROPERTY and checks the MahjongCraft data in it."
        dependsOn(checkRunTask)
        doNotTrackState("Judges the evidence of the server it ran")
        doLast {
            val target = ownTarget(repository, index)
            val sourceId = upgradeSource(source.orNull, target)
            val destination = upgradeRoot.resolve("$sourceId-to-${target.id}")
            AutotestUpgradeDirectories.collectChecked(runDirectory = runDirectory, destination = destination)
            logger.lifecycle("World upgrade test: {} opened the world of {}; report in {}", target.id, sourceId, destination)
        }
    }
}

/**
 * 讀取這個模組所屬的 target。位置與 Settings plugin 相同，依整份 catalog 的 ID 排序。
 *
 * @param repository repository 根目錄。
 * @param index 這個模組的 target 位置。
 * @return 所屬的 target。
 */
private fun ownTarget(repository: File, index: Int): PlatformTarget = PlatformTargetCatalog.loadAll(repository).sortedBy(PlatformTarget::id)[index]

/**
 * 確認指定的升級來源。
 *
 * @param value Gradle 屬性 [AutotestUpgradeDirectories.SOURCE_PROPERTY] 的值。
 * @param target 開啟地圖的 target。
 * @return 來源 target ID。
 * @throws GradleException 沒有指定，或不是 [target] 的升級來源時拋出。
 */
internal fun upgradeSource(value: String?, target: PlatformTarget): String {
    val sourceId = value?.trim()?.takeIf(String::isNotEmpty)
        ?: throw GradleException("Name the target whose world to open with -P$SOURCE_PROPERTY; ${target.id} upgrades from ${target.upgradeSources}")
    if (sourceId !in target.upgradeSources) throw GradleException("${target.id} does not upgrade from $sourceId; it upgrades from ${target.upgradeSources}")
    return sourceId
}

/**
 * 判定一段升級測試的報告。
 *
 * @param text 報告的文字。
 * @param runId 準備任務寫入的本輪識別碼。
 * @param phase 這一段的名稱。
 * @return 沒通過的原因，依檢查順序。通過時為空。
 */
internal fun upgradeReportFailures(text: String, runId: String, phase: String): List<String> {
    val report = runCatching { REPORT_JSON.decodeFromString(UpgradeReport.serializer(), text) }.getOrElse { return listOf("The report is unreadable: ${it.message}") }
    return buildList {
        if (report.runId != runId) add("The report belongs to run ${report.runId}, not $runId")
        if (report.phase != phase) add("The report is for the ${report.phase} phase, not $phase")
        report.checks.filterNot(UpgradeCheck::passed).forEach { add("${it.name}${it.detail?.let { detail -> ": $detail" }.orEmpty()}") }
        if (isEmpty() && !report.passed) add("The $phase phase did not finish")
    }
}

/** 升級測試的執行目錄與交接的資料夾。 */
internal object AutotestUpgradeDirectories {
    /** 指定建立地圖的 target 的 Gradle 屬性。 */
    const val SOURCE_PROPERTY: String = "mahjongcraftUpgradeSource"

    /** 執行目錄中升級測試的資料夾，與遊戲內的測試相同。 */
    private const val OUTPUT_FOLDER = "autotest-upgrade"

    /** 本輪識別碼的檔名，與遊戲內的測試相同。 */
    private const val RUN_ID_FILE = "run-id.txt"

    /** 一段報告的檔名，與遊戲內的測試相同。 */
    private const val REPORT_FILE = "report.json"

    /** 檢查那一段讀取的建立報告的檔名，與遊戲內的測試相同；也是交接資料夾中建立報告的檔名。 */
    private const val CREATED_FILE = "created.json"

    /** 交接資料夾中地圖的資料夾名稱。 */
    private const val WORLD_FOLDER = "world"

    /**
     * 重設執行目錄並寫入本輪識別碼。檢查那一段另外放入建立的地圖與報告。
     *
     * @param runDirectory 升級測試的執行目錄。
     * @param port 伺服器使用的連接埠。
     * @param logger 印出 EULA 警告的 logger。
     * @param created 建立那一段交接的資料夾。建立那一段為 null。
     * @throws GradleException 交接的資料夾沒有地圖或報告時拋出。
     */
    fun prepare(runDirectory: File, port: Int, logger: Logger, created: File? = null) {
        if (created != null && (!created.resolve(WORLD_FOLDER).isDirectory || !created.resolve(CREATED_FILE).isFile)) {
            throw GradleException("No world was created in $created; run $CREATE_TASK on the source target first")
        }
        val output = runDirectory.resolve(OUTPUT_FOLDER)
        output.deleteRecursively()
        PrepareAutotestServerTask.prepareDirectory(directory = runDirectory, port = port, logger = logger)
        output.mkdirs()
        if (created != null) {
            created.resolve(WORLD_FOLDER).copyRecursively(runDirectory.resolve(PrepareAutotestServerTask.LEVEL_NAME))
            created.resolve(CREATED_FILE).copyTo(output.resolve(CREATED_FILE))
        }
        output.resolve(RUN_ID_FILE).writeText(UUID.randomUUID().toString())
    }

    /**
     * 判定建立那一段，通過時把地圖與報告放到交接的資料夾。
     *
     * @param runDirectory 升級測試的執行目錄。
     * @param destination 交接的資料夾，先清空。
     * @throws GradleException 沒有報告或報告沒通過時拋出，訊息列出原因。
     */
    fun collectCreated(runDirectory: File, destination: File) {
        val report = judge(runDirectory, phase = "create")
        destination.deleteRecursively()
        runDirectory.resolve(PrepareAutotestServerTask.LEVEL_NAME).copyRecursively(destination.resolve(WORLD_FOLDER))
        report.copyTo(destination.resolve(CREATED_FILE))
    }

    /**
     * 判定檢查那一段，並把報告放到結果的資料夾。
     *
     * @param runDirectory 升級測試的執行目錄。
     * @param destination 結果的資料夾，先清空。
     * @throws GradleException 沒有報告或報告沒通過時拋出，訊息列出原因。
     */
    fun collectChecked(runDirectory: File, destination: File) {
        val output = runDirectory.resolve(OUTPUT_FOLDER)
        destination.deleteRecursively()
        destination.mkdirs()
        output.resolve(REPORT_FILE).takeIf(File::isFile)?.copyTo(destination.resolve(REPORT_FILE))
        output.resolve(CREATED_FILE).takeIf(File::isFile)?.copyTo(destination.resolve(CREATED_FILE))
        judge(runDirectory, phase = "check")
    }

    /**
     * 讀取並判定一段的報告。
     *
     * @param runDirectory 升級測試的執行目錄。
     * @param phase 這一段的名稱。
     * @return 通過的報告檔案。
     * @throws GradleException 沒有報告或報告沒通過時拋出，訊息列出原因。
     */
    private fun judge(runDirectory: File, phase: String): File {
        val output = runDirectory.resolve(OUTPUT_FOLDER)
        val report = output.resolve(REPORT_FILE)
        if (!report.isFile) throw GradleException("The world upgrade test's $phase phase wrote no report in $output; see the server log in $runDirectory/logs")
        val failures = upgradeReportFailures(report.readText(), output.resolve(RUN_ID_FILE).readText().trim(), phase)
        if (failures.isNotEmpty()) throw GradleException("The world upgrade test's $phase phase failed:\n" + failures.joinToString("\n") { "- $it" })
        return report
    }
}

/**
 * 判定需要的報告欄位。
 *
 * @property runId 本輪識別碼。
 * @property phase 這一段的名稱。
 * @property passed 這一段是否跑完而且全部通過。
 * @property checks 這一段的檢查。
 */
@Serializable
private data class UpgradeReport(val runId: String, val phase: String, val passed: Boolean, val checks: List<UpgradeCheck>)

/**
 * 報告中的一項檢查。
 *
 * @property name 檢查內容。
 * @property passed 是否通過。
 * @property detail 補充說明。沒有時為 null。
 */
@Serializable
private data class UpgradeCheck(val name: String, val passed: Boolean, val detail: String? = null)

/** 讀取報告的 JSON 格式，忽略判定用不到的欄位。 */
private val REPORT_JSON = Json { ignoreUnknownKeys = true }

/** 指定建立地圖的 target 的 Gradle 屬性。 */
private const val SOURCE_PROPERTY: String = AutotestUpgradeDirectories.SOURCE_PROPERTY

/** 建立地圖的任務名稱。 */
internal const val CREATE_TASK: String = "autotestUpgradeCreate"

/** 開啟地圖並檢查的任務名稱。 */
internal const val CHECK_TASK: String = "autotestUpgradeCheck"

/** 根專案 build 目錄中交接地圖與放結果的資料夾。 */
private const val UPGRADE_OUTPUT_FOLDER = "autotest-upgrade"

/** 升級測試的連接埠與伺服器自動測試相差的值，與啟動故障測試的錯開。 */
private const val UPGRADE_PORT_OFFSET = 200

/** 升級測試每一段伺服器的最長執行時間。正常情況下每一段在一分鐘內結束。 */
private val UPGRADE_RUN_TIMEOUT: Duration = Duration.ofMinutes(15)
