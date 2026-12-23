package com.doublemoon1119.mahjongcraft.buildlogic.publishing

import com.doublemoon1119.mahjongcraft.buildlogic.CONSUMER_PROJECT_PATH
import com.doublemoon1119.mahjongcraft.buildlogic.CONSUMER_TARGETS_PROPERTY
import com.doublemoon1119.mahjongcraft.buildlogic.ExpectedLibrariesArgument
import com.doublemoon1119.mahjongcraft.buildlogic.MINECRAFT_CONSUMER_PROJECT_PATH
import com.doublemoon1119.mahjongcraft.buildlogic.PUBLISHED_LIBRARY_PLUGIN_ID
import com.doublemoon1119.mahjongcraft.buildlogic.platform.PlatformTargetCatalog
import com.doublemoon1119.mahjongcraft.buildlogic.platform.PlatformTargetsSettingsPlugin
import com.doublemoon1119.mahjongcraft.buildlogic.platform.minecraft.publishing.PUBLISHED_MINECRAFT_API_PLUGIN_ID
import com.doublemoon1119.mahjongcraft.buildlogic.publishing.compatibility.MAVEN_CENTRAL_MIRROR_URL
import com.doublemoon1119.mahjongcraft.buildlogic.publishing.compatibility.MAVEN_CENTRAL_URL
import com.doublemoon1119.mahjongcraft.buildlogic.publishing.compatibility.VERIFY_RELEASED_LIBRARIES_TASK_NAME
import com.doublemoon1119.mahjongcraft.buildlogic.publishing.compatibility.VerifyReleasedLibrariesTask
import com.doublemoon1119.mahjongcraft.buildlogic.publishing.compatibility.testBaselineExtension
import com.doublemoon1119.mahjongcraft.buildlogic.runConsumer
import kotlinx.serialization.json.Json
import org.gradle.api.Project
import org.gradle.api.plugins.ExtensionAware
import org.gradle.api.provider.Provider
import org.gradle.api.publish.PublishingExtension
import org.gradle.api.publish.maven.MavenPublication
import org.gradle.api.publish.plugins.PublishingPlugin
import org.gradle.api.tasks.Delete
import org.gradle.api.tasks.Exec
import org.gradle.api.tasks.TaskProvider
import org.gradle.kotlin.dsl.configure
import org.gradle.kotlin.dsl.getByType
import org.gradle.kotlin.dsl.maven
import org.gradle.kotlin.dsl.register
import org.gradle.kotlin.dsl.withType
import org.gradle.language.base.plugins.LifecycleBasePlugin
import java.io.File

/** 整理出要上傳到 Maven Central 的檔案的任務名稱。 */
internal const val PREPARE_LIBRARY_BUNDLE_TASK_NAME: String = "prepareLibraryBundle"

/** 以獨立專案驗證準備好的函式庫的任務名稱。 */
internal const val VERIFY_LIBRARY_BUNDLE_TASK_NAME: String = "verifyLibraryBundle"

/** 以獨立專案驗證準備好的 Minecraft API 的任務名稱。 */
internal const val VERIFY_MINECRAFT_API_BUNDLE_TASK_NAME: String = "verifyMinecraftApiBundle"

/** 清除上一次整理時發布的內容的任務名稱。 */
private const val CLEAN_LIBRARY_BUNDLE_TASK_NAME: String = "cleanLibraryBundle"

/** 整理檔案用的 Maven repository 名稱。 */
private const val BUNDLE_REPOSITORY: String = "bundle"

/** 把模組的全部內容發布到 [BUNDLE_REPOSITORY] 的任務名稱。 */
private const val PUBLISH_TO_BUNDLE_TASK_NAME: String = "publishAllPublicationsToBundleRepository"

/** 整理檔案用的 Maven repository 在根專案 build 目錄中的路徑。 */
internal const val BUNDLE_REPOSITORY_PATH: String = "library-bundle-repository"

/** 整理出的檔案在根專案 build 目錄中的路徑。 */
private const val LIBRARY_BUNDLE_PATH: String = "library-bundle"

/** 指定發布計畫的 Gradle property，內容是 [WRITE_RELEASE_PLAN_TASK_NAME] 寫出的檔案的路徑。 */
internal const val RELEASE_PLAN_PROPERTY: String = "mahjongcraftReleasePlan"

/** 指定要驗證的發布檔案資料夾的 Gradle property。 */
private const val LIBRARY_BUNDLE_PROPERTY: String = "mahjongcraftLibraryBundle"

/** 允許以開發中的版本整理檔案的 Gradle property，只用於測試這個流程。 */
private const val ALLOW_SNAPSHOT_BUNDLE_PROPERTY: String = "mahjongcraftAllowSnapshotBundle"

/** 改變已發布檔案的下載位置的 Gradle property，只用於測試。 */
private const val RELEASED_REPOSITORY_PROPERTY: String = "mahjongcraftReleasedRepository"

