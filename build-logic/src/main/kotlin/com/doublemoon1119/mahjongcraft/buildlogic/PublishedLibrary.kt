package com.doublemoon1119.mahjongcraft.buildlogic

import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.api.publish.PublishingExtension
import org.gradle.api.publish.maven.MavenPublication
import org.gradle.api.tasks.Delete
import org.gradle.api.tasks.Exec
import org.gradle.internal.os.OperatingSystem
import org.gradle.kotlin.dsl.configure
import org.gradle.kotlin.dsl.maven
import org.gradle.kotlin.dsl.register
import org.gradle.kotlin.dsl.withType
import org.gradle.language.base.plugins.LifecycleBasePlugin

/** 對外發布的函式庫使用的 plugin ID。 */
internal const val PUBLISHED_LIBRARY_PLUGIN_ID: String = "mahjongcraft.published-library"

/** 以獨立專案驗證發布內容的任務名稱。 */
internal const val VERIFY_PUBLISHED_LIBRARIES_TASK_NAME: String = "verifyPublishedLibraries"

/** 清除上一次驗證留下的發布內容的任務名稱。 */
private const val CLEAN_PUBLISHED_LIBRARIES_TASK_NAME: String = "cleanPublishedLibraries"

/** 驗證用的 Maven repository 名稱。 */
private const val VERIFICATION_REPOSITORY: String = "verification"

/** 把所有平台發布到 [VERIFICATION_REPOSITORY] 的任務名稱。 */
private const val PUBLISH_TO_VERIFICATION_TASK_NAME: String = "publishAllPublicationsToVerificationRepository"

/** 驗證用的 Maven repository 在根專案 build 目錄中的路徑。 */
private const val VERIFICATION_REPOSITORY_PATH: String = "published-libraries"

/** 引用發布內容的獨立專案相對於根目錄的路徑。 */
private const val CONSUMER_PROJECT_PATH: String = "gradle/published-library-consumer"

/** 指定 JDK 來源的 Gradle property，驗證時原樣交給獨立專案。 */
private val TOOLCHAIN_PROPERTIES: List<String> = listOf(
    "org.gradle.java.installations.fromEnv",
    "org.gradle.java.installations.auto-download",
)

/** 專案網址。 */
private const val PROJECT_URL: String = "https://github.com/doublemoon1119/MahjongCraft"

/**
 * 標記一個模組是對外發布的函式庫，並設定它的 Maven 發布資訊。
 *
 * - 每個平台都一起發布，附原始碼。
 * - 發布的函式庫只能依賴其他也發布的函式庫；出現在公開 API 的型別所屬的函式庫以 `api` 宣告，使用者才編譯得過。
 */
class PublishedLibraryPlugin : Plugin<Project> {
    /** 套用 Maven 發布，並填寫每份發布的說明、授權與原始碼位置。 */
    override fun apply(project: Project) = with(project) {
        pluginManager.apply("maven-publish")
        val moduleName = name
        extensions.configure<PublishingExtension> {
            repositories.maven(rootProject.layout.buildDirectory.dir(VERIFICATION_REPOSITORY_PATH)) { name = VERIFICATION_REPOSITORY }
            publications.withType<MavenPublication>().configureEach {
                pom {
                    name.set(moduleName)
                    description.set("MahjongCraft library: $moduleName")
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
    }
}

/**
 * 在根專案登記 [VERIFY_PUBLISHED_LIBRARIES_TASK_NAME]：把每個套用 [PublishedLibraryPlugin] 的模組發布到 build 目錄中的 Maven
 * repository，再讓 [CONSUMER_PROJECT_PATH] 這個獨立專案只從那裡取得它們，並在每個平台執行測試。
 *
 * 缺少發布的依賴、該用 `api` 卻用了 `implementation`，或某個平台沒有發布，都會讓獨立專案失敗。
 */
fun Project.registerPublishedLibraryVerification() {
    val repository = layout.buildDirectory.dir(VERIFICATION_REPOSITORY_PATH)
    val clean = tasks.register<Delete>(CLEAN_PUBLISHED_LIBRARIES_TASK_NAME) {
        description = "Deletes the libraries published by the previous verification."
        delete(repository)
    }
    val verify = tasks.register<Exec>(VERIFY_PUBLISHED_LIBRARIES_TASK_NAME) {
        group = LifecycleBasePlugin.VERIFICATION_GROUP
        description = "Publishes the libraries to the build directory and tests them from a separate project."
        dependsOn(clean)
        val wrapper = if (OperatingSystem.current().isWindows) "gradlew.bat" else "gradlew"
        commandLine(
            layout.projectDirectory.file(wrapper).asFile.absolutePath,
            "--project-dir",
            layout.projectDirectory.dir(CONSUMER_PROJECT_PATH).asFile.absolutePath,
            "allTests",
            "--no-daemon",
            "--stacktrace",
            "--console=plain",
        )
        // 獨立專案與這次建置使用同一組 JDK。
        TOOLCHAIN_PROPERTIES.forEach { property -> providers.gradleProperty(property).orNull?.let { args("-P$property=$it") } }
    }
    subprojects.forEach { module ->
        module.pluginManager.withPlugin(PUBLISHED_LIBRARY_PLUGIN_ID) {
            module.tasks.matching { it.name.startsWith("publish") }.configureEach { mustRunAfter(clean) }
            verify.configure { dependsOn("${module.path}:$PUBLISH_TO_VERIFICATION_TASK_NAME") }
        }
    }
}
