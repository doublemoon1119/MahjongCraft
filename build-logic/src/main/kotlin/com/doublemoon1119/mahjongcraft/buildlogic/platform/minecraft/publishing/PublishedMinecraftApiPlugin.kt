package com.doublemoon1119.mahjongcraft.buildlogic.platform.minecraft.publishing

import com.doublemoon1119.mahjongcraft.buildlogic.describePublications
import com.doublemoon1119.mahjongcraft.buildlogic.publicapi.jvmAbiDumps
import com.doublemoon1119.mahjongcraft.buildlogic.targetJavaRelease
import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.api.artifacts.Configuration
import org.gradle.api.attributes.Bundling
import org.gradle.api.attributes.Category
import org.gradle.api.attributes.DocsType
import org.gradle.api.attributes.LibraryElements
import org.gradle.api.attributes.Usage
import org.gradle.api.attributes.java.TargetJvmVersion
import org.gradle.api.component.SoftwareComponentFactory
import org.gradle.api.file.DuplicatesStrategy
import org.gradle.api.publish.PublishingExtension
import org.gradle.api.publish.maven.MavenPublication
import org.gradle.api.publish.maven.tasks.AbstractPublishToMaven
import org.gradle.api.tasks.SourceSetContainer
import org.gradle.api.tasks.TaskProvider
import org.gradle.jvm.tasks.Jar
import org.gradle.kotlin.dsl.configure
import org.gradle.kotlin.dsl.create
import org.gradle.kotlin.dsl.getByType
import org.gradle.kotlin.dsl.maven
import org.gradle.kotlin.dsl.named
import org.gradle.kotlin.dsl.register
import org.gradle.kotlin.dsl.withType
import org.jetbrains.kotlin.gradle.dsl.KotlinMultiplatformExtension
import org.jetbrains.kotlin.gradle.plugin.KotlinPlatformType
import javax.inject.Inject

/** 發布 Minecraft API 的模組使用的 plugin ID。 */
internal const val PUBLISHED_MINECRAFT_API_PLUGIN_ID: String = "mahjongcraft.published-minecraft-api"

/** 驗證 Minecraft API 用的 Maven repository 名稱。 */
internal const val MINECRAFT_API_VERIFICATION_REPOSITORY: String = "minecraftApiVerification"

/** 驗證 Minecraft API 用的 Maven repository 在根專案 build 目錄中的路徑。 */
internal const val MINECRAFT_API_VERIFICATION_REPOSITORY_PATH: String = "published-minecraft-api"

/** 模組宣告「發布的 API 需要哪些函式庫」的依賴設定名稱。 */
private const val API_DEPENDENCIES_CONFIGURATION: String = "minecraftApi"

/** 要確認外部專案取得到的型別名稱前綴。 */
private const val REFERENCE_PACKAGE_PREFIX: String = "com/doublemoon1119/mahjongcraft/"

/**
 * 發布給其他 mod 編譯用的 Minecraft API。
 *
 * - 多平台模組（各 Minecraft 版本共用、不含 Minecraft 類別的 API）發布全部內容。
 * - 使用 Minecraft 的 JVM 模組只發布 ABI 基準列出的類別與它們的原始碼，不含其他類別、資源與 mod 設定。需要的函式庫以
 *   `minecraftApi` 宣告；Minecraft 由使用者的載入器外掛提供，不列為依賴。
 * - JVM 模組的發布只有編譯用的內容，沒有執行用的內容：執行時由安裝的本體提供，打包進別的 mod 會讓同一個類別出現兩份。
 *   Gradle 專案以 `implementation` 引用時會在取得執行依賴時失敗，須改用 `compileOnly`。
 * - 發布的名稱由專案名稱決定，見 [publishedMinecraftApiName]。
 *
 * @param components Gradle 建立發布內容的工廠。
 */