/** 告訴獨立專案從哪個 Maven repository 取得函式庫的 Gradle property。 */
private const val LIBRARY_REPOSITORY_PROPERTY: String = "mahjongcraft.libraryRepository"

/** 告訴獨立專案能不能有 Maven repository 自己的索引檔的 Gradle property。 */
private const val REPOSITORY_INDEX_ALLOWED_PROPERTY: String = "mahjongcraft.repositoryIndexAllowed"

/** 告訴獨立專案這次發布哪些內容的 Gradle property，以逗號分隔完整名稱。其餘的函式庫從 Maven Central 取得。 */
private const val BUNDLE_PUBLICATIONS_PROPERTY: String = "mahjongcraft.bundlePublications"

/**
 * 在根專案登記準備與驗證發布檔案的任務。
 *
 * - [PREPARE_LIBRARY_BUNDLE_TASK_NAME]：發布由選擇的 target 負責產生的內容，整理出要上傳到 Maven Central 的檔案
 *   （[BUNDLE_FILES_DIRECTORY]）與它們的雜湊值清單（[BUNDLE_MANIFEST_FILE]）。簽名在 Gradle 之外進行，建置過程接觸不到簽署金鑰。
 * - [VERIFY_LIBRARY_BUNDLE_TASK_NAME] 與 [VERIFY_MINECRAFT_API_BUNDLE_TASK_NAME]：不重新發布，以獨立專案檢查
 *   [LIBRARY_BUNDLE_PROPERTY] 指定的資料夾，用於確認即將上傳的檔案。後者只在選擇了 Minecraft target 時登記。
 * - [VERIFY_RELEASED_LIBRARIES_TASK_NAME]：確認版本沒有改變的函式庫，與 Maven Central 上的檔案相同。
 *
 * 指定 [RELEASE_PLAN_PROPERTY] 時只處理計畫列出的內容，不在計畫中的函式庫必須已經在 Maven Central 上。沒有指定時處理全部，用於平常
 * 測試這個流程。
 */
fun Project.registerLibraryBundle() {
    val planned = plannedPublications()
    val selected = selectedTargetIds()
    val loadedModules = modulesByTarget(PlatformTargetCatalog.loadAll(rootDir))
    val repository = layout.buildDirectory.dir(BUNDLE_REPOSITORY_PATH)
    val clean = tasks.register<Delete>(CLEAN_LIBRARY_BUNDLE_TASK_NAME) {
        description = "Deletes the files published for the previous library bundle."
        delete(repository)
    }
    val prepare = tasks.register<PrepareLibraryBundleTask>(PREPARE_LIBRARY_BUNDLE_TASK_NAME) {
        group = PublishingPlugin.PUBLISH_TASK_GROUP
        description = "Collects the unsigned files the selected targets produce for Maven Central, with a list of their hashes."
        dependsOn(clean)
        this.repository.set(repository)
        planned?.let { publications -> expectedPublications.set(publications.filter { it.producer in selected }.map(PlannedPublication::coordinates)) }
        val hasPlan = planned != null
        onlyIf("The selected targets publish something") { hasPlan || expectedPublications.get().isNotEmpty() }
        snapshotsAllowed.set(providers.gradleProperty(ALLOW_SNAPSHOT_BUNDLE_PROPERTY).map(String::toBooleanStrict).orElse(false))
        projectLocation.set(rootDir.absolutePath)
        destination.set(layout.buildDirectory.dir(LIBRARY_BUNDLE_PATH))
    }
    tasks.register<VerifyReleasedLibrariesTask>(VERIFY_RELEASED_LIBRARIES_TASK_NAME) {
        group = LifecycleBasePlugin.VERIFICATION_GROUP
        description = "Verifies that libraries at a released version still build exactly the files on Maven Central."
        bundle.set(prepare.flatMap { it.destination })
        val otherRepository = providers.gradleProperty(RELEASED_REPOSITORY_PROPERTY)
        repositoryUrl.set(otherRepository.orElse(MAVEN_CENTRAL_URL))
        // 鏡像只有 Maven Central 的內容，指定其他 repository 時不使用。
        if (!otherRepository.isPresent) mirrorUrl.set(MAVEN_CENTRAL_MIRROR_URL)
        // 只有一個 target 產生 Minecraft API，其他 target 沒有內容可以比對。
        val publications = prepare.flatMap { it.expectedPublications }
        onlyIf("The selected targets publish something") { publications.get().isNotEmpty() }
    }
    val libraries = objects.listProperty(String::class.java)
    val verify = registerBundleCheck(VERIFY_LIBRARY_BUNDLE_TASK_NAME, CONSUMER_PROJECT_PATH, planned) {
        description = "Tests the published libraries in the folder given by -P$LIBRARY_BUNDLE_PROPERTY from a separate project."
        argumentProviders.add(ExpectedLibrariesArgument(libraries))
        args("-P$REPOSITORY_INDEX_ALLOWED_PROPERTY=false")
    }
    testBaselineExtension(verify)
    val minecraftTargets = selected.filter { it.startsWith("minecraft-") }
    if (minecraftTargets.isNotEmpty()) {
        registerBundleCheck(VERIFY_MINECRAFT_API_BUNDLE_TASK_NAME, MINECRAFT_CONSUMER_PROJECT_PATH, planned) {
            description = "Compiles the example against the Minecraft API in the folder given by -P$LIBRARY_BUNDLE_PROPERTY from a separate project."
            args("-P$CONSUMER_TARGETS_PROPERTY=${minecraftTargets.joinToString(",")}")
        }
    }
    subprojects.forEach { module ->
        fun isPlanned() = planned == null || planned.any { it.module == module.path }
        module.pluginManager.withPlugin(PUBLISHED_LIBRARY_PLUGIN_ID) {
            if (isPlanned()) libraries.add(module.provider { "${module.group}:${module.name}:${module.version}" })
        }
        listOf(PUBLISHED_LIBRARY_PLUGIN_ID, PUBLISHED_MINECRAFT_API_PLUGIN_ID).forEach { plugin ->
            module.pluginManager.withPlugin(plugin) {
                module.extensions.configure<PublishingExtension> { repositories.maven(repository) { name = BUNDLE_REPOSITORY } }
                module.tasks.matching { it.name.startsWith("publish") }.configureEach { mustRunAfter(clean) }
                if (isPlanned() && producerOf(module.path, loadedModules) in selected) {
                    prepare.configure {
                        dependsOn("${module.path}:$PUBLISH_TO_BUNDLE_TASK_NAME")
                        if (planned == null) expectedPublications.addAll(module.publishedCoordinates())
                    }
                }
            }
        }
    }
}

