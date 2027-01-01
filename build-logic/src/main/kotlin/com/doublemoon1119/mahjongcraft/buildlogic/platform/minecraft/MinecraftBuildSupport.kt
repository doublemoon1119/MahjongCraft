package com.doublemoon1119.mahjongcraft.buildlogic.platform.minecraft

import com.doublemoon1119.mahjongcraft.buildlogic.platform.minecraft.autotest.AutotestRun
import com.doublemoon1119.mahjongcraft.buildlogic.platform.minecraft.resources.MERGED_MINECRAFT_JSON_RESOURCE_PATTERNS
import com.doublemoon1119.mahjongcraft.buildlogic.platform.minecraft.resources.MergeMinecraftJsonResourcesTask
import com.doublemoon1119.mahjongcraft.buildlogic.platform.minecraft.resources.VerifyPackagedMinecraftJsonResourcesTask
import org.gradle.api.GradleException
import org.gradle.api.Project
import org.gradle.api.artifacts.dsl.RepositoryHandler
import org.gradle.api.tasks.SourceSetContainer
import org.gradle.language.jvm.tasks.ProcessResources
import org.gradle.kotlin.dsl.getByType
import org.gradle.kotlin.dsl.maven
import org.jetbrains.kotlin.gradle.dsl.KotlinJvmProjectExtension
import java.io.File

/** Minecraft 開發工具專案的名稱：各 Minecraft 版本的 debug 模組與一起編譯它的載入器 debug 模組，產出不發布。 */
private val DEBUG_PROJECT_NAME: Regex = Regex("minecraft_v[0-9.]+_[a-z]+-debug")

/**
 * 判斷專案是否是某個 Minecraft 版本的開發工具模組。
 *
 * @param projectName 專案名稱，例如 `minecraft_v1.21.1_mod-debug`。
 * @return 是開發工具模組時為 true。
 */
internal fun isMinecraftDebugModule(projectName: String): Boolean = DEBUG_PROJECT_NAME.matches(projectName)

/**
 * 把另一個專案的原始碼與資源一起編譯並打包進這個模組。
 *
 * - 用於載入器模組納入版本 mod 模組等原始碼。那些模組的 JAR 使用 Mojang 名稱，各載入器要把它們與自己的程式一起轉成執行時
 *   的名稱。
 * - 提供原始碼的是 Minecraft 版本資料夾中的模組時（例如 `platform/minecraft/v1.20.1/mod`），跨版本共用的同名資料夾
 *   （[sharedVersionDirectories]）中相同位置的原始碼也一併納入。
 * - 不存在的資料夾會被略過。
 *
 * @param projectPath 提供原始碼的專案路徑。
 * @param sourceDirectory 相對於該專案的原始碼資料夾，例如 `src/main` 或 Kotlin 多平台模組的 `src/jvmMain`。
 */
fun Project.includeSourcesOf(projectPath: String, sourceDirectory: String = "src/main") {
    val provider = project(projectPath).projectDir
    (sharedVersionDirectories(provider) + provider).map { it.resolve(sourceDirectory) }.forEach { directory ->
        addMainSources(directory)
    }
}

/**
 * 把另一個專案中只給其他模組使用的測試原始碼，加入這個模組的測試一起編譯與執行。
 *
 * - 跨版本共用的同名資料夾中相同位置的測試也一併納入。
 * - 用於各載入器共用、但需要載入器提供部分內容才能執行的測試。提供原始碼的專案自己不編譯它們。
 *
 * @param projectPath 提供測試原始碼的專案路徑。
 * @param sourceDirectory 相對於該專案的 Kotlin 原始碼資料夾。
 */
fun Project.includeTestSourcesOf(projectPath: String, sourceDirectory: String) {
    val provider = project(projectPath).projectDir
    (sharedVersionDirectories(provider) + provider).map { it.resolve(sourceDirectory) }.forEach { directory ->
        extensions.getByType<KotlinJvmProjectExtension>().sourceSets.named("test").configure {
            kotlin.srcDir(directory)
        }
    }
}

