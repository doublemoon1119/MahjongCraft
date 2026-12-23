package com.doublemoon1119.mahjongcraft.buildlogic.publishing.compatibility

import com.doublemoon1119.mahjongcraft.buildlogic.publishing.BUNDLE_FILES_DIRECTORY
import com.doublemoon1119.mahjongcraft.buildlogic.publishing.SNAPSHOT_SUFFIX
import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.InputDirectory
import org.gradle.api.tasks.Optional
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

/** Google 的 Maven Central 鏡像；剛發布的檔案可能還沒有。 */
internal const val MAVEN_CENTRAL_MIRROR_URL: String = "https://maven-central.storage-download.googleapis.com/maven2"

/** 校驗檔的副檔名。 */
private val CHECKSUMS: Set<String> = setOf("md5", "sha1")

/** 一次請求最多嘗試的次數。 */
private const val MAX_ATTEMPTS: Int = 8

/** 第一次重試前的等待時間；之後每次加倍，最多到 [MAX_RETRY_DELAY]。 */
private val FIRST_RETRY_DELAY: Duration = Duration.ofSeconds(2)

/** 兩次嘗試之間最長的等待時間。 */
private val MAX_RETRY_DELAY: Duration = Duration.ofMinutes(1)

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
 * - 每份內容先查 POM，伺服器沒有就是還沒發布，不再查其他檔案，避免請求過多。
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

    /** [repositoryUrl] 沒有回答時改問的鏡像網址；沒有設定時只重試 [repositoryUrl]。 */
    @get:Input
    @get:Optional
    abstract val mirrorUrl: Property<String>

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
            // 每份發布的內容都有 POM，沒有 POM 就是還沒發布。
            val probe = files.firstOrNull { it.extension == "pom" } ?: files.min()
            if (releasedSha1(client, probe.relativeTo(root).invariantSeparatorsPath) == null) {
                logger.lifecycle("$name is not released yet")
                return@mapNotNull null
            }
            val differences = files.sorted().associate { file -> file.name to releasedSha1(client, file.relativeTo(root).invariantSeparatorsPath).let { it to (it == sha1(file)) } }
            when {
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

    /**
     * 取得伺服器上一個檔案的 SHA-1；沒有這個檔案時為 null。
     *
     * - [repositoryUrl] 忙碌或連線失敗時先問 [mirrorUrl]，鏡像有這個檔案就採用。
     * - 鏡像可能還沒有剛發布的檔案，所以檔案不存在只以 [repositoryUrl] 的回答為準。
     */
    private fun releasedSha1(client: HttpClient, path: String): String? {
        val request = checksumRequest(repositoryUrl.get(), path)
        val mirrorRequest = mirrorUrl.orNull?.let { checksumRequest(it, path) }
        var delay = FIRST_RETRY_DELAY
        repeat(MAX_ATTEMPTS) { attempt ->
            val response = runCatching { client.send(request, HttpResponse.BodyHandlers.ofString()) }
            val status = response.map { it.statusCode() }.getOrNull()
            when {
                status == OK -> return checksum(response.getOrThrow())
                status == NOT_FOUND -> return null
                status != null && status != TOO_MANY_REQUESTS && status < SERVER_ERROR -> throw GradleException("${request.uri()} answered $status")
            }
            val mirrored = mirrorRequest?.let { runCatching { client.send(it, HttpResponse.BodyHandlers.ofString()) }.getOrNull() }
            when {
                mirrored?.statusCode() == OK -> return checksum(mirrored)
                attempt == MAX_ATTEMPTS - 1 -> throw GradleException("${request.uri()} could not be read (status $status)", response.exceptionOrNull())
            }
            Thread.sleep(delay.toMillis())
            delay = minOf(delay.multipliedBy(2), MAX_RETRY_DELAY)
        }
        error("unreachable")
    }

    /** 建立讀取 [path] 的 SHA-1 校驗檔的請求。 */
    private fun checksumRequest(repository: String, path: String): HttpRequest = HttpRequest.newBuilder(URI("$repository/$path.sha1")).timeout(REQUEST_TIMEOUT).build()

    /** 取得校驗檔內的 SHA-1；有些校驗檔後面還有檔名。 */
    private fun checksum(response: HttpResponse<String>): String = response.body().trim().substringBefore(' ')

    /** 取得檔案的 SHA-1；POM 先把換行改成 `\n`。 */
    private fun sha1(file: File): String {
        val bytes = if (file.extension == "pom") file.readText().replace("\r\n", "\n").encodeToByteArray() else file.readBytes()
        return MessageDigest.getInstance("SHA-1").digest(bytes).joinToString("") { "%02x".format(it) }
    }
}
