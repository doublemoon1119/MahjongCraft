package com.doublemoon1119.mahjongcraft.buildlogic.platform

import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.Internal
import org.gradle.api.tasks.Optional
import org.gradle.api.tasks.OutputFile
import org.gradle.api.tasks.TaskAction

/**
 * 寫出 CI 要逐一驗證的目標矩陣。
 *
 * - 沒有指定 [releaseTrain] 時是內建的 `core` 加上目錄中的每個平台目標。
 * - 指定 [releaseTrain] 時只有那條發布線的目標；`core` 表示只有內建的 `core`。每個產品的 CI 流程各自取自己的矩陣，同一個平台的
 *   另一個產品不會進入。
 * - 檔案是 GitHub Actions 矩陣可直接讀取的 JSON。目錄新增目標時，那條發布線的 CI 自動多驗證一格。
 */
abstract class WriteCiTargetMatrixTask : DefaultTask() {
    /** repository 根目錄。 */
    @get:Internal
    abstract val rootDirectory: DirectoryProperty

    /** `core` 使用的 Java toolchain 版本。 */
    @get:Input
    abstract val coreJavaToolchain: Property<Int>

    /** 只列出這條發布線的目標，由 Gradle 屬性 `ciReleaseTrain` 指定；沒有指定時列出全部。 */
    @get:Input
    @get:Optional
    abstract val releaseTrain: Property<String>

    /** 寫出的矩陣檔案。 */
    @get:OutputFile
    abstract val outputFile: RegularFileProperty

    /** 寫出的升級測試矩陣檔案，見 [ciUpgradeMatrix]。 */
    @get:OutputFile
    abstract val upgradeOutputFile: RegularFileProperty

    init {
        doNotTrackState("Reads the platform target catalog and module directories on every run")
    }

    /** 讀取目標目錄並寫出矩陣。 */
    @TaskAction
    fun write() {
        val targets = PlatformTargetCatalog.loadAll(rootDirectory.get().asFile)
        val file = outputFile.get().asFile
        file.parentFile.mkdirs()
        val selected = releaseTrain.orNull?.trim()?.takeIf(String::isNotEmpty)
        file.writeText(ciTargetMatrix(coreJavaToolchain.get(), targets, selected))
        logger.lifecycle("Wrote CI target matrix to {}", file)
        val upgrades = upgradeOutputFile.get().asFile
        upgrades.parentFile.mkdirs()
        upgrades.writeText(ciUpgradeMatrix(targets, selected))
        logger.lifecycle("Wrote CI upgrade matrix to {}", upgrades)
    }
}

/**
 * CI 目標矩陣的 JSON：`include` 中每個目標有目標 ID、要安裝的 JDK 版本，以及是否一起建置範例模組。
 *
 * @param coreJavaToolchain `core` 使用的 Java toolchain 版本。
 * @param targets 目錄中的平台目標。
 * @param releaseTrain 只列出這條發布線的目標，`core` 表示只有內建的 `core`；null 時列出 `core` 與全部平台目標。
 * @return 單行 JSON。
 * @throws GradleException 目錄中沒有 [releaseTrain] 的目標時拋出。
 */
internal fun ciTargetMatrix(coreJavaToolchain: Int, targets: List<PlatformTarget>, releaseTrain: String? = null): String = buildJsonObject {
    val includeCore = releaseTrain == null || releaseTrain == PlatformTargetCatalog.CORE_TARGET_ID
    val platformTargets = targets.filter { releaseTrain == null || it.releaseTrain == releaseTrain }
    if (!includeCore && platformTargets.isEmpty()) throw GradleException("No platform targets are declared for release train '$releaseTrain'")
    put(
        "include",
        buildJsonArray {
            if (includeCore) add(ciTarget(PlatformTargetCatalog.CORE_TARGET_ID, listOf(coreJavaToolchain), examples = false))
            platformTargets.forEach { target ->
                val javaToolchains = (listOf(target.javaToolchain) + target.additionalJavaToolchains).distinct()
                add(ciTarget(target.id, javaToolchains, examples = target.exampleModules.isNotEmpty()))
            }
        },
    )
}.toString()

/**
 * CI 升級測試矩陣的 JSON：`include` 中每一格是一組升級，有建立存檔的 `source`、開啟存檔的 `target`，以及兩者需要的 JDK 版本。
 *
 * - 依 catalog 中每個 target 的升級來源（[PlatformTarget.upgradeSources]）列出，順序與 target 及來源的順序相同。
 * - 指定 [releaseTrain] 時只列那條發布線的升級；`core` 或沒有任何升級時 `include` 為空。
 *
 * @param targets 目錄中的平台目標。
 * @param releaseTrain 只列出這條發布線的升級；null 時列出全部。
 * @return 單行 JSON。
 */
internal fun ciUpgradeMatrix(targets: List<PlatformTarget>, releaseTrain: String? = null): String = buildJsonObject {
    val byId = targets.associateBy(PlatformTarget::id)
    put(
        "include",
        buildJsonArray {
            targets.filter { releaseTrain == null || it.releaseTrain == releaseTrain }.forEach { target ->
                target.upgradeSources.forEach { sourceId ->
                    val source = byId.getValue(sourceId)
                    val javaToolchains = listOf(source, target).flatMap { listOf(it.javaToolchain) + it.additionalJavaToolchains }.distinct()
                    add(
                        buildJsonObject {
                            put("source", sourceId)
                            put("target", target.id)
                            put("javaToolchains", buildJsonArray { javaToolchains.forEach { add(JsonPrimitive(it)) } })
                        },
                    )
                }
            }
        },
    )
}.toString()

/**
 * 矩陣中的一格。
 *
 * @param target 目標 ID。
 * @param javaToolchains 這個目標要安裝的 JDK 版本：編譯用的 toolchain 在前，接著是建置工具另外需要的版本。
 * @param examples 是否一起建置範例模組。
 * @return 一格的 JSON 物件。
 */
private fun ciTarget(target: String, javaToolchains: List<Int>, examples: Boolean) = buildJsonObject {
    put("target", target)
    put("javaToolchains", buildJsonArray { javaToolchains.forEach { add(JsonPrimitive(it)) } })
    put("examples", examples)
}
