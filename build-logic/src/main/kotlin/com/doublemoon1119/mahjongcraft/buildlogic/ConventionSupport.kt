package com.doublemoon1119.mahjongcraft.buildlogic

import com.doublemoon1119.mahjongcraft.buildlogic.platform.PlatformTargetsSettingsPlugin
import org.gradle.api.GradleException
import org.gradle.api.Project
import org.gradle.api.artifacts.VersionCatalogsExtension
import org.gradle.api.plugins.ExtensionAware
import org.gradle.api.tasks.compile.JavaCompile
import org.gradle.api.tasks.testing.Test
import org.gradle.api.tasks.testing.logging.TestExceptionFormat
import org.gradle.jvm.toolchain.JavaLanguageVersion
import org.gradle.jvm.toolchain.JavaToolchainService
import org.gradle.kotlin.dsl.configure
import org.gradle.kotlin.dsl.getByType
import org.gradle.kotlin.dsl.withType
import org.jetbrains.kotlin.gradle.dsl.JvmDefaultMode
import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import org.jetbrains.kotlin.gradle.dsl.KotlinJvmProjectExtension
import org.jetbrains.kotlin.gradle.dsl.KotlinMultiplatformExtension
import org.jetbrains.kotlin.gradle.dsl.KotlinVersion
import org.jetbrains.kotlin.gradle.tasks.KotlinCompilationTask
import org.jetbrains.kotlin.gradle.tasks.KotlinCompile

/**
 * 從 root version catalog 取得指定 version alias。
 *
 * @param alias 要查詢的 version catalog alias。
 */
internal fun Project.catalogVersion(alias: String): String = extensions.getByType<VersionCatalogsExtension>()
    .named("libs")
    .findVersion(alias)
    .orElseThrow { IllegalStateException("Missing version catalog alias: $alias") }
    .requiredVersion

/**
 * 將共用 JVM 編譯政策套用到 KMP 專案。
 *
 * @param toolchain 編譯與測試使用的 JDK toolchain 版本。
 * @param release 編譯輸出的 JVM bytecode release。
 * @param overrideDefaults 是否直接設定 release 與 jvmTarget。false 時以 convention 提供。
 */
internal fun Project.configureMultiplatformJvm(toolchain: Int, release: Int, overrideDefaults: Boolean) {
    extensions.configure<KotlinMultiplatformExtension> {
        jvmToolchain(toolchain)
    }
    configureCompilerTasks(toolchain, release, overrideDefaults)
}

/**
 * 將共用 JVM 編譯政策套用到 Kotlin JVM 專案。
 *
 * @param toolchain 編譯與測試使用的 JDK toolchain 版本。
 * @param release 編譯輸出的 JVM bytecode release。
 * @param overrideDefaults 是否直接設定 release 與 jvmTarget。false 時以 convention 提供。
 */
internal fun Project.configureKotlinJvm(toolchain: Int, release: Int, overrideDefaults: Boolean) {
    extensions.configure<KotlinJvmProjectExtension> {
        jvmToolchain(toolchain)
    }
    configureCompilerTasks(toolchain, release, overrideDefaults)
}

/**
 * 設定 Java/Kotlin bytecode release、Kotlin API 版本上限、測試 launcher 與失敗測試的輸出，並讓編譯警告使建置失敗。
 *
 * @param toolchain 測試 launcher 使用的 JDK toolchain 版本。
 * @param release Java 與 Kotlin 編譯輸出的 JVM bytecode release。
 * @param overrideDefaults 是否直接設定 release 與 jvmTarget。false 時以 convention 提供。
 */
private fun Project.configureCompilerTasks(toolchain: Int, release: Int, overrideDefaults: Boolean) {
    tasks.withType<JavaCompile>().configureEach {
        options.encoding = "UTF-8"
        options.compilerArgs.add("-Werror")
        if (overrideDefaults) options.release.set(release) else options.release.convention(release)
    }
    tasks.withType<KotlinCompile>().configureEach {
        compilerOptions {
            val target = JvmTarget.fromTarget(release.toString())
            if (overrideDefaults) jvmTarget.set(target) else jvmTarget.convention(target)
            jvmDefault.set(JvmDefaultMode.NO_COMPATIBILITY)
        }
    }
    // 程式只能使用執行環境提供的 Kotlin 標準函式庫中已有的 API；編譯器本身可以較新。
    val kotlinApiVersion = KotlinVersion.fromVersion(catalogVersion(KOTLIN_API_VERSION_ALIAS))
    tasks.withType<KotlinCompilationTask<*>>().configureEach {
        compilerOptions.apiVersion.set(kotlinApiVersion)
        compilerOptions.allWarningsAsErrors.set(true)
    }
    val toolchains = extensions.getByType<JavaToolchainService>()
    // 需要手動開啟的量測與壓力測試讀取這些環境變數；列為輸入，改變時測試才不會被判定為最新或從建置快取取用舊結果。
    val testEnvironment = providers.environmentVariablesPrefixedBy(TEST_ENVIRONMENT_PREFIX)
    tasks.withType<Test>().configureEach {
        javaLauncher.convention(
            toolchains.launcherFor {
                languageVersion.set(JavaLanguageVersion.of(toolchain))
            },
        )
        inputs.property("mahjongcraftEnvironment", testEnvironment)
        // 測試建立的暫存檔放在 build 目錄中，不累積在系統的暫存資料夾。
        isolateTestTemporaryDirectory()
        // runTest 預設以真實時間限制整個測試；機器較慢時結果會因此改變。卡住的測試在 CI 上交給驗證建置的停滯時限。
        systemProperty("kotlinx.coroutines.test.default_timeout", "Infinity")
        // 失敗的測試在終端與 CI 記錄中印出錯誤訊息、堆疊與所有原因，不必另外開測試報告；通過的測試輸出不變。
        testLogging {
            exceptionFormat = TestExceptionFormat.FULL
            showCauses = true
            showStackTraces = true
        }
    }
}

