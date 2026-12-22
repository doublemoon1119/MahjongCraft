package com.doublemoon1119.mahjongcraft.buildlogic.publishing

import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.provider.ListProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.InputFiles
import org.gradle.api.tasks.OutputDirectory
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction
import org.gradle.work.DisableCachingByDefault
import java.io.File
import java.security.MessageDigest
import java.util.zip.ZipFile

/** 準備好的檔案所在的資料夾，在輸出資料夾之下。 */
internal const val BUNDLE_FILES_DIRECTORY: String = "files"

/** 列出每個檔案雜湊值的清單，在輸出資料夾之下。 */
internal const val BUNDLE_MANIFEST_FILE: String = "files.sha256"

/** Maven repository 自己的索引檔，不屬於任何一份發布。 */
private const val REPOSITORY_INDEX: String = "maven-metadata.xml"

/** Maven Central 不要求的校驗檔。省略以減少發布的檔案數。 */
private val OPTIONAL_CHECKSUMS: Set<String> = setOf("sha256", "sha512")

/** 列出依賴的發布資訊的副檔名。 */
private val METADATA: Set<String> = setOf("pom", "module")

/** 內容是壓縮檔的副檔名。 */
private val ARCHIVES: Set<String> = setOf("jar", "klib")

/**
 * 從發布到資料夾的結果整理出要上傳到 Maven Central 的檔案，還沒有簽名。
 *
 * - 去掉 Maven repository 的索引檔與 Maven Central 不要求的校驗檔。
 * - 另外寫出每個檔案的 SHA-256 清單，之後的簽名與上傳都以它確認檔案沒有改變。
 * - 發布的內容必須正好是 [expectedPublications]，多出或缺少都失敗。
 * - 開發中的版本不能發布，也不能依賴開發中的版本，因此失敗，除非只是要測試這個任務。
 * - 檔案中寫有專案在這台機器上的位置時失敗：那會公開建置機器的資料夾，換一個位置建置的結果也會不同。
 */
@DisableCachingByDefault(because = "Only copies files")
abstract class PrepareLibraryBundleTask : DefaultTask() {
    /** 發布的結果。 */
    @get:InputFiles
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val repository: DirectoryProperty

    /** 應該發布的全部內容，格式為 `group:name:version`。 */
    @get:Input
    abstract val expectedPublications: ListProperty<String>

    /** 是否接受開發中的版本。 */
    @get:Input
    abstract val snapshotsAllowed: Property<Boolean>

    /** 專案在這台機器上的位置。 */
    @get:Input
    abstract val projectLocation: Property<String>

    /** 整理後的檔案與清單。 */
    @get:OutputDirectory
    abstract val destination: DirectoryProperty

    /** 清空輸出資料夾，再複製檔案並寫出清單。 */
    @TaskAction
    fun prepare() {
        val root = repository.get().asFile
        val files = root.walk()
            .filter { it.isFile && !it.name.startsWith(REPOSITORY_INDEX) && it.extension !in OPTIONAL_CHECKSUMS }
            .associateBy { it.relativeTo(root).invariantSeparatorsPath }
            .toSortedMap()
        val expected = expectedPublications.get().toSortedSet()
        if (expected.isEmpty()) throw GradleException("The selected targets produce nothing to publish")
        val published = files.keys.mapTo(sortedSetOf(), ::coordinatesOf)
        if (published != expected) {
            throw GradleException("The published files do not match the release: not expected ${published - expected}, missing ${expected - published}")
        }
        if (!snapshotsAllowed.get()) refuseSnapshots(files)
        val located = files.filterValues(::namesProjectLocation).keys
        if (located.isNotEmpty()) throw GradleException("These files name the project's folder on this machine: $located")
        val output = destination.get().asFile
        output.deleteRecursively()
        files.forEach { (path, file) -> file.copyTo(output.resolve("$BUNDLE_FILES_DIRECTORY/$path")) }
        output.resolve(BUNDLE_MANIFEST_FILE).writeText(files.entries.joinToString("") { (path, file) -> "${sha256(file)}  $path\n" })
    }

    /** 有開發中的版本，或發布資訊依賴開發中的版本時失敗。 */
    private fun refuseSnapshots(files: Map<String, File>) {
        val snapshots = files.keys.map(::coordinatesOf).filter { it.endsWith(SNAPSHOT_SUFFIX) }.map { it.substringAfter(':') }.distinct().sorted()
        if (snapshots.isNotEmpty()) throw GradleException("Versions in development cannot be released: $snapshots")
        val dependents = files.filterValues { it.extension in METADATA && SNAPSHOT_SUFFIX in it.readText() }.keys
        if (dependents.isNotEmpty()) throw GradleException("These files depend on a version in development: $dependents")
    }

    /**
     * 由檔案在 Maven repository 中的位置取得它所屬的發布。
     *
     * @param path 相對於 repository 的路徑，格式為 `<group>/<name>/<version>/<檔名>`，group 的每一段各是一層資料夾。
     * @return 完整名稱，格式為 `group:name:version`。
     */
    private fun coordinatesOf(path: String): String {
        val folders = path.split('/').dropLast(1)
        return "${folders.dropLast(2).joinToString(".")}:${folders.takeLast(2).joinToString(":")}"
    }

    /** 檔案本身或壓縮檔中的任一個檔案是否寫有 [projectLocation]。不論使用哪種路徑分隔符號，也包括 JSON 等格式中重複的反斜線。 */
    private fun namesProjectLocation(file: File): Boolean {
        val location = projectLocation.get()
        val spellings = setOf(location, location.replace('\\', '/'), location.replace("\\", "\\\\"))
        fun names(bytes: ByteArray): Boolean = bytes.toString(Charsets.ISO_8859_1).let { text -> spellings.any { it.toByteArray().toString(Charsets.ISO_8859_1) in text } }
        if (file.extension !in ARCHIVES) return names(file.readBytes())
        return ZipFile(file).use { zip -> zip.entries().asSequence().any { entry -> zip.getInputStream(entry).use { names(it.readBytes()) } } }
    }

    /** 取得檔案的 SHA-256，以十六進位表示。 */
    private fun sha256(file: File): String = MessageDigest.getInstance("SHA-256").digest(file.readBytes()).joinToString("") { "%02x".format(it) }
}