/**
 * 讓 Minecraft 版本資料夾中的模組一起編譯跨版本共用的原始碼、資源與測試。
 *
 * - 例如 `platform/minecraft/v1.20.1/mod` 編譯 `platform/minecraft/mod` 的 `src/main` 與 `src/test`。
 * - 共用的資料夾本身不是 Gradle 專案，只能對某個 Minecraft 版本編譯。
 * - 兩個版本 API 不同的部分，放在各版本自己的資料夾。
 */
fun Project.includeSharedVersionSources() {
    val shared = sharedVersionDirectories(projectDir)
    check(shared.isNotEmpty()) { "$path is not in a Minecraft version folder or has no shared sources" }
    shared.forEach(::addSharedSources)
}

/**
 * 讓 Minecraft 版本資料夾中的載入器模組，一起編譯幾個載入器共用的原始碼、資源與測試。
 *
 * - 例如 `platform/minecraft/v1.20.1/forge` 與 `platform/minecraft/v1.21.1/neoforge` 都編譯
 *   `platform/minecraft/forge-neoforge` 的 `src/main` 與 `src/test`。
 * - 共用的資料夾本身不是 Gradle 專案，名稱列出使用它的載入器。
 *
 * @param name 共用資料夾的名稱，例如 `forge-neoforge`。
 */
fun Project.includeSharedLoaderSources(name: String) {
    val shared = projectDir.parentFile.parentFile.resolve(name)
    check(shared.isDirectory) { "$path has no shared sources in $shared" }
    addSharedSources(shared)
}

/**
 * 把共用資料夾的主程式、資源與測試加入這個模組。
 *
 * @param shared 共用資料夾，內含 `src/main` 與 `src/test`。
 */
private fun Project.addSharedSources(shared: File) {
    addMainSources(shared.resolve("src/main"))
    extensions.getByType<SourceSetContainer>().named("test").configure {
        resources.srcDir(shared.resolve("src/test/resources"))
    }
    extensions.getByType<KotlinJvmProjectExtension>().sourceSets.named("test").configure {
        kotlin.srcDir(shared.resolve("src/test/kotlin"))
    }
}

/**
 * Minecraft 版本資料夾中的模組要一起編譯的跨版本共用資料夾，以 `platform/minecraft/v1.20.1/mod` 為例：
 *
 * - `platform/minecraft/mod`：所有版本共用。
 * - `platform/minecraft/mod-v1.20.1-v1.21.1`：只有名稱列出的版本共用。
 *
 * @param moduleDirectory 模組資料夾。
 * @return 共用資料夾，所有版本共用的在前。模組不在 Minecraft 版本資料夾中或沒有共用資料夾時為空。
 */
fun sharedVersionDirectories(moduleDirectory: File): List<File> {
    val versionDirectory = moduleDirectory.parentFile ?: return emptyList()
    if (!VERSION_DIRECTORY.matches(versionDirectory.name)) return emptyList()
    val platformDirectory = versionDirectory.parentFile ?: return emptyList()
    val limited = platformDirectory.listFiles(File::isDirectory).orEmpty().filter { directory ->
        val versions = directory.name.removePrefix("${moduleDirectory.name}-").takeIf { it != directory.name }?.split('-').orEmpty()
        versionDirectory.name in versions && versions.all(VERSION_DIRECTORY::matches)
    }
    return listOf(platformDirectory.resolve(moduleDirectory.name)).filter(File::isDirectory) + limited.sortedBy(File::getName)
}

/**
 * 把一個原始碼資料夾中的 Java、Kotlin 與資源加入主程式。
 *
 * @param directory 原始碼資料夾，例如 `src/main`。
 */
