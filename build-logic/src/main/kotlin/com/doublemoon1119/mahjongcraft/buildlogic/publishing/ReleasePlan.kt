package com.doublemoon1119.mahjongcraft.buildlogic.publishing

import com.doublemoon1119.mahjongcraft.buildlogic.platform.PlatformTarget
import com.doublemoon1119.mahjongcraft.buildlogic.platform.PlatformTargetCatalog
import com.doublemoon1119.mahjongcraft.buildlogic.platform.modulePathToProjectPath
import kotlinx.serialization.Serializable
import org.gradle.api.GradleException

/** 開發中版本的後綴。 */
internal const val SNAPSHOT_SUFFIX: String = "-SNAPSHOT"

/** 版本名稱中，版本線 ID 之後的後綴。 */
internal const val VERSION_ALIAS_SUFFIX: String = "-version"

/**
 * 目前的版本可以發布的內容。
 *
 * @property schemaVersion 檔案格式的版本。
 * @property releases 可以發布的版本線，依 ID 排序。
 * @property skipped 沒有內容要發布的版本線，依 ID 排序。
 */
@Serializable
internal data class ReleasePlan(
    val schemaVersion: Int,
    val releases: List<PlannedRelease>,
    val skipped: List<SkippedRelease>,
)

/**
 * 一條版本線的一次發布。
 *
 * @property id 版本線 ID，例如 `logic` 或 `minecraft-mod`。
 * @property version 發布的版本。
 * @property tag 發布的 commit 上的 Git tag。
 * @property directory 放更新說明的資料夾，相對於 repository 根目錄。
 * @property publications 發布到 Maven 的內容，依完整名稱排序。
 * @property distributions 出安裝檔的平台 target，依 ID 排序。函式庫的版本線為空。
 */
@Serializable
internal data class PlannedRelease(
    val id: String,
    val version: String,
    val tag: String,
    val directory: String,
    val publications: List<PlannedPublication>,
    val distributions: List<PlannedDistribution>,
)

/**
 * 一份發布到 Maven 的內容。
 *
 * @property coordinates 完整名稱，格式為 `group:name:version`。
 * @property module 產生它的 Gradle project path。
 * @property producer 負責產生它的 target ID。多個 target 都能建置同一個模組時，只由其中一個產生。
 */
@Serializable
internal data class PlannedPublication(val coordinates: String, val module: String, val producer: String)

/**
 * 一個平台 target 給玩家安裝的檔案。
 *
 * @property target 產生檔案的 target ID。
 * @property platform 平台種類。
 * @property attributes 平台自行定義的屬性，例如 Minecraft 版本與載入器。
 */
@Serializable
internal data class PlannedDistribution(val target: String, val platform: String, val attributes: Map<String, String>)

/**
 * 不發布的版本線。
 *
 * @property id 版本線 ID。
 * @property version 目前的版本。
 * @property reason 不發布的原因。
 */
@Serializable
internal data class SkippedRelease(val id: String, val version: String, val reason: String)

/**
 * 由版本與發布設定算出發布計畫。
 *
 * - 開發中的版本，以及沒有任何內容要發布的版本線，列為略過。
 * - 只看目前的版本，不判斷它是否已經發布過。
 *
 * @param versions 每條版本線的版本，key 為 `libs` version catalog 的版本名稱。
 * @param publications 每個發布到 Maven 的模組的完整名稱，key 為 project path。
 * @param targets catalog 中全部的 target。
 * @param selectedTargets 這次建置選擇的 target ID。
 * @return 發布計畫。
 * @throws GradleException 發布線沒有版本、模組不屬於任何版本線、名稱的版本與版本線不同、兩個模組發布同一個名稱，或有 target
 *   載入要發布的版本線的模組卻沒有選到，計畫可能漏掉它的內容。
 */
