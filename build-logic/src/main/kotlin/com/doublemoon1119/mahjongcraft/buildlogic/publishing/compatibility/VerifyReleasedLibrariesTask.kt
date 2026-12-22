package com.doublemoon1119.mahjongcraft.buildlogic.publishing.compatibility

import com.doublemoon1119.mahjongcraft.buildlogic.publishing.BUNDLE_FILES_DIRECTORY
import com.doublemoon1119.mahjongcraft.buildlogic.publishing.SNAPSHOT_SUFFIX
import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.InputDirectory
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction
import org.gradle.work.DisableCachingByDefault
import java.io.File
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.security.MessageDigest
import java.time.Duration

/** 比對已發布版本與 Maven Central 的任務名稱。 */
internal const val VERIFY_RELEASED_LIBRARIES_TASK_NAME: String = "verifyReleasedLibraries"

/** Maven Central 的下載位置。 */
internal const val MAVEN_CENTRAL_URL: String = "https://repo.maven.apache.org/maven2"

/** 校驗檔的副檔名。 */
private val CHECKSUMS: Set<String> = setOf("md5", "sha1")

/** 一次請求最多嘗試的次數。 */
private const val MAX_ATTEMPTS: Int = 6

/** 第一次重試前的等待時間；之後每次加倍。 */
private val FIRST_RETRY_DELAY: Duration = Duration.ofSeconds(2)

/** 一次請求的時限。 */
private val REQUEST_TIMEOUT: Duration = Duration.ofSeconds(30)

/** 找不到檔案的 HTTP 狀態碼。 */
private const val NOT_FOUND: Int = 404

/** 成功的 HTTP 狀態碼。 */
private const val OK: Int = 200

/** 請求過多的 HTTP 狀態碼。 */
private const val TOO_MANY_REQUESTS: Int = 429

/** 伺服器錯誤的第一個 HTTP 狀態碼。 */
private const val SERVER_ERROR: Int = 500

/**
 * 確認版本仍是已發布版本的函式庫，建置出的檔案與 Maven Central 上的完全相同。
 *
 * - 程式、依賴的版本或共用的建置設定只要改變了發布的檔案就會失敗，表示版本應該先改成下一個 `-SNAPSHOT`。
 * - 還沒有發布到 Maven Central 的版本，以及開發中的版本，不檢查。
 * - 只下載校驗檔。POM 的換行依建置的作業系統而不同，比對時一律視為 `\n`。
 */
@DisableCachingByDefault(because = "Compares with files on a server")
abstract class VerifyReleasedLibrariesTask : DefaultTask() {
    /** [com.doublemoon1119.mahjongcraft.buildlogic.publishing.PrepareLibraryBundleTask] 整理出的資料夾。 */
    @get:InputDirectory
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val bundle: DirectoryProperty

    /** 已發布的檔案所在的 Maven repository 網址。 */
    @get:Input
    abstract val repositoryUrl: Property<String>

    init {
        // 伺服器上的檔案不是宣告的輸入。
        outputs.upToDateWhen { false }
    }

    /** 比對每一份已發布的內容。 */
    @TaskAction
    fun verify() {
        val root = bundle.get().asFile.resolve(BUNDLE_FILES_DIRECTORY)
        val publications = root.walk().filter { it.isFile && it.extension !in CHECKSUMS }.groupBy { it.parentFile }.filterKeys { !it.name.endsWith(SNAPSHOT_SUFFIX) }
        val client = HttpClient.newBuilder().connectTimeout(REQUEST_TIMEOUT).followRedirects(HttpClient.Redirect.NORMAL).build()
        val problems = publications.toSortedMap().mapNotNull { (folder, files) ->
            val name = "${folder.parentFile.name} ${folder.name}"
            val differences = files.sorted().associate { file -> file.name to releasedSha1(client, file.relativeTo(root).invariantSeparatorsPath).let { it to (it == sha1(file)) } }
            when {
                differences.values.all { (released, _) -> released == null } -> null.also { logger.lifecycle("$name is not released yet") }
                differences.values.all { (_, same) -> same } -> null.also { logger.info("$name is unchanged") }
                else -> "$name: ${differences.filterValues { (_, same) -> !same }.map { (file, state) -> if (state.first == null) "$file is not on Maven Central" else file }}"
            }
        }
        if (problems.isEmpty()) {
            logger.lifecycle("Compared ${publications.size} publications at released versions")
            return
        }
        throw GradleException(
            "These libraries are at a released version, but no longer build the released files. Move their version lines to the next " +
                "-SNAPSHOT and record the change in their CHANGELOG.md:\n" + problems.joinToString("\n") { "  - $it" },
        )
    }

    /** 取得伺服器上一個檔案的 SHA-1；沒有這個檔案時為 null。 */
    private fun releasedSha1(client: HttpClient, path: String): String? {
        val request = HttpRequest.newBuilder(URI("${repositoryUrl.get()}/$path.sha1")).timeout(REQUEST_TIMEOUT).build()
        var delay = FIRST_RETRY_DELAY
        repeat(MAX_ATTEMPTS) { attempt ->
            val response = runCatching { client.send(request, HttpResponse.BodyHandlers.ofString()) }
            val status = response.map { it.statusCode() }.getOrNull()
            when {
                status == OK -> return response.getOrThrow().body().trim().substringBefore(' ')
                status == NOT_FOUND -> return null
                status != null && status != TOO_MANY_REQUESTS && status < SERVER_ERROR -> throw GradleException("${request.uri()} answered $status")
                attempt == MAX_ATTEMPTS - 1 -> throw GradleException("${request.uri()} could not be read (status $status)", response.exceptionOrNull())
            }
            Thread.sleep(delay.toMillis())
            delay = delay.multipliedBy(2)
        }
        error("unreachable")
    }

    /** 取得檔案的 SHA-1；POM 先把換行改成 `\n`。 */
    private fun sha1(file: File): String {
        val bytes = if (file.extension == "pom") file.readText().replace("\r\n", "\n").encodeToByteArray() else file.readBytes()
        return MessageDigest.getInstance("SHA-1").digest(bytes).joinToString("") { "%02x".format(it) }
    }
}