/**
 * 讀取 Settings plugin 發布的平台模組發布線。
 *
 * @return 以 project path 為 key 的發布線 ID。沒有套用 Settings plugin 的建置為空。
 */
@Suppress("UNCHECKED_CAST")
internal fun Project.releaseTrains(): Map<String, String> {
    val extras = gradleExtras()
    return if (extras.has(PlatformTargetsSettingsPlugin.RELEASE_TRAINS_EXTRA)) {
        extras.get(PlatformTargetsSettingsPlugin.RELEASE_TRAINS_EXTRA) as Map<String, String>
    } else {
        emptyMap()
    }
}

/** 測試讀取的環境變數共同的前綴。 */
private const val TEST_ENVIRONMENT_PREFIX: String = "MAHJONGCRAFT_"

/** `libs` version catalog 中 Kotlin API 版本上限的名稱。 */
internal const val KOTLIN_API_VERSION_ALIAS: String = "kotlin-api-version"

/**
 * 讀取這次建置要執行核心模組哪些環境的測試。
 *
 * @return 執行環境，以 Kotlin Multiplatform 的目標名稱表示；為 null 時執行每個環境的測試。
 */
internal fun Project.testedEnvironments(): Set<String>? {
    val extras = gradleExtras()
    @Suppress("UNCHECKED_CAST")
    return if (extras.has(PlatformTargetsSettingsPlugin.TESTED_ENVIRONMENTS_EXTRA)) extras.get(PlatformTargetsSettingsPlugin.TESTED_ENVIRONMENTS_EXTRA) as Set<String>? else null
}

/** 讀取 Settings plugin 為這個模組發布的 target Java toolchain。 */
internal fun Project.targetJavaToolchain(): Int = targetSetting<Int>(PlatformTargetsSettingsPlugin.TARGET_JAVA_TOOLCHAIN_EXTRA)

/**
 * 讀取 Settings plugin 為這個模組發布的 target 執行環境提供的函式庫版本。
 *
 * @return 以 `libs` version catalog 版本名稱為 key 的版本。
 * @throws GradleException 模組屬於多個提供不同函式庫的 target，沒有單一答案。
 */
internal fun Project.targetProvidedVersions(): Map<String, String> =
    targetSetting<Map<String, String>?>(PlatformTargetsSettingsPlugin.TARGET_PROVIDED_VERSIONS_EXTRA)
        ?: throw GradleException("$path belongs to several selected targets that provide different libraries at run time")

/**
 * 把測試的工作目錄放在 build 目錄中。測試期間 Minecraft 的記錄檔等以相對路徑建立的檔案可由 clean 移除。
 */
internal fun Project.isolateTestRunDirectory() {
    tasks.withType<Test>().configureEach {
        val testRunDirectory = layout.buildDirectory.dir("test-runs/$name")
        workingDir(testRunDirectory)
        doFirst {
            testRunDirectory.get().asFile.mkdirs()
        }
    }
}

/**
 * 讀取 Settings plugin 為這個模組發布的 target 位置：所屬 target 在整份 catalog 依 ID 排序後的位置，不受這次選了哪些 target
 * 影響。
 *
 * @return 從 0 開始的位置。
 * @throws GradleException 模組屬於多個 target，沒有單一位置。
 */
internal fun Project.targetIndex(): Int = targetSetting<Int?>(PlatformTargetsSettingsPlugin.TARGET_INDEX_EXTRA)
    ?: throw GradleException("$path belongs to several platform targets and has no single target index")

/** 讀取 Settings plugin 為這個模組發布的 target Java release。 */
internal fun Project.targetJavaRelease(): Int = targetSetting<Int>(PlatformTargetsSettingsPlugin.TARGET_JAVA_RELEASE_EXTRA)

/**
 * 讀取 Settings plugin 依 project path 為各模組發布的 target 設定。
 *
 * @param T 設定值的型別。
 * @param key Gradle extra 的 key。
 * @return 這個模組的設定值。
 * @throws GradleException 這個模組不屬於任何選擇的 target。
 */
@Suppress("UNCHECKED_CAST")
private fun <T> Project.targetSetting(key: String): T {
    val settings = gradleExtras().get(key) as Map<String, T>
    if (path !in settings) throw GradleException("$path is not a module of the selected platform targets")
    return settings.getValue(path)
}

/**
 * 這個模組是否屬於這次選擇的 target。
 *
 * - 平台 target：只有 target 與啟用的範例的模組。核心模組與 root project 不算。
 * - `core`，或沒有套用 Settings plugin 的建置：每個模組都算。
 *
 * @return 屬於選擇的 target 時為 `true`。
 */
internal fun Project.isTargetModule(): Boolean {
    val extras = gradleExtras()
    if (!extras.has(PlatformTargetsSettingsPlugin.TARGET_JAVA_RELEASE_EXTRA)) return true
    val modules = extras.get(PlatformTargetsSettingsPlugin.TARGET_JAVA_RELEASE_EXTRA) as Map<*, *>
    return modules.isEmpty() || path in modules
}

/** 讀取 Gradle instance 的 extra properties。 */
private fun Project.gradleExtras() = (gradle as ExtensionAware).extensions.extraProperties
