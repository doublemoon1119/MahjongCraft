package com.doublemoon1119.mahjongcraft.buildlogic

import com.doublemoon1119.mahjongcraft.buildlogic.platform.PlatformTargetsSettingsPlugin
import com.doublemoon1119.mahjongcraft.buildlogic.platform.minecraft.publishing.MINECRAFT_API_VERIFICATION_REPOSITORY
import com.doublemoon1119.mahjongcraft.buildlogic.platform.minecraft.publishing.MINECRAFT_API_VERIFICATION_REPOSITORY_PATH
import com.doublemoon1119.mahjongcraft.buildlogic.platform.minecraft.publishing.PUBLISHED_MINECRAFT_API_PLUGIN_ID
import com.doublemoon1119.mahjongcraft.buildlogic.publishing.BUNDLE_FILES_DIRECTORY
import com.doublemoon1119.mahjongcraft.buildlogic.publishing.BUNDLE_MANIFEST_FILE
import com.doublemoon1119.mahjongcraft.buildlogic.publishing.PrepareLibraryBundleTask
import com.doublemoon1119.mahjongcraft.buildlogic.publishing.registerDocumentationJar
import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.api.plugins.ExtensionAware
import org.gradle.api.provider.ListProperty
import org.gradle.api.publish.PublishingExtension
import org.gradle.api.publish.maven.MavenPublication
import org.gradle.api.publish.plugins.PublishingPlugin
import org.gradle.api.tasks.Delete
import org.gradle.api.tasks.Exec
import org.gradle.api.tasks.Input
import org.gradle.internal.os.OperatingSystem
import org.gradle.kotlin.dsl.configure
import org.gradle.kotlin.dsl.maven
import org.gradle.kotlin.dsl.register
import org.gradle.kotlin.dsl.withType
import org.gradle.language.base.plugins.LifecycleBasePlugin
import org.gradle.process.CommandLineArgumentProvider

/** 對外發布的函式庫使用的 plugin ID。 */
internal const val PUBLISHED_LIBRARY_PLUGIN_ID: String = "mahjongcraft.published-library"

/** 以獨立專案驗證發布內容的任務名稱。 */
internal const val VERIFY_PUBLISHED_LIBRARIES_TASK_NAME: String = "verifyPublishedLibraries"

/** 以獨立專案驗證另外準備好的發布檔案的任務名稱。 */
private const val VERIFY_LIBRARY_BUNDLE_TASK_NAME: String = "verifyLibraryBundle"

/** 整理出要上傳到 Maven Central 的檔案的任務名稱。 */
internal const val PREPARE_LIBRARY_BUNDLE_TASK_NAME: String = "prepareLibraryBundle"

/** 整理出的檔案在根專案 build 目錄中的路徑。 */
private const val LIBRARY_BUNDLE_PATH: String = "library-bundle"

/** 允許以開發中的版本整理檔案的 Gradle property，只用於測試這個流程。 */
private const val ALLOW_SNAPSHOT_BUNDLE_PROPERTY: String = "mahjongcraftAllowSnapshotBundle"

/** 指定要驗證的發布檔案資料夾的 Gradle property。 */
private const val LIBRARY_BUNDLE_PROPERTY: String = "mahjongcraftLibraryBundle"

/** 告訴獨立專案從哪個 Maven repository 取得函式庫的 Gradle property。 */
private const val LIBRARY_REPOSITORY_PROPERTY: String = "mahjongcraft.libraryRepository"

/** 告訴獨立專案能不能有 Maven repository 自己的索引檔的 Gradle property。 */
private const val REPOSITORY_INDEX_ALLOWED_PROPERTY: String = "mahjongcraft.repositoryIndexAllowed"

/** 清除上一次驗證留下的發布內容的任務名稱。 */
private const val CLEAN_PUBLISHED_LIBRARIES_TASK_NAME: String = "cleanPublishedLibraries"

/** 驗證用的 Maven repository 名稱。 */
private const val VERIFICATION_REPOSITORY: String = "verification"

/** 把所有平台發布到 [VERIFICATION_REPOSITORY] 的任務名稱。 */
private const val PUBLISH_TO_VERIFICATION_TASK_NAME: String = "publishAllPublicationsToVerificationRepository"