private fun Project.addMainSources(directory: File) {
    extensions.getByType<SourceSetContainer>().named("main").configure {
        java.srcDir(directory.resolve("java"))
        resources.srcDir(directory.resolve("resources"))
    }
    extensions.getByType<KotlinJvmProjectExtension>().sourceSets.named("main").configure {
        kotlin.srcDir(directory.resolve("kotlin"))
    }
}

/** Minecraft 版本資料夾的名稱，例如 `v1.20.1`。 */
private val VERSION_DIRECTORY = Regex("""v\d+(\.\d+)+""")

/**
 * `mahjongcraftAutotest` 的值是否開啟自動測試，判定方式與 debug 模組讀取系統屬性時相同。
 *
 * - 沒有設定、空白、`false`（不分大小寫）：關閉。
 * - 其他值：開啟，值是要執行的步驟。
 *
 * @param value Gradle 屬性的值。沒有設定時為 null。
 * @return 開啟時為 true。
 */
internal fun isAutotestEnabled(value: String?): Boolean {
    val trimmed = value?.trim().orEmpty()
    return trimmed.isNotEmpty() && !trimmed.equals("false", ignoreCase = true)
}

/**
 * 開發執行要傳給遊戲的自動測試系統屬性，由 Gradle 屬性 `mahjongcraftAutotest` 決定。
 *
 * - `mahjongcraftAutotest` 的值原樣傳給 debug 模組，例如 `true` 執行全部步驟、`world,screens` 只執行列出的步驟。
 * - 另外傳入這個模組的名稱，例如 `minecraft_v1.20.1_fabric`，供報告記錄測試的目標。
 * - 另外傳入這一輪清單的路徑（[AutotestRun.MANIFEST_PROPERTY]），遊戲在執行時從清單讀出這一輪的識別碼。
 * - `mahjongcraftAutotestKeep` 指定保留最近幾次的報告，沒有指定時由 debug 模組使用預設值。
 * - `mahjongcraftAutotestAccelerate` 為 `true` 時，用戶端報告記錄這一輪是加速的一輪。沒有指定時為原速。
 * - `mahjongcraftAutotestShard` 為 `第幾份/總份數`（例如 `1/2`）時，用戶端只執行分給這一份的步驟。沒有指定時執行全部步驟。
 * - `mahjongcraftAutotestPlayEntry` 與 `mahjongcraftAutotestPlayFault` 選擇 `play` 步驟的情境，見 [AUTOTEST_PLAY_OPTIONS]；
 *   沒有指定時由 debug 模組使用預設情境。
 * - 另外傳入 [modProjects] 合併後的語系檔與聲音清單所在的資料夾（[AUTOTEST_MERGED_RESOURCES_PROPERTY]），遊戲據此檢查
 *   實際載入的翻譯與聲音完整。
 * - 自動測試沒有開啟時（[isAutotestEnabled]）為空，開發執行與平常相同。
 *
 * @param modProjects 這次開發執行載入的 MahjongCraft 本體 mod 模組。範例模組的執行要指定它載入的本體。
 * @return 系統屬性名稱與值。
 * @throws GradleException `mahjongcraftAutotestKeep` 不是正整數、`mahjongcraftAutotestAccelerate` 不是 true／false，
 *   `mahjongcraftAutotestShard` 不是可用的分法，或 `play` 步驟的情境不是可用的值時拋出。
 */
fun Project.autotestSystemProperties(modProjects: List<Project> = listOf(this)): Map<String, String> {
    val selection = providers.gradleProperty("mahjongcraftAutotest").orNull?.takeIf(::isAutotestEnabled) ?: return emptyMap()
    val play = AUTOTEST_PLAY_OPTIONS.mapNotNull { (gradleProperty, option) ->
        providers.gradleProperty(gradleProperty).orNull?.let { value ->
            if (value !in option.second) throw GradleException("$gradleProperty must be one of ${option.second}: $value")
            option.first to value
        }
    }
    val mergedResources = modProjects.joinToString(File.pathSeparator) { it.mergedMinecraftJsonResourcesDirectory().absolutePath }
    val shard = providers.gradleProperty("mahjongcraftAutotestShard").orNull?.let { value ->
        if (!isAutotestShard(value)) throw GradleException("mahjongcraftAutotestShard must look like 1/2, with the first number between 1 and the second: $value")
        "mahjongcraft.autotest.shard" to value
    }
    return autotestProperties(selection) + listOfNotNull(("mahjongcraft.autotest.accelerate" to "true").takeIf { autotestAccelerate() }, shard) + play +
        (AUTOTEST_MERGED_RESOURCES_PROPERTY to mergedResources)
}

