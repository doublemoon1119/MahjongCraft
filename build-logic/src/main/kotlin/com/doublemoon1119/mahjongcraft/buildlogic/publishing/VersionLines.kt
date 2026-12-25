package com.doublemoon1119.mahjongcraft.buildlogic.publishing

import com.doublemoon1119.mahjongcraft.buildlogic.platform.PlatformTarget
import com.doublemoon1119.mahjongcraft.buildlogic.platform.PlatformTargetCatalog
import com.doublemoon1119.mahjongcraft.buildlogic.platform.modulePathToProjectPath
import org.gradle.api.Project
import org.gradle.api.artifacts.VersionCatalogsExtension

/** 核心模組的版本線：Gradle project path 的開頭對應 `libs` version catalog 的版本名稱。 */
private val CORE_VERSION_LINES: Map<String, String> = mapOf(
    ":mahjong-logic" to "logic-version",
    ":mahjong-ai" to "ai-version",
    ":mahjong-flow" to "flow-version",
    ":mahjong-format" to "format-version",
    ":mahjong-extension" to "extension-api-version",
    ":mahjong-rules" to "rules-version",
    ":mahjong-storage" to "storage-version",
    ":example" to "extension-api-version",
)

/**
 * 取得模組使用的版本名稱。
 *
 * @param projectPath Gradle project path。
 * @param releaseTrains 平台模組所屬的發布線，key 為 project path。
 * @return `libs` version catalog 的版本名稱。模組不屬於任何版本線時為 null。
 */
internal fun versionAliasOf(projectPath: String, releaseTrains: Map<String, String>): String? =
    releaseTrains[projectPath]?.let(PlatformTargetCatalog::releaseTrainVersionAlias)
        ?: CORE_VERSION_LINES.entries.firstOrNull { (prefix, _) -> projectPath == prefix || projectPath.startsWith("$prefix:") }?.value

/**
 * 取得模組資料夾使用的版本名稱。
 *
 * @param module 模組資料夾，相對於 repository 根目錄，例如 `platform/minecraft/common`。
 * @param releaseTrains 平台模組所屬的發布線，key 為 project path。
 * @return `libs` version catalog 的版本名稱。模組不屬於任何版本線，例如沒有 target 使用的平台模組，為 null。
 */
internal fun versionAliasOfModule(module: String, releaseTrains: Map<String, String>): String? {
    val isPlatformModule = module.startsWith("platform/") || module.startsWith("mahjong-rules/") && "/platform/" in module
    return versionAliasOf(if (isPlatformModule) modulePathToProjectPath(module) else ":" + module.replace('/', ':'), releaseTrains)
}

/**
 * 取得原始碼檔案使用的版本名稱。
 *
 * 幾個平台模組共用的原始碼資料夾本身不是模組，改依它所在的版本線資料夾判斷。
 *
 * @param path 檔案路徑，相對於 repository 根目錄，例如 `platform/minecraft/common/src/commonMain/kotlin/A.kt`。
 * @param targets catalog 中全部的 target。
 * @return `libs` version catalog 的版本名稱。不屬於任何版本線，或同一個資料夾有好幾條版本線而無法判斷時為 null。
 */
internal fun versionAliasOfSource(path: String, targets: List<PlatformTarget>): String? =
    versionAliasOfModule(path.substringBefore("/src/"), PlatformTargetCatalog.releaseTrains(targets))
        ?: versionLineDirectories(targets).filterValues { path.startsWith("$it/") }.keys.singleOrNull()

/**
 * 找出每條版本線放更新說明的資料夾。
 *
 * @param targets catalog 中全部的 target。
 * @return 以版本名稱為 key 的資料夾，相對於 repository 根目錄。平台發布線使用它的平台的資料夾。
 */
internal fun versionLineDirectories(targets: List<PlatformTarget>): Map<String, String> {
    val core = CORE_VERSION_LINES.entries.distinctBy { it.value }.associate { (prefix, alias) -> alias to prefix.removePrefix(":") }
    return core + targets.associate { PlatformTargetCatalog.releaseTrainVersionAlias(it.releaseTrain) to "platform/${it.platform}" }
}

/**
 * 從 `libs` version catalog 讀取核心版本線與平台發布線的版本。
 *
 * @param project 提供 root version catalog 的 project。
 * @param platformTrains target 宣告的發布線 ID。
 * @return 以版本名稱為 key 的版本。catalog 沒有的平台發布線不在其中。
 */
internal fun versionLineVersions(project: Project, platformTrains: Collection<String>): Map<String, String> {
    val catalog = project.extensions.getByType(VersionCatalogsExtension::class.java).named("libs")
    val core = CORE_VERSION_LINES.values.distinct().associateWith { name -> catalog.findVersion(name).get().requiredVersion }
    val platform = platformTrains.map(PlatformTargetCatalog::releaseTrainVersionAlias)
        .mapNotNull { name -> catalog.findVersion(name).orElse(null)?.let { name to it.requiredVersion } }
    return core + platform
}