/**
 * 登記一個以獨立專案檢查 [LIBRARY_BUNDLE_PROPERTY] 指定的資料夾的任務。
 *
 * @param taskName 任務名稱。
 * @param consumerPath 獨立專案相對於根目錄的路徑。
 * @param planned 這次發布的內容；沒有發布計畫時為 null。
 * @param configure 這個任務另外的設定。
 * @return 登記的任務。
 */
private fun Project.registerBundleCheck(taskName: String, consumerPath: String, planned: List<PlannedPublication>?, configure: Exec.() -> Unit): TaskProvider<Exec> {
    val bundle: File? = providers.gradleProperty(LIBRARY_BUNDLE_PROPERTY).map { layout.projectDirectory.dir(it).asFile }.orNull
    return tasks.register<Exec>(taskName) {
        group = LifecycleBasePlugin.VERIFICATION_GROUP
        runConsumer(rootProject, consumerPath)
        bundle?.let { args("-P$LIBRARY_REPOSITORY_PROPERTY=${it.absolutePath}") }
        planned?.let { publications -> args("-P$BUNDLE_PUBLICATIONS_PROPERTY=${publications.joinToString(",", transform = PlannedPublication::coordinates)}") }
        configure()
        doFirst { require(bundle?.isDirectory == true) { "Pass the folder to check with -P$LIBRARY_BUNDLE_PROPERTY=<folder>; got $bundle" } }
    }
}

/** 讀取 [RELEASE_PLAN_PROPERTY] 指定的計畫中，全部發布到 Maven 的內容；沒有指定時為 null。 */
private fun Project.plannedPublications(): List<PlannedPublication>? {
    val file = providers.gradleProperty(RELEASE_PLAN_PROPERTY).orNull ?: return null
    val text = providers.fileContents(layout.projectDirectory.file(file)).asText.orNull
    requireNotNull(text) { "The release plan given by -P$RELEASE_PLAN_PROPERTY does not exist: $file" }
    return Json.decodeFromString(ReleasePlan.serializer(), text).releases.flatMap(PlannedRelease::publications)
}

/** 取得這次建置選擇的 target ID；沒有平台 target 的建置只有 core。 */
internal fun Project.selectedTargetIds(): List<String> {
    val extras = (gradle as ExtensionAware).extensions.extraProperties
    if (!extras.has(PlatformTargetsSettingsPlugin.SELECTED_TARGET_IDS_EXTRA)) return listOf(PlatformTargetCatalog.CORE_TARGET_ID)
    @Suppress("UNCHECKED_CAST")
    return extras[PlatformTargetsSettingsPlugin.SELECTED_TARGET_IDS_EXTRA] as List<String>
}

/** 取得模組發布到 Maven 的全部內容的完整名稱，包括各平台的發布。 */
internal fun Project.publishedCoordinates(): Provider<List<String>> = provider {
    extensions.getByType<PublishingExtension>().publications.withType<MavenPublication>().map { "${it.groupId}:${it.artifactId}:${it.version}" }.sorted()
}