internal fun releasePlan(
    versions: Map<String, String>,
    publications: Map<String, List<String>>,
    targets: List<PlatformTarget>,
    selectedTargets: Collection<String>,
): ReleasePlan {
    val trains = PlatformTargetCatalog.releaseTrains(targets)
    val publicationsByAlias = publications.entries.groupBy { (module, _) ->
        versionAliasOf(module, trains) ?: throw GradleException("$module is published but belongs to no version line")
    }
    val targetsByAlias = targets.groupBy { PlatformTargetCatalog.releaseTrainVersionAlias(it.releaseTrain) }
    (targetsByAlias.keys - versions.keys).takeIf { it.isNotEmpty() }?.let { missing ->
        throw GradleException("gradle/libs.versions.toml has no ${missing.sorted().joinToString()}")
    }
    val modulesByTarget = modulesByTarget(targets)
    val directories = versionLineDirectories(targets)
    val releases = mutableListOf<PlannedRelease>()
    val skipped = mutableListOf<SkippedRelease>()
    versions.toSortedMap().forEach { (alias, version) ->
        val id = alias.removeSuffix(VERSION_ALIAS_SUFFIX)
        val lineTargets = targetsByAlias[alias].orEmpty().sortedBy(PlatformTarget::id)
        val modules = publicationsByAlias[alias].orEmpty()
        // 沒有載入的模組是否發布無從得知，所以載入這條版本線任何模組的 target 都必須選到，包括內建規則的平台呈現。
        val unselected = modulesByTarget.filterValues { paths -> paths.any { versionAliasOf(it, trains) == alias } }.keys
            .map(PlatformTarget::id) - selectedTargets.toSet()
        when {
            version.endsWith(SNAPSHOT_SUFFIX) -> skipped += SkippedRelease(id, version, "version in development")
            unselected.isNotEmpty() ->
                throw GradleException("The release plan for $id needs every target with its modules; select these too: ${unselected.joinToString()}")
            modules.isEmpty() && lineTargets.isEmpty() -> skipped += SkippedRelease(id, version, "publishes nothing")
            else -> {
                releases += PlannedRelease(
                    id = id,
                    version = version,
                    tag = "$id/v$version",
                    directory = directories.getValue(alias),
                    publications = modules.flatMap { (module, coordinates) ->
                        coordinates.map { PlannedPublication(coordinates = it, module = module, producer = producerOf(module, modulesByTarget)) }
                    }.sortedBy(PlannedPublication::coordinates),
                    distributions = lineTargets.map { PlannedDistribution(it.id, it.platform, it.attributes.toSortedMap()) },
                )
            }
        }
    }
    val planned = releases.flatMap { release -> release.publications.map { release to it } }
    planned.firstOrNull { (release, publication) -> publication.coordinates.substringAfterLast(':') != release.version }?.let { (release, publication) ->
        throw GradleException("${publication.module} publishes ${publication.coordinates}, but ${release.id} is at ${release.version}")
    }
    planned.groupBy { it.second.coordinates }.values.firstOrNull { it.size > 1 }?.let { duplicates ->
        throw GradleException(
            "${duplicates.first().second.coordinates} is published more than once: ${duplicates.map { it.second.module }.sorted().joinToString()}",
        )
    }
    return ReleasePlan(schemaVersion = 1, releases = releases, skipped = skipped)
}

/**
 * 列出每個 target 載入的模組。
 *
 * @param targets catalog 中的 target。
 * @return 每個 target 載入的模組的 project path，依 target ID 排序。
 */
internal fun modulesByTarget(targets: List<PlatformTarget>): Map<PlatformTarget, Set<String>> =
    targets.sortedBy(PlatformTarget::id).associateWith { it.modules.mapTo(mutableSetOf(), ::modulePathToProjectPath) }

/**
 * 決定由哪個 target 產生模組的發布內容。
 *
 * @param module Gradle project path。
 * @param modulesByTarget 每個 target 載入的模組的 project path，依 target ID 排序。
 * @return 載入這個模組的第一個 target 的 ID，不論模組屬於哪條版本線；不需要平台 target 的核心模組為 core 的 ID。
 */
internal fun producerOf(module: String, modulesByTarget: Map<PlatformTarget, Set<String>>): String =
    modulesByTarget.entries.firstOrNull { module in it.value }?.key?.id ?: PlatformTargetCatalog.CORE_TARGET_ID
