package com.doublemoon1119.mahjongcraft.buildlogic

import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.Project
import org.gradle.api.file.ConfigurableFileCollection
import org.gradle.api.provider.MapProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.InputFiles
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction
import org.gradle.kotlin.dsl.register
import org.gradle.kotlin.dsl.withType
import org.gradle.language.base.plugins.LifecycleBasePlugin
import org.gradle.work.DisableCachingByDefault
import org.jetbrains.kotlin.gradle.dsl.KotlinProjectExtension
import org.jetbrains.kotlin.gradle.tasks.KotlinCompilationTask

/** 直接寫入權威狀態的 opt-in 標記的完整名稱。 */
internal const val RAW_AUTHORITATIVE_WRITE_MARKER: String = "com.doublemoon1119.mahjongcraft.flow.server.state.RawAuthoritativeWrite"

/** 檢查原始寫入 opt-in 只出現在允許的編譯的任務名稱。 */
internal const val VERIFY_RAW_AUTHORITATIVE_WRITE_OPT_IN_TASK_NAME: String = "verifyRawAuthoritativeWriteOptIn"

/** 擁有原始寫入的 flow server 專案路徑。 */
private const val FLOW_SERVER_PROJECT_PATH: String = ":mahjong-flow:mahjong-flow-server"

/** 略過「opt-in 標記找不到」警告的編譯參數，給可能不依賴 flow server 的允許編譯使用。 */
private const val SUPPRESS_UNRESOLVED_MARKER_ARG: String = "-Xwarning-level=OPT_IN_REQUIREMENT_MARKER_IS_UNRESOLVED:disabled"

/** 檢查原始碼自行取得 opt-in 的 detekt 規則名稱。 */
internal const val RAW_WRITE_RULE_NAME: String = "RawAuthoritativeWriteOptIn"

/** 開發工具專案的名稱：各 Minecraft 版本的 debug 模組與一起編譯它的載入器 debug 模組，產出不發布。 */
private val DEBUG_PROJECT_NAME: Regex = Regex("minecraft_v[0-9.]+_[a-z]+-debug")

/**
 * 只讓允許的編譯 opt-in [RAW_AUTHORITATIVE_WRITE_MARKER]，並註冊 [VERIFY_RAW_AUTHORITATIVE_WRITE_OPT_IN_TASK_NAME]
 * 檢查沒有其他編譯以任何方式取得它。
 *
 * 允許的編譯（見 [rawWriteOptInAllowed]）由這裡加上 opt-in；檢查工作掛到 `check`，逐一檢查其他每個 Kotlin 編譯工作的
 * `optIn` 與自由編譯參數，以及其他每個原始碼集合的語言設定，見 [disallowedOptIns]。原始碼自行取得 opt-in 由 detekt 規則
 * `RawAuthoritativeWriteOptIn` 檢查；detekt 會遵從壓掉規則本身的 `@Suppress`，所以檢查工作另外掃描每個原始碼集合編譯的原始碼中的規則名稱。
 */
internal fun Project.configureRawAuthoritativeWriteOptIn() {
    tasks.withType<KotlinCompilationTask<*>>().configureEach {
        if (rawWriteOptInAllowed(project.path, project.name, name)) {
            compilerOptions.optIn.add(RAW_AUTHORITATIVE_WRITE_MARKER)
            // 不依賴 flow server 的測試編譯看不到標記，只略過這一個警告。
            if (project.path != FLOW_SERVER_PROJECT_PATH) compilerOptions.freeCompilerArgs.add(SUPPRESS_UNRESOLVED_MARKER_ARG)
        }
    }
    val verify = tasks.register<VerifyRawAuthoritativeWriteOptInTask>(VERIFY_RAW_AUTHORITATIVE_WRITE_OPT_IN_TASK_NAME) {
        group = LifecycleBasePlugin.VERIFICATION_GROUP
        description = "Checks that only allowed compilations opt in to raw authoritative writes."
        projectPath.set(project.path)
        optInsByCompilation.putAll(project.provider { project.disallowedOptIns() })
        kotlinSources.from(project.provider { project.extensions.findByType(KotlinProjectExtension::class.java)?.sourceSets.orEmpty().map { it.kotlin } })
    }
    tasks.named(LifecycleBasePlugin.CHECK_TASK_NAME) { dependsOn(verify) }
}

