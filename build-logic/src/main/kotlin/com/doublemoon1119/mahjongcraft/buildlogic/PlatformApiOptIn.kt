package com.doublemoon1119.mahjongcraft.buildlogic

import org.gradle.api.Project
import org.gradle.kotlin.dsl.withType
import org.jetbrains.kotlin.gradle.tasks.KotlinCompilationTask

/** 平台 API opt-in 標記的完整名稱。 */
internal const val PLATFORM_API_MARKER: String = "com.doublemoon1119.mahjongcraft.logic.MahjongCraftPlatformApi"

/** 略過「opt-in 標記找不到」警告的編譯參數，給看不到標記所在模組的編譯（例如建置邏輯測試的範例專案）使用。 */
private const val SUPPRESS_UNRESOLVED_MARKER_ARG: String = "-Xwarning-level=OPT_IN_REQUIREMENT_MARKER_IS_UNRESOLVED:disabled"

/** 扮演第三方擴充的專案：它們的正式程式碼只能使用擴充 API。 */
private const val BUNDLED_EXTENSIONS_PROJECT_PATH: String = ":mahjong-bundled-extensions"

/** 內建規則的專案路徑前綴。內建規則和第三方擴充一樣，正式程式碼只能使用擴充 API。 */
private const val RULES_PROJECT_PATH_PREFIX: String = ":mahjong-rules:"

/** 範例模組所在的資料夾，相對於 root project。 */
private const val EXAMPLE_DIRECTORY: String = "example"

/**
 * 讓 MahjongCraft 自己的編譯同意使用平台 API（[PLATFORM_API_MARKER]）。
 *
 * 扮演第三方擴充的正式程式碼（內建擴充、內建規則與範例）不同意，證明擴充只用擴充 API 就做得到；它們的測試可以組裝平台元件，
 * 所以同意。
 */
internal fun Project.configurePlatformApiOptIn() {
    val extensionSide = path == BUNDLED_EXTENSIONS_PROJECT_PATH ||
        path.startsWith(RULES_PROJECT_PATH_PREFIX) ||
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

/** 略過「opt-in 標記找不到」警告；平台 API 與原始寫入的設定都可能加上，只加一次（重複的參數會讓編譯失敗）。 */
internal fun KotlinCompilationTask<*>.suppressUnresolvedOptInMarker() {
    if (SUPPRESS_UNRESOLVED_MARKER_ARG !in compilerOptions.freeCompilerArgs.get()) {
        compilerOptions.freeCompilerArgs.add(SUPPRESS_UNRESOLVED_MARKER_ARG)
    }
}