class PublishedMinecraftApiPlugin @Inject constructor(
    private val components: SoftwareComponentFactory,
) : Plugin<Project> {
    /** 套用 Maven 發布，並依模組種類設定發布內容。 */
    override fun apply(project: Project) = with(project) {
        pluginManager.apply("maven-publish")
        val moduleName = name
        val publishedName = publishedMinecraftApiName(moduleName)
        extensions.configure<PublishingExtension> {
            repositories.maven(rootProject.layout.buildDirectory.dir(MINECRAFT_API_VERIFICATION_REPOSITORY_PATH)) {
                name = MINECRAFT_API_VERIFICATION_REPOSITORY
            }
            describePublications(this@with, publishedName) { "Compile-only API for mods that extend the MahjongCraft Minecraft mod." }
        }
        pluginManager.withPlugin("org.jetbrains.kotlin.multiplatform") {
            extensions.configure<PublishingExtension> {
                publications.withType<MavenPublication>().configureEach { artifactId = artifactId.replace(moduleName, publishedName) }
            }
            // 各平台的發布在 Kotlin 外掛決定名稱之後才能改。
            extensions.getByType<KotlinMultiplatformExtension>().targets.configureEach {
                mavenPublication { artifactId = artifactId.replace(moduleName, publishedName) }
            }
        }
        pluginManager.withPlugin("org.jetbrains.kotlin.jvm") { publishProtectedClasses(publishedName) }
    }

    /**
     * 只發布 ABI 基準列出的類別與它們的原始碼。
     *
     * @param publishedName 發布的名稱。
     */
    private fun Project.publishProtectedClasses(publishedName: String) {
        val main = extensions.getByType<SourceSetContainer>().named("main")
        val dependencies = configurations.create(API_DEPENDENCIES_CONFIGURATION) {
            description = "Libraries whose types the published Minecraft API uses."
            isCanBeConsumed = false
            isCanBeResolved = false
        }
        val classpath = configurations.create("minecraftApiClasspath") {
            isCanBeConsumed = false
            extendsFrom(dependencies)
            attributes {
                attribute(Usage.USAGE_ATTRIBUTE, objects.named(Usage.JAVA_API))
                attribute(KotlinPlatformType.attribute, KotlinPlatformType.jvm)
            }
        }
        val collect = tasks.register<CollectPublicApiClassesTask>("collectMinecraftApiClasses") {
            description = "Collects the protected classes and their sources, and checks that they compile without the rest of the mod."
            // 基準與程式碼不一致時先由 ABI 檢查報告。
            mustRunAfter("checkKotlinAbi")
            abiDumps.from(jvmAbiDumps(projectDir))
            classesDirectories.from(main.map { it.output.classesDirs })
            sourceDirectories.from(main.map { it.allSource.sourceDirectories })
            dependencyClasspath.from(classpath)
            referencePackagePrefix.set(REFERENCE_PACKAGE_PREFIX)
            classesDestination.set(layout.buildDirectory.dir("minecraft-api/classes"))
            sourcesDestination.set(layout.buildDirectory.dir("minecraft-api/sources"))
        }
        tasks.named("check").configure { dependsOn(collect) }
        val jar = registerApiJar("minecraftApiJar", publishedName, classifier = "") { from(collect.flatMap { it.classesDestination }) }
        val sourcesJar = registerApiJar("minecraftApiSourcesJar", publishedName, classifier = "sources") {
            from(collect.flatMap { it.sourcesDestination })
        }
        val apiElements = createPublishedVariant("minecraftApiElements", publishedName, jar) {
            extendsFrom(dependencies)
            attributes {
                attribute(Usage.USAGE_ATTRIBUTE, objects.named(Usage.JAVA_API))
                attribute(Category.CATEGORY_ATTRIBUTE, objects.named(Category.LIBRARY))
                attribute(LibraryElements.LIBRARY_ELEMENTS_ATTRIBUTE, objects.named(LibraryElements.JAR))
                attribute(TargetJvmVersion.TARGET_JVM_VERSION_ATTRIBUTE, targetJavaRelease())
                attribute(KotlinPlatformType.attribute, KotlinPlatformType.jvm)
            }
        }
        val sourcesElements = createPublishedVariant("minecraftApiSourcesElements", publishedName, sourcesJar) {
            attributes {
                attribute(Usage.USAGE_ATTRIBUTE, objects.named(Usage.JAVA_RUNTIME))
                attribute(Category.CATEGORY_ATTRIBUTE, objects.named(Category.DOCUMENTATION))
                attribute(DocsType.DOCS_TYPE_ATTRIBUTE, objects.named(DocsType.SOURCES))
            }
        }
        val component = this@PublishedMinecraftApiPlugin.components.adhoc("minecraftApi").apply {
            addVariantsFromConfiguration(apiElements) { mapToMavenScope("compile") }
            addVariantsFromConfiguration(sourcesElements) {}
        }
        extensions.configure<PublishingExtension> {
            publications.create<MavenPublication>("minecraftApi") {
                artifactId = publishedName
                from(component)
            }
        }
        // 發布的內容依基準挑選，基準必須和目前的程式碼相同。
        tasks.withType<AbstractPublishToMaven>().configureEach { dependsOn("checkKotlinAbi") }
    }

    /** 登記一個發布用的 JAR；同一個路徑出現兩次時失敗。 */
    private fun Project.registerApiJar(taskName: String, publishedName: String, classifier: String, content: Jar.() -> Unit): TaskProvider<Jar> =
        tasks.register<Jar>(taskName) {
            archiveBaseName.set(publishedName)
            archiveClassifier.set(classifier)
            destinationDirectory.set(layout.buildDirectory.dir("minecraft-api/libs"))
            duplicatesStrategy = DuplicatesStrategy.FAIL
            content()
        }

    /** 建立一份要發布的內容。以發布的名稱作為 capability，專案內引用這個模組時不會選到它。 */
    private fun Project.createPublishedVariant(
        configurationName: String,
        publishedName: String,
        jar: TaskProvider<Jar>,
        configure: Configuration.() -> Unit,
    ): Configuration = configurations.create(configurationName) {
        isCanBeResolved = false
        attributes { attribute(Bundling.BUNDLING_ATTRIBUTE, objects.named(Bundling.EXTERNAL)) }
        outgoing.capability("$group:$publishedName:$version")
        outgoing.artifact(jar)
        configure()
    }
}

/**
 * 由專案名稱決定發布的名稱，例如 `minecraft_api` 發布為 `mahjong-minecraft-api`，`minecraft_v1.21.1_mod` 發布為
 * `mahjong-minecraft-v1.21.1-api`。
 *
 * @param projectName Gradle 專案名稱。
 * @return 發布的 artifact 名稱。
 */
internal fun publishedMinecraftApiName(projectName: String): String =
    "mahjong-" + projectName.removeSuffix("_mod").removeSuffix("_api").replace('_', '-') + "-api"