/**
 * `mahjongcraftAutotestShard` 的值是否是可用的分法：`第幾份/總份數`，兩者都是整數，第幾份從 1 到總份數。
 *
 * @param value Gradle 屬性的值。
 * @return 可用時為 true。
 */
internal fun isAutotestShard(value: String): Boolean {
    val numbers = value.split('/').map { it.toIntOrNull() ?: return false }
    return numbers.size == 2 && numbers[0] in 1..numbers[1]
}

/** 傳給遊戲的系統屬性：合併後的語系檔與聲音清單所在的資料夾，以路徑分隔字元隔開。 */
private const val AUTOTEST_MERGED_RESOURCES_PROPERTY: String = "mahjongcraft.autotest.mergedResources"

/**
 * 模組合併後的語系檔與聲音清單所在的資料夾，見 [includeResourcesOf]。
 *
 * @return 資料夾。
 */
private fun Project.mergedMinecraftJsonResourcesDirectory(): File = layout.buildDirectory.dir("generated/mergedMinecraftJsonResources").get().asFile

/**
 * `play` 步驟的情境選項：Gradle 屬性對應到轉送的系統屬性與可用的值。
 *
 * - `mahjongcraftAutotestPlayEntry`：`active` 從牌桌上進行中的一場進入，`idle` 先結束那一場、從閒置的房間進入。
 * - `mahjongcraftAutotestPlayFault`：`none` 不注入失敗，`afterStart` 在固定的一場開局確認之後讓步驟失敗。
 */
private val AUTOTEST_PLAY_OPTIONS: Map<String, Pair<String, Set<String>>> = mapOf(
    "mahjongcraftAutotestPlayEntry" to ("mahjongcraft.autotest.playEntry" to setOf("active", "idle")),
    "mahjongcraftAutotestPlayFault" to ("mahjongcraft.autotest.playFault" to setOf("none", "afterStart")),
)

/**
 * `mahjongcraftAutotestAccelerate` 的值。
 *
 * @return 為 `true` 時為 true；沒有指定時為 false。
 * @throws GradleException 不是 true／false 時拋出。
 */
private fun Project.autotestAccelerate(): Boolean = providers.gradleProperty("mahjongcraftAutotestAccelerate").orNull?.let { value ->
    value.toBooleanStrictOrNull() ?: throw GradleException("mahjongcraftAutotestAccelerate must be true or false: $value")
} == true

/**
 * 啟用自動測試的遊戲要收到的系統屬性。
 *
 * - `mahjongcraftAutotestProfile` 只控制專用伺服器牌局步驟的量測：沒有指定或為 `true` 時量測，`false` 時關閉，用來估量測本身的開銷。
 *   客戶端的分段計時不受影響。
 *
 * @param selection 要執行的步驟，原樣傳給 debug 模組。
 * @return 系統屬性名稱與值。
 * @throws GradleException `mahjongcraftAutotestKeep` 不是正整數，或 `mahjongcraftAutotestProfile` 不是 true／false 時拋出。
 */
