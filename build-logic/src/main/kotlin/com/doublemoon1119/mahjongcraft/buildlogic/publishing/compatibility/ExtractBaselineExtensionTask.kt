package com.doublemoon1119.mahjongcraft.buildlogic.publishing.compatibility

import com.doublemoon1119.mahjongcraft.buildlogic.publishing.VERSION_ALIAS_SUFFIX
import com.doublemoon1119.mahjongcraft.buildlogic.publishing.versionLineDirectories
import org.gradle.api.DefaultTask
import org.gradle.api.Project
import org.gradle.api.artifacts.VersionCatalogsExtension
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.Exec
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.Internal
import org.gradle.api.tasks.OutputDirectory
import org.gradle.api.tasks.TaskAction
import org.gradle.api.tasks.TaskProvider
import org.gradle.process.ExecOperations
import org.gradle.work.DisableCachingByDefault
import java.util.zip.ZipFile
import javax.inject.Inject

/** 取出上一個版本的範例擴充的任務名稱。 */
private const val EXTRACT_BASELINE_EXTENSION_TASK_NAME: String = "extractBaselineExtension"

/** 告訴獨立專案上一個版本的範例擴充放在哪裡的 Gradle property。 */
private const val BASELINE_EXTENSION_PROPERTY: String = "mahjongcraft.baselineExtension"

/** 告訴獨立專案上一個版本的 Gradle property。 */
private const val BASELINE_VERSION_PROPERTY: String = "mahjongcraft.baselineVersion"

/** 擴充 API 的版本線 ID。 */
private const val EXTENSION_API: String = "extension-api"

/** 只使用公開 API 的範例擴充與測試。 */
private val EXTENSION_SOURCES: List<String> = listOf("example/rule/src", "published-library-test/extension/src")

/**
 * 從上一個版本的 Git tag 取出當時的範例擴充與測試。
 *
 * 獨立專案以上一個版本的函式庫編譯它們，再換成目前的函式庫執行，確認不重新編譯的擴充仍可使用。
 */
@DisableCachingByDefault(because = "Reads a Git tag")
abstract class ExtractBaselineExtensionTask @Inject constructor(private val exec: ExecOperations) : DefaultTask() {
    /** repository 根目錄。 */
    @get:Internal
    abstract val rootDirectory: DirectoryProperty

    /** 上一個版本的 Git tag。 */
    @get:Input
    abstract val tag: Property<String>

    /** 取出的檔案。 */
    @get:OutputDirectory
    abstract val destination: DirectoryProperty

    init {
        // 同名的 tag 可能重新取得成別的 commit，因此每次都重新取出。
        outputs.upToDateWhen { false }
    }

    /** 清空輸出資料夾，再從 tag 取出檔案。 */
    @TaskAction
    fun extract() {
        val output = destination.get().asFile
        output.deleteRecursively()
        val archive = temporaryDir.resolve("extension.zip")
        val arguments = listOf("archive", "--format=zip", "--output=${archive.absolutePath}", "refs/tags/${tag.get()}", "--") + EXTENSION_SOURCES
        exec.git(rootDirectory.get().asFile, arguments) { missingTagMessage(tag.get()) }
        ZipFile(archive).use { zip ->
            zip.entries().asSequence().filterNot { it.isDirectory }.forEach { entry ->
                val file = output.resolve(entry.name).apply { parentFile.mkdirs() }
                zip.getInputStream(entry).use { input -> file.outputStream().use(input::copyTo) }
            }
        }
    }
}

/**
 * 擴充 API 有必須相容的上一個版本時，讓獨立專案另外測試以那個版本編譯的擴充。
 *
 * @param consumer 執行獨立專案的任務。
 */
internal fun Project.testBaselineExtension(consumer: TaskProvider<Exec>) {
    val alias = "$EXTENSION_API$VERSION_ALIAS_SUFFIX"
    val catalog = extensions.findByType(VersionCatalogsExtension::class.java)?.find("libs")?.orElse(null)
    val version = catalog?.findVersion(alias)?.orElse(null) ?: return
    val changelog = layout.projectDirectory.dir(versionLineDirectories(emptyList()).getValue(alias)).file("CHANGELOG.md")
    val text = providers.fileContents(changelog).asText.orNull ?: return
    val line = VersionLine(
        id = EXTENSION_API,
        version = ReleaseVersion(version.requiredVersion),
        changelogPath = changelog.asFile.name,
        changelog = text,
        dumps = emptyMap(),
    )
    val baseline = line.baseline ?: return
    val folder = layout.buildDirectory.dir("baseline-extension")
    if (EXTRACT_BASELINE_EXTENSION_TASK_NAME !in tasks.names) {
        tasks.register(EXTRACT_BASELINE_EXTENSION_TASK_NAME, ExtractBaselineExtensionTask::class.java) {
            description = "Extracts the example extension of the last compatible release from its Git tag."
            rootDirectory.set(layout.projectDirectory)
            tag.set(line.tagOf(baseline))
            destination.set(folder)
        }
    }
    consumer.configure {
        dependsOn(EXTRACT_BASELINE_EXTENSION_TASK_NAME)
        args("-P$BASELINE_EXTENSION_PROPERTY=${folder.get().asFile.absolutePath}", "-P$BASELINE_VERSION_PROPERTY=$baseline")
    }
}
