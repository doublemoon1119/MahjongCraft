package com.doublemoon1119.mahjongcraft.buildlogic.publishing

import com.doublemoon1119.mahjongcraft.buildlogic.PUBLISHED_LIBRARY_PLUGIN_ID
import com.doublemoon1119.mahjongcraft.buildlogic.platform.PlatformTarget
import com.doublemoon1119.mahjongcraft.buildlogic.platform.PlatformTargetCatalog
import com.doublemoon1119.mahjongcraft.buildlogic.platform.PlatformTargetsSettingsPlugin
import com.doublemoon1119.mahjongcraft.buildlogic.platform.minecraft.publishing.PUBLISHED_MINECRAFT_API_PLUGIN_ID
import kotlinx.serialization.json.Json
import org.gradle.api.DefaultTask
import org.gradle.api.Project
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.plugins.ExtensionAware
import org.gradle.api.provider.ListProperty
import org.gradle.api.provider.MapProperty
import org.gradle.api.publish.PublishingExtension
import org.gradle.api.publish.maven.MavenPublication
import org.gradle.api.publish.plugins.PublishingPlugin
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.Internal
import org.gradle.api.tasks.OutputFile
import org.gradle.api.tasks.TaskAction
import org.gradle.work.DisableCachingByDefault
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/** 寫出發布計畫的任務名稱。 */
internal const val WRITE_RELEASE_PLAN_TASK_NAME: String = "writeReleasePlan"

/** 把 [releasePlan] 算出的發布計畫寫成 JSON，供發布流程決定要發布什麼。失敗時不留下上一次的計畫。 */
@DisableCachingByDefault(because = "Only writes a small file")
abstract class WriteReleasePlanTask : DefaultTask() {
    /** repository 根目錄。 */
    @get:Internal
    abstract val rootDirectory: DirectoryProperty

    /** 每條版本線的版本，key 為 `libs` version catalog 的版本名稱。 */
    @get:Input
    abstract val versions: MapProperty<String, String>

    /** 每個發布到 Maven 的模組的完整名稱，key 為 project path。 */
    @get:Input
    abstract val publications: MapProperty<String, List<String>>

    /** 這次建置選擇的 target ID。 */
    @get:Input
    abstract val selectedTargets: ListProperty<String>

    /** 寫出的計畫。 */
    @get:OutputFile
    abstract val outputFile: RegularFileProperty

    init {
        // target 檔案不是宣告的輸入，因此每次都重新計算。
        outputs.upToDateWhen { false }
    }

    /** 算出並寫出計畫。 */
    @TaskAction
    fun write() {
        val output = outputFile.get().asFile.toPath()
        Files.deleteIfExists(output)
        val plan = releasePlan(
            versions = versions.get(),
            publications = publications.get(),
            targets = PlatformTargetCatalog.loadAll(rootDirectory.get().asFile),
            selectedTargets = selectedTargets.get(),
        )
        val temporary = temporaryDir.resolve("plan.json").apply { writeText(PLAN_JSON.encodeToString(ReleasePlan.serializer(), plan) + "\n") }
        Files.move(temporary.toPath(), output, StandardCopyOption.REPLACE_EXISTING)
        plan.releases.forEach { logger.lifecycle("${it.tag}: ${it.publications.size} publications, ${it.distributions.size} distributions") }
        plan.skipped.forEach { logger.lifecycle("${it.id} ${it.version} skipped: ${it.reason}") }
    }

    private companion object {
        /** 計畫檔案的格式。 */
        val PLAN_JSON = Json { prettyPrint = true }
    }
}

/** 在根專案登記 [WRITE_RELEASE_PLAN_TASK_NAME]，收集每個發布到 Maven 的模組的完整名稱。 */
fun Project.registerReleasePlan() {
    val plan = tasks.register(WRITE_RELEASE_PLAN_TASK_NAME, WriteReleasePlanTask::class.java) {
        group = PublishingPlugin.PUBLISH_TASK_GROUP
        description = "Writes what the current versions release: tags, Maven publications and platform distributions."
        rootDirectory.set(layout.projectDirectory)
        versions.set(
            provider { versionLineVersions(this@registerReleasePlan, PlatformTargetCatalog.loadAll(rootDir).map(PlatformTarget::releaseTrain).distinct()) },
        )
        selectedTargets.set(
            provider {
                @Suppress("UNCHECKED_CAST")
                (gradle as ExtensionAware).extensions.extraProperties[PlatformTargetsSettingsPlugin.SELECTED_TARGET_IDS_EXTRA] as List<String>
            },
        )
        outputFile.set(layout.buildDirectory.file("release/plan.json"))
    }
    subprojects.forEach { module ->
        listOf(PUBLISHED_LIBRARY_PLUGIN_ID, PUBLISHED_MINECRAFT_API_PLUGIN_ID).forEach { plugin ->
            module.pluginManager.withPlugin(plugin) {
                val coordinates = module.provider {
                    module.extensions.getByType(PublishingExtension::class.java).publications.withType(MavenPublication::class.java)
                        .map { "${it.groupId}:${it.artifactId}:${it.version}" }.sorted()
                }
                plan.configure { publications.put(module.path, coordinates) }
            }
        }
    }
}