private fun Project.autotestProperties(selection: String): Map<String, String> {
    val keep = providers.gradleProperty("mahjongcraftAutotestKeep").orNull?.let { value ->
        value.toIntOrNull()?.takeIf { it >= 1 } ?: throw GradleException("mahjongcraftAutotestKeep must be a positive integer: $value")
    }
    val profile = providers.gradleProperty("mahjongcraftAutotestProfile").orNull?.let { value ->
        value.toBooleanStrictOrNull()?.toString() ?: throw GradleException("mahjongcraftAutotestProfile must be true or false: $value")
    }
    val manifest = rootProject.layout.buildDirectory.file(AutotestRun.MANIFEST_PATH).get().asFile.absolutePath
    return mapOf("mahjongcraft.autotest" to selection, "mahjongcraft.autotest.target" to name, AutotestRun.MANIFEST_PROPERTY to manifest) +
        listOfNotNull(keep?.let { "mahjongcraft.autotest.keep" to it.toString() }, profile?.let { "mahjongcraft.autotest.profile" to it })
}

/**
 * 自動測試與宣傳截圖的開發用戶端要加上的環境變數。
 *
 * - 讓 Minecraft 使用的音訊庫 OpenAL Soft 使用空輸出：聲音照常載入與播放，但聽不到。
 * - 不改動遊戲的音量或輸出裝置設定。
 * - 沒有設定 `mahjongcraftAutotest`、也沒有開啟宣傳截圖模式時為空。
 *
 * @return 環境變數名稱與值。
 */
fun Project.autotestClientEnvironment(): Map<String, String> =
    if (autotestSystemProperties().isEmpty() && !showcaseEnabled()) emptyMap() else mapOf("ALSOFT_DRIVERS" to "null")

/**
 * 自動測試的開發用戶端要加上的程式參數。
 *
 * - 固定玩家名稱：開發環境的玩家 UUID 由名稱決定，每次測試的玩家、房主與截圖中的名稱都相同。
 * - 固定視窗大小：每次的截圖可以互相比對。
 * - 沒有設定 `mahjongcraftAutotest` 時為空。
 *
 * @return 程式參數。
 */
fun Project.autotestClientArguments(): List<String> = if (autotestSystemProperties().isEmpty()) {
    emptyList()
} else {
    listOf("--username", "MahjongTest", "--width", "1920", "--height", "1080")
}

/**
 * 開發用戶端的執行目錄名稱，相對於模組資料夾。
 *
 * - 平常：`run/client`。
 * - 自動測試：獨立的 `run/autotest-client`，設定、世界與報告不會與平常的混在一起。
 * - 宣傳截圖：獨立的 `run/showcase-client`，理由與自動測試相同。
 *
 * @return 執行目錄名稱。
 */
fun Project.clientRunDirectory(): String = when {
    autotestSystemProperties().isNotEmpty() -> "run/autotest-client"
    showcaseEnabled() -> "run/showcase-client"
    else -> "run/client"
}

/**
 * `mahjongcraftShowcase` 的值是否開啟宣傳截圖模式。
 *
 * - `true`（不分大小寫，前後空白不計）：開啟。
 * - 其他值或沒有設定：關閉。
 *
 * @param value Gradle 屬性的值。沒有設定時為 null。
 * @return 開啟時為 true。
 */
internal fun isShowcaseEnabled(value: String?): Boolean = value?.trim().equals("true", ignoreCase = true)

/**
 * 這次建置是否開啟宣傳截圖模式，由 Gradle 屬性 `mahjongcraftShowcase` 決定（[isShowcaseEnabled]）。
 *
 * @return 開啟時為 true。
 */
fun Project.showcaseEnabled(): Boolean = isShowcaseEnabled(providers.gradleProperty("mahjongcraftShowcase").orNull)

/**
 * 宣傳截圖模式要傳給開發用戶端的系統屬性。
 *
 * - `mahjongcraft.showcase`：debug 模組讀到後，在遊戲啟動後自動拍攝宣傳截圖並關閉遊戲。
 * - `mahjongcraft.showcase.title`：後製時疊在 GitHub 預覽圖上的標題圖片，為倉庫中的 `docs/assets/branding/title.png`。
 * - 沒有開啟宣傳截圖模式時為空。
 *
 * @return 系統屬性名稱與值。
 */
