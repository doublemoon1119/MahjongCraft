package com.doublemoon1119.mahjongcraft.buildlogic.publishing

import org.gradle.api.DefaultTask
import org.gradle.api.Project
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.provider.Property
import org.gradle.api.publish.maven.MavenPublication
import org.gradle.api.tasks.CacheableTask
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.OutputFile
import org.gradle.api.tasks.TaskAction
import org.gradle.api.tasks.TaskProvider
import org.gradle.jvm.tasks.Jar
import org.gradle.kotlin.dsl.register

/** Maven Central 用來辨認文件 JAR 的檔名結尾。 */
private const val DOCUMENTATION_CLASSIFIER: String = "javadoc"

/** 產生文件 JAR 中的 README，告訴使用者到哪裡找說明。 */
@CacheableTask
abstract class WriteDocumentationReadmeTask : DefaultTask() {
    /** 發布的完整名稱，格式為 `group:name:version`。 */
    @get:Input
    abstract val coordinates: Property<String>

    /** 發布的說明。 */
    @get:Input
    abstract val summary: Property<String>

    /** 模組在網路上的資料夾。 */
    @get:Input
    abstract val moduleUrl: Property<String>

    /** 說明如何引用函式庫的網頁。 */
    @get:Input
    abstract val usageUrl: Property<String>

    /** 寫出的 README。 */
    @get:OutputFile
    abstract val readme: RegularFileProperty

    /** 寫出 README。 */
    @TaskAction
    fun write() {
        val name = coordinates.get().split(":")[1]
        readme.get().asFile.writeText(
            """
            |# $name
            |
            |${summary.get()}
            |
            |- Coordinates: `${coordinates.get()}`
            |- Guide: ${moduleUrl.get()}
            |- Using the libraries: ${usageUrl.get()}
            |- API documentation: the comments in the sources JAR, which IDEs show next to the code.
            |
            """.trimMargin(),
        )
    }
}

/**
 * 登記一份發布的文件 JAR。Maven Central 要求每份發布都有，內容是指向說明的 README 與授權條款。
 *
 * 程式的說明寫在註解中，IDE 直接從原始碼 JAR 顯示，因此不另外產生網頁。每份發布各有自己的 JAR，不共用檔案。
 *
 * @param publication 發布。
 * @param summary 發布的說明。
 * @param projectUrl 專案網址。
 * @return 產生 JAR 的任務。
 */
internal fun Project.registerDocumentationJar(publication: MavenPublication, summary: () -> String, projectUrl: String): TaskProvider<Jar> {
    val folder = layout.buildDirectory.dir("documentation/${publication.name}")
    val modulePath = projectDir.relativeTo(rootDir).invariantSeparatorsPath
    val taskName = publication.name.replaceFirstChar(Char::uppercase)
    val writeReadme = tasks.register<WriteDocumentationReadmeTask>("write${taskName}DocumentationReadme") {
        description = "Writes the README of the documentation JAR of the publication ${publication.name}."
        coordinates.set(provider { "${publication.groupId}:${publication.artifactId}:${publication.version}" })
        this.summary.set(provider(summary))
        moduleUrl.set("$projectUrl/tree/main/$modulePath")
        usageUrl.set("$projectUrl/blob/main/docs/contributing/versioning.md#depending-on-mahjongcraft")
        readme.set(folder.map { it.file("README.md") })
    }
    return tasks.register<Jar>("package${taskName}Documentation") {
        description = "Packages the documentation JAR of the publication ${publication.name}."
        archiveBaseName.set(publication.name)
        archiveClassifier.set(DOCUMENTATION_CLASSIFIER)
        destinationDirectory.set(folder.map { it.dir("jar") })
        from(writeReadme)
        from(rootProject.layout.projectDirectory.file("LICENSE"))
    }
}