/** 驗證用的 Maven repository 在根專案 build 目錄中的路徑。 */
private const val VERIFICATION_REPOSITORY_PATH: String = "published-libraries"

/** 引用發布內容的獨立專案相對於根目錄的路徑。 */
private const val CONSUMER_PROJECT_PATH: String = "published-library-test"

/** 以獨立專案驗證 Minecraft API 發布內容的任務名稱。 */
internal const val VERIFY_PUBLISHED_MINECRAFT_API_TASK_NAME: String = "verifyPublishedMinecraftApi"

/** 清除上一次 Minecraft API 驗證留下的發布內容的任務名稱。 */
private const val CLEAN_PUBLISHED_MINECRAFT_API_TASK_NAME: String = "cleanPublishedMinecraftApi"

/** 引用 Minecraft API 發布內容的獨立專案相對於根目錄的路徑。 */
private const val MINECRAFT_CONSUMER_PROJECT_PATH: String = "$CONSUMER_PROJECT_PATH/platform/minecraft"

/** 告訴獨立專案要驗證哪些 target 的 Gradle property，內容是以逗號分隔的 target ID。 */
private const val CONSUMER_TARGETS_PROPERTY: String = "mahjongcraft.targets"

/** 告訴獨立專案這次應該發布哪些函式庫的 Gradle property，內容是以逗號分隔的完整名稱。 */
private const val EXPECTED_LIBRARIES_PROPERTY: String = "mahjongcraft.expectedLibraries"

/** 指定 JDK 來源的 Gradle property，驗證時原樣交給獨立專案。 */
private val TOOLCHAIN_PROPERTIES: List<String> = listOf(
    "org.gradle.java.installations.fromEnv",
    "org.gradle.java.installations.auto-download",
)

/** 沒有自己說明的函式庫在發布說明中寫明的相容範圍。 */
private const val COMPATIBILITY_NOTE: String =
    "Only the declarations in the api folder of the module's source are kept compatible; anything else may change in any release."

/** 專案網址。 */
private const val PROJECT_URL: String = "https://github.com/doublemoon1119/MahjongCraft"

/**
 * 標記一個模組是對外發布的函式庫，並設定它的 Maven 發布資訊。
 *
 * - 每個平台都一起發布，附原始碼與文件 JAR。
 * - 模組設定了 `description` 時，以它作為發布的說明，否則說明寫明只有 `api` 資料夾中列出的宣告保證相容。
 * - 發布的函式庫只能依賴其他也發布的函式庫；出現在公開 API 的型別所屬的函式庫以 `api` 宣告，使用者才編譯得過。
 */
class PublishedLibraryPlugin : Plugin<Project> {
    /** 套用 Maven 發布，並填寫每份發布的說明、授權與原始碼位置。 */
    override fun apply(project: Project) = with(project) {
        pluginManager.apply("maven-publish")
        val moduleName = name
        extensions.configure<PublishingExtension> {
            repositories.maven(rootProject.layout.buildDirectory.dir(VERIFICATION_REPOSITORY_PATH)) { name = VERIFICATION_REPOSITORY }
            repositories.maven(rootProject.layout.buildDirectory.dir(MINECRAFT_API_VERIFICATION_REPOSITORY_PATH)) {
                name = MINECRAFT_API_VERIFICATION_REPOSITORY
            }
            describePublications(this@with, moduleName) { "MahjongCraft library: $moduleName. $COMPATIBILITY_NOTE" }
        }
    }
}

/**
 * 填寫每份發布的名稱、說明、授權、開發者與原始碼位置，並附上文件 JAR。
 *
 * @param project 發布的模組。
 * @param displayName 發布的名稱，各平台的發布都相同。
 * @param defaultDescription 模組沒有設定 `description` 時的說明。
 */
internal fun PublishingExtension.describePublications(project: Project, displayName: String, defaultDescription: () -> String) {
    val summary = { project.description ?: defaultDescription() }
    publications.withType<MavenPublication>().configureEach {
        artifact(project.registerDocumentationJar(publication = this, summary = summary, projectUrl = PROJECT_URL))
        pom {
            name.set(displayName)
            description.set(project.provider(summary))
            url.set(PROJECT_URL)
            licenses {
                license {
                    name.set("MIT License")
                    url.set("$PROJECT_URL/blob/main/LICENSE")
                }
            }
            developers {
                developer {
                    id.set("doublemoon1119")
                    name.set("doublemoon1119")
                }
            }
            scm {
                url.set(PROJECT_URL)
                connection.set("scm:git:$PROJECT_URL.git")
                developerConnection.set("scm:git:$PROJECT_URL.git")
            }
        }
    }
}