fun Project.showcaseSystemProperties(): Map<String, String> = if (!showcaseEnabled()) {
    emptyMap()
} else {
    mapOf(
        "mahjongcraft.showcase" to "true",
        "mahjongcraft.showcase.title" to rootProject.file("docs/assets/branding/title.png").absolutePath,
    )
}

/**
 * 宣傳截圖模式的開發用戶端要加上的程式參數。
 *
 * - 固定玩家名稱與 UUID，介面圖中的玩家是原版預設外觀的史蒂夫。
 * - 固定 2560×1440 的視窗，截圖的大小與構圖每次相同。
 * - 沒有開啟宣傳截圖模式時為空。
 *
 * @return 程式參數。
 */
fun Project.showcaseClientArguments(): List<String> = if (!showcaseEnabled()) {
    emptyList()
} else {
    listOf("--username", "Steve", "--uuid", SHOWCASE_PLAYER_ID, "--width", "2560", "--height", "1440")
}

/** 宣傳截圖的玩家 UUID。原版依 UUID 挑選預設外觀，這個值對應寬手臂的史蒂夫。 */
private const val SHOWCASE_PLAYER_ID: String = "00000000-0000-0000-0000-000000000021"

/** 開發伺服器的執行目錄名稱，相對於模組資料夾。 */
const val SERVER_RUN_DIRECTORY: String = "run/server"

/** 伺服器自動測試的執行目錄名稱，相對於模組資料夾。測試世界、設定與報告不會與平常開發伺服器的混在一起。 */
const val AUTOTEST_SERVER_RUN_DIRECTORY: String = "run/autotest-server"

/**
 * 伺服器自動測試某一段要傳給伺服器的系統屬性。
 *
 * - 伺服器自動測試不需要 `mahjongcraftAutotest`，沒有設定時執行全部步驟。
 * - 設定了 `mahjongcraftAutotest` 時，它的值是要執行的步驟，與用戶端自動測試相同。
 * - `mahjongcraftAutotestKeep` 指定保留最近幾次的報告，沒有指定時由 debug 模組使用預設值。
 * - `mahjongcraftAutotestSprint` 為 `true` 時要求試驗：第一段的第一場對局以原版 `/tick sprint` 加速，用來估以刻計時的等待能省多少。
 *   兩段都收到這個屬性，報告都註明有要求；沒有 sprint 的版本或無法開始時，第一場對局的檢查失敗。沒有指定時不加速。
 * - `mahjongcraftAutotestAccelerate` 為 `true` 時，三個牌局步驟（第一場對局、重開後打完、無人操作結束）在等各桌回到房間期間提高刻速，
 *   有牌局在推進時改回原速；以伺服器刻計的玩家決策倒數也一起加快。兩段都收到這個屬性。不能調整刻速的版本這些步驟的檢查失敗；與 `mahjongcraftAutotestSprint` 同時開啟時，
 *   第一場對局的檢查失敗。沒有指定時不加速。
 *
 * @param phase 第幾段，[AUTOTEST_SERVER_START] 或 [AUTOTEST_SERVER_RESUME]。
 * @return 系統屬性名稱與值。
 * @throws GradleException `mahjongcraftAutotestKeep` 不是正整數，或 `mahjongcraftAutotestProfile`、`mahjongcraftAutotestSprint`、
 *   `mahjongcraftAutotestAccelerate` 不是 true／false 時拋出。
 */
fun Project.autotestServerSystemProperties(phase: String): Map<String, String> {
    val selection = providers.gradleProperty("mahjongcraftAutotest").orNull?.takeIf(::isAutotestEnabled) ?: "true"
    val sprint = providers.gradleProperty("mahjongcraftAutotestSprint").orNull?.let { value ->
        value.toBooleanStrictOrNull() ?: throw GradleException("mahjongcraftAutotestSprint must be true or false: $value")
    } == true
    val accelerate = autotestAccelerate()
    return autotestProperties(selection) + ("mahjongcraft.autotest.serverPhase" to phase) +
        listOfNotNull(
            ("mahjongcraft.autotest.sprint" to "true").takeIf { sprint },
            ("mahjongcraft.autotest.accelerate" to "true").takeIf { accelerate },
        )
}