/**
 * 不允許 opt-in 原始寫入的編譯工作與原始碼集合各自的 opt-in 與編譯參數，見 [rawWriteOptInAllowed]。
 *
 * - 編譯工作：`optIn` 清單與自由編譯參數。
 * - 原始碼集合：語言設定的 opt-in。
 *
 * @return 以「task 名稱」或「source set 名稱」為鍵的值。
 */
private fun Project.disallowedOptIns(): Map<String, List<String>> {
    val compileTasks = tasks.withType<KotlinCompilationTask<*>>()
        .filterNot { rawWriteOptInAllowed(path, name, it.name) }
        .associate { "task ${it.name}" to it.compilerOptions.optIn.get() + it.compilerOptions.freeCompilerArgs.get() }
    val sourceSets = extensions.findByType(KotlinProjectExtension::class.java)?.sourceSets.orEmpty()
        .filterNot { rawWriteOptInAllowed(path, name, it.name) }
        .associate { "source set ${it.name}" to it.languageSettings.optInAnnotationsInUse.toList() }
    return compileTasks + sourceSets
}

/**
 * 判斷編譯是否可以 opt-in 原始寫入。
 *
 * - flow server 的全部編譯。
 * - 開發工具專案的全部編譯，見 [DEBUG_PROJECT_NAME]。
 * - 任何專案的測試編譯：名稱是 `test` 或含 `Test`（區分大小寫），例如 `compileTestKotlin`、`compileTestKotlinJvm`、`commonTest`、
 *   `jvmTest`；不含只是拼字裡有 test 的名稱，例如 `contest`。
 *
 * @param projectPath 專案路徑。
 * @param projectName 專案名稱。
 * @param compilation 編譯工作或原始碼集合的名稱。
 * @return 允許時為 true。
 */
internal fun rawWriteOptInAllowed(projectPath: String, projectName: String, compilation: String): Boolean =
    projectPath == FLOW_SERVER_PROJECT_PATH ||
        DEBUG_PROJECT_NAME.matches(projectName) ||
        compilation == "test" ||
        "Test" in compilation

/**
 * 從編譯參數或 opt-in 清單中找出原始寫入的 opt-in。
 *
 * @param values 編譯工作的 opt-in 清單與自由編譯參數，或原始碼集合的語言設定 opt-in。
 * @return 取得原始寫入 opt-in 的項目；沒有時為空。
 */
internal fun rawWriteOptIns(values: List<String>): List<String> = values.filter { RAW_AUTHORITATIVE_WRITE_MARKER in it }

/** 確認不允許的編譯沒有 opt-in 原始寫入，原始碼也沒有壓掉檢查它的規則，見 [configureRawAuthoritativeWriteOptIn]。 */
@DisableCachingByDefault(because = "Checks configuration values; there is nothing to cache.")
abstract class VerifyRawAuthoritativeWriteOptInTask : DefaultTask() {
    /** 專案路徑，只用於錯誤訊息。 */
    @get:Input
    abstract val projectPath: Property<String>

    /** 不允許的編譯工作與原始碼集合各自的 opt-in 與編譯參數。 */
    @get:Input
    abstract val optInsByCompilation: MapProperty<String, List<String>>

    /** 專案每個 Kotlin 原始碼集合編譯的原始碼，包括專案資料夾以外的共用原始碼，例如各 Minecraft 版本共用的 `platform/minecraft/mod`。 */
    @get:InputFiles
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val kotlinSources: ConfigurableFileCollection

    /**
     * 有任何不允許的編譯取得原始寫入 opt-in，或原始碼提到規則名稱（例如以 `@Suppress` 壓掉規則）時失敗。
     *
     * @throws GradleException 列出違規的編譯與原始碼位置。
     */
    @TaskAction
    fun verify() {
        val compilations = optInsByCompilation.get().mapNotNull { (compilation, values) ->
            rawWriteOptIns(values).takeIf { it.isNotEmpty() }?.let { "$compilation: ${it.joinToString()}" }
        }
        val sources = kotlinSources.files.sorted().flatMap { file ->
            file.readLines().mapIndexedNotNull { index, line -> "${file.path}:${index + 1}".takeIf { RAW_WRITE_RULE_NAME in line } }
        }
        val violations = compilations + sources
        if (violations.isNotEmpty()) {
            throw GradleException(
                "${projectPath.get()} opts in to raw authoritative writes outside the allowed compilations; " +
                    "use a named flow entry instead:\n" + violations.joinToString("\n"),
            )
        }
    }
}