/**
 * 把應該發布的函式庫交給獨立專案。
 *
 * @property coordinates 每個函式庫的完整名稱，格式為 `group:name:version`。
 */
private class ExpectedLibrariesArgument(@get:Input val coordinates: ListProperty<String>) : CommandLineArgumentProvider {
    /** 取得獨立專案的參數。 */
    override fun asArguments(): Iterable<String> = listOf("-P$EXPECTED_LIBRARIES_PROPERTY=${coordinates.get().sorted().joinToString(",")}")
}

/**
 * 在根專案登記 [VERIFY_PUBLISHED_LIBRARIES_TASK_NAME]：把每個套用 [PublishedLibraryPlugin] 的模組發布到 build 目錄中的 Maven
 * repository，再讓 [CONSUMER_PROJECT_PATH] 這個獨立專案只從那裡取得它們，並在每個平台執行測試。
 *
 * 另外登記 [VERIFY_LIBRARY_BUNDLE_TASK_NAME]：不重新發布，改用 [LIBRARY_BUNDLE_PROPERTY] 指定的資料夾執行同樣的檢查，用於確認即將
 * 上傳的檔案。
 *
 * 再登記 [PREPARE_LIBRARY_BUNDLE_TASK_NAME]：發布到同一個位置，整理出要上傳到 Maven Central 的檔案（[BUNDLE_FILES_DIRECTORY]）與它們的
 * 雜湊值清單（[BUNDLE_MANIFEST_FILE]）。簽名在 Gradle 之外進行，建置過程接觸不到簽署金鑰。
 *
 * 缺少發布的函式庫或依賴、該用 `api` 卻用了 `implementation`、某個平台沒有發布，或獨立專案沒有測到發布的每個平台，都會讓獨立專案失敗。
 */
fun Project.registerPublishedLibraryVerification() {
    val repository = layout.buildDirectory.dir(VERIFICATION_REPOSITORY_PATH)
    val clean = tasks.register<Delete>(CLEAN_PUBLISHED_LIBRARIES_TASK_NAME) {
        description = "Deletes the libraries published by the previous verification."
        delete(repository)
    }
    val expected = objects.listProperty(String::class.java)
    val verify = tasks.register<Exec>(VERIFY_PUBLISHED_LIBRARIES_TASK_NAME) {
        group = LifecycleBasePlugin.VERIFICATION_GROUP
        description = "Publishes the libraries to the build directory and tests them from a separate project."
        dependsOn(clean)
        runConsumer(rootProject, CONSUMER_PROJECT_PATH)
        argumentProviders.add(ExpectedLibrariesArgument(expected))
    }
    val bundle = providers.gradleProperty(LIBRARY_BUNDLE_PROPERTY).map { layout.projectDirectory.dir(it).asFile }.orNull
    tasks.register<Exec>(VERIFY_LIBRARY_BUNDLE_TASK_NAME) {
        group = LifecycleBasePlugin.VERIFICATION_GROUP
        description = "Tests the published libraries in the folder given by -P$LIBRARY_BUNDLE_PROPERTY from a separate project."
        runConsumer(rootProject, CONSUMER_PROJECT_PATH)
        argumentProviders.add(ExpectedLibrariesArgument(expected))
        bundle?.let { args("-P$LIBRARY_REPOSITORY_PROPERTY=${it.absolutePath}", "-P$REPOSITORY_INDEX_ALLOWED_PROPERTY=false") }
        doFirst { require(bundle?.isDirectory == true) { "Pass the folder to check with -P$LIBRARY_BUNDLE_PROPERTY=<folder>; got $bundle" } }
    }
    val prepare = tasks.register<PrepareLibraryBundleTask>(PREPARE_LIBRARY_BUNDLE_TASK_NAME) {
        group = PublishingPlugin.PUBLISH_TASK_GROUP
        description = "Collects the unsigned library files for Maven Central, with a list of their hashes."
        dependsOn(clean)
        this.repository.set(repository)
        snapshotsAllowed.set(providers.gradleProperty(ALLOW_SNAPSHOT_BUNDLE_PROPERTY).map(String::toBooleanStrict).orElse(false))
        projectLocation.set(rootDir.absolutePath)
        destination.set(layout.buildDirectory.dir(LIBRARY_BUNDLE_PATH))
    }
    subprojects.forEach { module ->
        module.pluginManager.withPlugin(PUBLISHED_LIBRARY_PLUGIN_ID) {
            expected.add(module.provider { "${module.group}:${module.name}:${module.version}" })
            module.tasks.matching { it.name.startsWith("publish") }.configureEach { mustRunAfter(clean) }
            listOf(verify, prepare).forEach { task -> task.configure { dependsOn("${module.path}:$PUBLISH_TO_VERIFICATION_TASK_NAME") } }
        }
    }
}