/** 啟動故障測試的執行目錄名稱，相對於模組資料夾。 */
const val AUTOTEST_STARTUP_FAULT_RUN_DIRECTORY: String = "run/autotest-startup-fault"

/** 升級測試兩段共用的執行目錄，見 `registerAutotestUpgradeTasks`。 */
const val AUTOTEST_UPGRADE_RUN_DIRECTORY: String = "run/autotest-upgrade"

/** 升級測試建立地圖的段落。 */
const val AUTOTEST_UPGRADE_CREATE: String = "create"

/** 升級測試開啟升級後地圖並檢查的段落。 */
const val AUTOTEST_UPGRADE_CHECK: String = "check"

/**
 * 升級測試要傳給伺服器的系統屬性：段落與執行測試的模組名稱。
 *
 * @param phase [AUTOTEST_UPGRADE_CREATE] 或 [AUTOTEST_UPGRADE_CHECK]。
 * @return 系統屬性。
 */
fun Project.autotestUpgradeSystemProperties(phase: String): Map<String, String> =
    mapOf("mahjongcraft.autotest.upgrade" to phase, "mahjongcraft.autotest.target" to name)

/**
 * 啟動故障測試要傳給伺服器的系統屬性：debug 模組在存檔執行環境發布之後讓啟動失敗，並寫出證據。
 *
 * @return 系統屬性名稱與值。
 */
fun autotestStartupFaultSystemProperties(): Map<String, String> = mapOf("mahjongcraft.autotest.startupFault" to "true")

/** 伺服器自動測試的第一段：準備好的新世界上開局，打到一半關機。 */
const val AUTOTEST_SERVER_START: String = "start"

/** 伺服器自動測試的第二段：讀回第一段留下的世界，確認恢復後打完。 */
const val AUTOTEST_SERVER_RESUME: String = "resume"

/**
 * 把另一個專案的資源一起打包進這個模組，例如跨版本共用模組的材質與翻譯。
 *
 * - 語系檔與聲音清單在不同模組有同路徑的檔案，由 [MergeMinecraftJsonResourcesTask] 與這個模組自己的資源合併後打包；
 *   兩個模組有相同的 key 時建置失敗。
 * - 其他資源原樣打包。
 *
 * @param projectPath 提供資源的專案路徑。
 * @param sourceDirectory 相對於該專案的原始碼資料夾，例如 Kotlin 多平台模組的 `src/jvmMain`。
 */
fun Project.includeResourcesOf(projectPath: String, sourceDirectory: String) {
    val directory = project(projectPath).projectDir.resolve(sourceDirectory).resolve("resources")
    mergedMinecraftJsonResources()
    extensions.getByType<SourceSetContainer>().named("main").configure {
        resources.srcDir(directory)
    }
}

/**
 * 註冊合併這個模組語系檔與聲音清單的任務，並讓打包改從合併結果取這些檔案。已註冊時不做任何事。
 */
