package com.doublemoon1119.mahjongcraft.buildlogic

import org.gradle.api.Project
import java.nio.file.Path
import org.gradle.kotlin.dsl.withType
import org.jetbrains.kotlin.gradle.tasks.KotlinCompilationTask

/** 平台 API opt-in 標記的完整名稱。 */
internal const val PLATFORM_API_MARKER: String = "com.doublemoon1119.mahjongcraft.logic.MahjongCraftPlatformApi"

/** 略過「opt-in 標記找不到」警告的編譯參數，給看不到標記所在模組的編譯（例如建置邏輯測試的範例專案）使用。 */
private const val SUPPRESS_UNRESOLVED_MARKER_ARG: String = "-Xwarning-level=OPT_IN_REQUIREMENT_MARKER_IS_UNRESOLVED:disabled"

/** 內建規則的專案路徑前綴。內建規則和第三方擴充一樣，正式程式碼只能使用擴充 API。 */
private const val RULES_PROJECT_PATH_PREFIX: String = ":mahjong-rules:"

/**
 * 測試輔助模組的資料夾名稱。測試輔助模組放在它所輔助的模組群組底下：
 *
 * - 群組的下一層，例如 `mahjong-logic/testing`、`mahjong-flow/testing`、`mahjong-rules/testing`；
 * - 單一規則的在規則資料夾下，例如 `mahjong-rules/riichi/testing`。
 */
private const val TEST_FIXTURES_DIRECTORY: String = "testing"

/** 範例模組所在的資料夾，相對於 root project。 */
private const val EXAMPLE_DIRECTORY: String = "example"

/**
 * 讓 MahjongCraft 自己的編譯同意使用平台 API（[PLATFORM_API_MARKER]）。
 *
 * 扮演第三方擴充的正式程式碼（內建規則與範例）不同意，證明擴充只用擴充 API 就做得到；它們的測試與測試輔助模組
 * 可以組裝平台元件，所以同意。
 */
internal fun Project.configurePlatformApiOptIn() {
    val extensionSide = (path.startsWith(RULES_PROJECT_PATH_PREFIX) && !isTestFixturesModule()) ||
        projectDir.toPath().startsWith(rootProject.rootDir.toPath().resolve(EXAMPLE_DIRECTORY))
    tasks.withType<KotlinCompilationTask<*>>().configureEach {
        if (platformApiOptInAllowed(extensionSide, name)) {
            compilerOptions.optIn.add(PLATFORM_API_MARKER)
            suppressUnresolvedOptInMarker()
        }
    }
}

/**
 * 判斷編譯是否同意使用平台 API。
 *
 * @param extensionSide 專案是否扮演第三方擴充。
 * @param compilation Kotlin 編譯工作名稱，例如 `compileKotlinJvm`、`compileTestKotlin`。
 * @return 不是第三方擴充的專案，或擴充專案的測試編譯時為 true。
 */
internal fun platformApiOptInAllowed(extensionSide: Boolean, compilation: String): Boolean =
    !extensionSide || TEST_COMPILATION_TASK.matches(compilation)

/** 測試編譯工作的名稱：`Test` 之後緊接 `Kotlin`，例如 `compileTestKotlin`、`compileTestKotlinJvm`。 */
private val TEST_COMPILATION_TASK: Regex = Regex("compile\\w*TestKotlin\\w*")

/**
 * 判斷專案是否是測試輔助模組（見 [TEST_FIXTURES_DIRECTORY]）。
 *
 * 它只給測試使用，和測試一樣可以組裝平台元件與使用核心的 `internal` 套件，不量覆蓋率，正式程式碼也不得依賴它。
 *
 * @return 專案目錄是測試輔助資料夾時為 true。
 */
internal fun Project.isTestFixturesModule(): Boolean =
    isTestFixturesDirectory(rootProject.rootDir.toPath(), projectDir.toPath())

/**
 * 判斷目錄是否是測試輔助模組目錄：名稱是 [TEST_FIXTURES_DIRECTORY]，位在 root 下第二或第三層。
 *
 * @param root root project 目錄。
 * @param directory 要判斷的模組目錄。
 * @return 是測試輔助資料夾時為 true。
 */
internal fun isTestFixturesDirectory(root: Path, directory: Path): Boolean {
    if (!directory.startsWith(root) || directory == root) return false
    val relative = root.relativize(directory)
    return relative.nameCount in 2..3 && relative.getName(relative.nameCount - 1).toString() == TEST_FIXTURES_DIRECTORY
}

/** 略過「opt-in 標記找不到」警告；平台 API 與原始寫入的設定都可能加上，只加一次（重複的參數會讓編譯失敗）。 */
internal fun KotlinCompilationTask<*>.suppressUnresolvedOptInMarker() {
    if (SUPPRESS_UNRESOLVED_MARKER_ARG !in compilerOptions.freeCompilerArgs.get()) {
        compilerOptions.freeCompilerArgs.add(SUPPRESS_UNRESOLVED_MARKER_ARG)
    }
}