/**
 * 選擇了 Minecraft target 時，在根專案登記 [VERIFY_PUBLISHED_MINECRAFT_API_TASK_NAME]：把 Minecraft API 與它用到的函式庫發布到 build
 * 目錄，再讓 [MINECRAFT_CONSUMER_PROJECT_PATH] 這個獨立專案只從那裡取得它們，編譯範例的正式程式。
 *
 * - 只檢查選擇的 target 的 Minecraft 版本與載入器。
 * - 核心函式庫只發布 JVM 使用的部分，不編譯其他平台。
 */
fun Project.registerPublishedMinecraftApiVerification() {
    @Suppress("UNCHECKED_CAST")
    val targets = (gradle as ExtensionAware).extensions.extraProperties[PlatformTargetsSettingsPlugin.SELECTED_TARGET_IDS_EXTRA] as List<String>
    val minecraftTargets = targets.filter { it.startsWith("minecraft-") }
    if (minecraftTargets.isEmpty()) return
    val repository = layout.buildDirectory.dir(MINECRAFT_API_VERIFICATION_REPOSITORY_PATH)
    val clean = tasks.register<Delete>(CLEAN_PUBLISHED_MINECRAFT_API_TASK_NAME) {
        description = "Deletes the Minecraft API published by the previous verification."
        delete(repository)
    }
    val verify = tasks.register<Exec>(VERIFY_PUBLISHED_MINECRAFT_API_TASK_NAME) {
        group = LifecycleBasePlugin.VERIFICATION_GROUP
        description = "Publishes the Minecraft API to the build directory and compiles the example against it from a separate project."
        dependsOn(clean)
        runConsumer(rootProject, MINECRAFT_CONSUMER_PROJECT_PATH)
        args("-P$CONSUMER_TARGETS_PROPERTY=${minecraftTargets.joinToString(",")}")
    }
    val repositorySuffix = "PublicationTo${MINECRAFT_API_VERIFICATION_REPOSITORY.replaceFirstChar(Char::uppercase)}Repository"
    subprojects.forEach { module ->
        module.pluginManager.withPlugin(PUBLISHED_LIBRARY_PLUGIN_ID) {
            verify.configure { listOf("KotlinMultiplatform", "Jvm").forEach { dependsOn("${module.path}:publish$it$repositorySuffix") } }
        }
        module.pluginManager.withPlugin(PUBLISHED_MINECRAFT_API_PLUGIN_ID) {
            verify.configure { dependsOn("${module.path}:publishAllPublicationsTo${repositorySuffix.removePrefix("PublicationTo")}") }
        }
        module.tasks.matching { it.name.startsWith("publish") }.configureEach { mustRunAfter(clean) }
    }
}

/**
 * 設定成執行一個獨立專案的全部檢查。
 *
 * @param root 根專案。
 * @param consumerPath 獨立專案相對於根目錄的路徑。
 */
private fun Exec.runConsumer(root: Project, consumerPath: String) {
    val wrapper = if (OperatingSystem.current().isWindows) "gradlew.bat" else "gradlew"
    commandLine(
        root.layout.projectDirectory.file(wrapper).asFile.absolutePath,
        "--project-dir",
        root.layout.projectDirectory.dir(consumerPath).asFile.absolutePath,
        "check",
        "--no-daemon",
        "--stacktrace",
        "--console=plain",
    )
    // 獨立專案與這次建置使用同一組 JDK。
    TOOLCHAIN_PROPERTIES.forEach { property -> root.providers.gradleProperty(property).orNull?.let { args("-P$property=$it") } }
}