private fun Project.mergedMinecraftJsonResources() {
    if (MERGE_MINECRAFT_JSON_RESOURCES_TASK in tasks.names) return
    val main = extensions.getByType<SourceSetContainer>().named("main")
    val merge = tasks.register(MERGE_MINECRAFT_JSON_RESOURCES_TASK, MergeMinecraftJsonResourcesTask::class.java) {
        group = "build"
        description = "Merges the Minecraft language files and sound lists of the modules packaged into this mod."
        // 這個模組的所有資源資料夾，包括以 includeResourcesOf 加入的。
        resourceDirectories.from(main.map { it.resources.srcDirs })
        outputDirectory.set(mergedMinecraftJsonResourcesDirectory())
    }
    main.configure { resources.exclude(MERGED_MINECRAFT_JSON_RESOURCE_PATTERNS) }
    tasks.named(main.get().processResourcesTaskName, ProcessResources::class.java).configure { from(merge) }
    val verify = tasks.register(VERIFY_PACKAGED_MINECRAFT_JSON_RESOURCES_TASK, VerifyPackagedMinecraftJsonResourcesTask::class.java) {
        group = "verification"
        description = "Verifies the mod JAR contains every key of the merged Minecraft language files and sound lists."
        // 檢查實際發布的 JAR：Fabric 是重新映射後的 remapJar，Forge 是 reobfJar，NeoForge 是 jar。
        // 載入器外掛可能在這段設定之後才登記任務，所以在任務設定時才挑選。
        val modJarTask = MOD_JAR_TASKS.firstOrNull { it in tasks.names } ?: "jar"
        modJar.fileProvider(tasks.named(modJarTask).map { it.outputs.files.singleFile })
        resourceDirectories.from(main.map { it.resources.srcDirs })
    }
    tasks.named("check").configure { dependsOn(verify) }
}

/** 產生載入器實際發布 JAR 的任務，依優先順序：Fabric 的 remapJar、Forge 的 reobfJar。都沒有時用 jar。 */
private val MOD_JAR_TASKS: List<String> = listOf("remapJar", "reobfJar")

/** 驗證 mod JAR 含有完整語系檔與聲音清單的任務名稱。 */
private const val VERIFY_PACKAGED_MINECRAFT_JSON_RESOURCES_TASK: String = "verifyPackagedMinecraftJsonResources"

/** 合併語系檔與聲音清單的任務名稱。 */
private const val MERGE_MINECRAFT_JSON_RESOURCES_TASK: String = "mergeMinecraftJsonResources"

/**
 * 這個 Minecraft 版本的 mod 模組所用的 access transformer，例如 `:minecraft_v1.20.1_mod` 的那份。
 *
 * 模組放在 Minecraft 版本資料夾底下，例如 `platform/minecraft/v1.20.1/forge` 或範例的 `example/platform/minecraft/v1.20.1/mod`。
 * 版本取自上層資料夾的名稱。Forge 與以原版編譯的模組都讀這一份，本體在執行時也套用同一份。
 *
 * @return access transformer 檔案。
 */
fun Project.minecraftModAccessTransformer(): File =
    project(":minecraft_${projectDir.parentFile.name}_mod").file("src/main/resources/META-INF/accesstransformer.cfg")

/**
 * 不顯示 Forge 與 NeoForge 對原版寫法的過時警告。
 *
 * Forge 與 NeoForge 把部分原版寫法標成過時，要 mod 改用它們的寫法。與 Fabric 共用的程式只能用原版寫法。共用程式真正的
 * 過時寫法仍由以原版編譯的 mod 模組與 Fabric 的編譯提醒。
 */
fun Project.hideForgeDeprecationsOfVanillaApis() {
    extensions.getByType<KotlinJvmProjectExtension>().compilerOptions {
        freeCompilerArgs.addAll("-Xwarning-level=DEPRECATION:disabled", "-Xwarning-level=OVERRIDE_DEPRECATION:disabled")
    }
}

/** 加入 Kotlin for Forge 作者自己的 Maven 倉庫。它只提供 Kotlin for Forge 的套件，其他套件不會向它查詢。 */
fun RepositoryHandler.kotlinForForge() {
    exclusiveContent {
        forRepository { maven("https://thedarkcolour.github.io/KotlinForForge/") { name = "KotlinForForge" } }
        filter { includeGroup("thedarkcolour") }
    }
}

/** 加入 Modrinth 的 Maven 倉庫。它只提供 Modrinth 的套件，其他套件不會向它查詢。 */
fun RepositoryHandler.modrinth() {
    exclusiveContent {
        forRepository { maven("https://api.modrinth.com/maven") { name = "Modrinth" } }
        filter { includeGroup("maven.modrinth") }
    }
}
