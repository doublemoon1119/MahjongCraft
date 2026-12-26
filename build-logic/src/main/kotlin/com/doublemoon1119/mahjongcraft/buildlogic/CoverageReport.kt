package com.doublemoon1119.mahjongcraft.buildlogic

import kotlinx.kover.gradle.plugin.dsl.KoverProjectExtension
import org.gradle.api.GradleException
import org.gradle.api.Project
import org.gradle.kotlin.dsl.configure

/** 開啟測試覆蓋率量測的 Gradle property，值見 [CoverageScope]。 */
internal const val COVERAGE_PROPERTY: String = "mahjongcraftCoverage"

/** Kover 的 plugin ID。 */
internal const val KOVER_PLUGIN_ID: String = "org.jetbrains.kotlinx.kover"

/** 根專案列出要合併的模組所用的 Kover 設定名稱。 */
private const val KOVER_CONFIGURATION: String = "kover"

/**
 * 合併報告不列入的類別：開發專用的 debug 模組的程式都放在名稱含 `debug` 一段的套件，不隨模組發布。
 *
 * debug 模組仍套用 Kover，它們的測試照樣量測到的發布程式仍算進報告。
 */
internal const val DEBUG_CLASSES_PATTERN: String = "com.doublemoon1119.mahjongcraft.*.debug.*"

/**
 * 合併報告不列入的類別：建置時由 SQLDelight 從 `.sq` 檔產生的程式，都在名稱含 `sqlite.db` 一段的套件。沒有用到的產生碼不是缺少測試。
 */
internal const val GENERATED_DATABASE_CLASSES_PATTERN: String = "com.doublemoon1119.mahjongcraft.*.sqlite.db.*"

/**
 * 在開啟 [COVERAGE_PROPERTY] 時，讓 Kotlin 模組套用 Kover。
 *
 * - Kover 讓模組的每個測試任務都帶著量測 agent，測試因此變慢。沒有開啟時不套用，平常的建置與測試不受影響。
 * - 測試輔助模組（[isTestFixturesModule]）提供測試用的替身，不套用。
 * - 範圍是 [CoverageScope.TARGET] 時，只有所選 target 自己的模組（[isTargetModule]）套用。
 */
internal fun Project.configureCoverage() {
    val measured = when (coverageScope()) {
        CoverageScope.NONE -> false
        CoverageScope.ALL -> true
        CoverageScope.TARGET -> isTargetModule()
    }
    if (measured && !isTestFixturesModule()) pluginManager.apply(KOVER_PLUGIN_ID)
}

/**
 * 在開啟 [COVERAGE_PROPERTY] 時，讓根專案合併所有套用 Kover 的模組。
 *
 * - 根專案的 `koverHtmlReport` 與 `koverXmlReport` 執行這些模組的測試，報告寫在 `build/reports/kover/`。
 * - 報告只算專案自己寫的發布程式，不列入 [DEBUG_CLASSES_PATTERN] 的 debug 程式與 [GENERATED_DATABASE_CLASSES_PATTERN] 的產生碼。範例模組的程式都在
 *   `com.doublemoon1119.mahjongcraft.example` 套件下，在報告中可以單獨查看。
 */
fun Project.registerCoverageAggregate() {
    if (!coverageEnabled()) return
    pluginManager.apply(KOVER_PLUGIN_ID)
    extensions.configure<KoverProjectExtension> {
        reports.filters.excludes.classes(DEBUG_CLASSES_PATTERN, GENERATED_DATABASE_CLASSES_PATTERN)
    }
    subprojects.forEach { module ->
        module.pluginManager.withPlugin(KOVER_PLUGIN_ID) { dependencies.add(KOVER_CONFIGURATION, module) }
    }
}

/** 這次建置是否開啟覆蓋率量測，不論範圍。 */
internal fun Project.coverageEnabled(): Boolean = coverageScope() != CoverageScope.NONE

/**
 * 這次建置量測覆蓋率的範圍。
 *
 * @return 由 [COVERAGE_PROPERTY] 指定的範圍。
 * @throws GradleException [COVERAGE_PROPERTY] 不是可用的值。
 */
private fun Project.coverageScope(): CoverageScope = coverageScope(providers.gradleProperty(COVERAGE_PROPERTY).orNull)

/**
 * 解析量測覆蓋率的範圍。
 *
 * @param property [COVERAGE_PROPERTY] 的值。沒有指定時為 null。
 * @return 對應的範圍，沒有指定時為 [CoverageScope.NONE]。
 * @throws GradleException property 不是任何範圍的值。
 */
internal fun coverageScope(property: String?): CoverageScope {
    if (property == null) return CoverageScope.NONE
    return CoverageScope.entries.firstOrNull { it.value == property }
        ?: throw GradleException("Invalid -P$COVERAGE_PROPERTY='$property'; expected ${CoverageScope.entries.joinToString(transform = CoverageScope::value)}")
}

/**
 * 量測覆蓋率的範圍。
 *
 * @property value [COVERAGE_PROPERTY] 對應的值。
 */
internal enum class CoverageScope(val value: String) {
    /** 不量測。 */
    NONE("false"),

    /** 每個模組。 */
    ALL("true"),

    /** 只有所選 target 自己的模組。`core` 時與 [ALL] 相同。 */
    TARGET("target"),
}
