package com.doublemoon1119.mahjongcraft.buildlogic.verification

import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.tasks.Internal
import org.gradle.api.tasks.TaskAction
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.CodingErrorAction

/**
 * 驗證 repository 中 Markdown 文件的相對連結都指到存在的檔案，連到 Markdown 標題的錨點也存在。
 *
 * - 掃描工作目錄下所有 `.md` 檔，不論是否進版控，略過建置輸出、執行目錄與不進版控的 `docs/temp`。
 * - 以 GitHub 風格的 Markdown 語法解析，見 [MarkdownDocument]。檢查行內連結與圖片、參照式連結的定義，以及 HTML 的
 *   `href` 與 `src`；網址、註腳與程式碼中的內容不檢查。
 * - 連到 Markdown 檔的錨點要是該檔的標題錨點（見 [markdownHeadingAnchors]）或 `<a name="...">` 的自訂錨點。
 *   錨點先以 UTF-8 百分比解碼一次再比對，加號保持原樣；百分比編碼不完整或不是有效的 UTF-8 時視為壞連結。
 */
abstract class VerifyMarkdownLinksTask : DefaultTask() {
    /** repository 根目錄。 */
    @get:Internal
    abstract val rootDirectory: DirectoryProperty

    /** 一次列出所有壞掉的連結。 */
    @TaskAction
    fun verifyLinks() {
        val root = rootDirectory.get().asFile
        val broken = brokenMarkdownLinks(root, markdownFiles(root))
        if (broken.isNotEmpty()) {
            throw GradleException("Broken Markdown links:\n" + broken.joinToString("\n") { "  - $it" })
        }
    }
}

/**
 * 列出要檢查的 Markdown 檔。
 *
 * @param root repository 根目錄。
 * @return 依路徑排序的 Markdown 檔。
 */
internal fun markdownFiles(root: File): List<File> = root.walkTopDown()
    .onEnter { directory -> directory == root || !isSkippedDirectory(root, directory) }
    .filter { it.isFile && it.extension == "md" }
    .sortedBy { it.relativeTo(root).invariantSeparatorsPath }
    .toList()

/**
 * 找出指向不存在的檔案或標題的相對連結。
 *
 * @param root repository 根目錄，診斷訊息的路徑相對於它。
 * @param files 要檢查的 Markdown 檔。
 * @return 每個壞連結一行，格式為「檔案:行號: 連結」。
 */
internal fun brokenMarkdownLinks(root: File, files: List<File>): List<String> {
    val anchorsByFile = mutableMapOf<File, Set<String>>()
    fun anchorsOf(file: File) = anchorsByFile.getOrPut(file.canonicalFile) { markdownAnchors(file.readText()) }
    return files.flatMap { file ->
        markdownLinkTargets(file.readText()).mapNotNull { (line, target) ->
            val path = target.substringBefore('#')
            val anchor = target.substringAfter('#', missingDelimiterValue = "")
            val destination = if (path.isEmpty()) file else file.parentFile.resolve(path)
            val broken = when {
                !destination.exists() -> true
                anchor.isEmpty() || destination.extension != "md" -> false
                else -> decodeAnchor(anchor)?.let { it !in anchorsOf(destination) } ?: true
            }
            if (broken) "${file.relativeTo(root).invariantSeparatorsPath}:$line: $target" else null
        }
    }
}

/**
 * 取出 Markdown 文字中的相對連結目標，略過程式碼區塊、行內程式碼、網址與絕對路徑。
 *
 * @param text Markdown 全文。
 * @return 行號與連結目標。
 */
internal fun markdownLinkTargets(text: String): List<Pair<Int, String>> = MarkdownDocument(text).linkTargets()
    .filter { (_, target) -> target.isNotEmpty() && !EXTERNAL_LINK.containsMatchIn(target) && !target.startsWith("/") }

/**
 * 一份 Markdown 文件可以連到的所有錨點：標題錨點與 `<a name="...">` 的自訂錨點。
 *
 * 自訂錨點不佔用標題錨點的編號，例如已有 `<a name="guide">` 時，第一個 `# Guide` 的錨點仍是 `guide`。
 *
 * @param text Markdown 全文。
 * @return 標題錨點與自訂錨點。
 */
internal fun markdownAnchors(text: String): Set<String> = markdownHeadingAnchors(text).toSet() + MarkdownDocument(text).customAnchors()

/**
 * 依 GitHub 的規則算出 Markdown 標題的錨點，依標題順序排列。
 *
 * - 基礎錨點：轉小寫、去掉標點、空白換成 `-`。這是 GitHub 規則的近似，多行的底線式標題不保證與 GitHub 相同。
 * - 基礎錨點已經用過時，依序加上 `-1`、`-2`……，直到得到沒用過的錨點，例如 `Guide`、`Guide`、`Guide-1` 得到
 *   `guide`、`guide-1`、`guide-1-1`。
 *
 * @param text Markdown 全文。
 * @return 每個標題的錨點。
 */
internal fun markdownHeadingAnchors(text: String): List<String> {
    val occurrences = mutableMapOf<String, Int>()
    return MarkdownDocument(text).headingTexts().map { heading ->
        val base = heading.lowercase()
            .replace(HEADING_PUNCTUATION, "")
            .replace(' ', '-')
        var anchor = base
        while (anchor in occurrences) {
            val count = occurrences.getValue(base) + 1
            occurrences[base] = count
            anchor = "$base-$count"
        }
        occurrences[anchor] = 0
        anchor
    }
}

/**
 * 以 UTF-8 百分比解碼連結中的錨點一次，加號保持原樣。
 *
 * @param anchor `#` 之後的文字。
 * @return 解碼後的錨點。百分比編碼不完整或不是有效的 UTF-8 時為 null。
 */
internal fun decodeAnchor(anchor: String): String? {
    val bytes = ByteArrayOutputStream()
    var index = 0
    while (index < anchor.length) {
        if (anchor[index] == '%') {
            val high = anchor.getOrNull(index + 1)?.asciiHexDigit() ?: return null
            val low = anchor.getOrNull(index + 2)?.asciiHexDigit() ?: return null
            bytes.write(high * 16 + low)
            index += 3
        } else {
            val next = anchor.indexOf('%', startIndex = index).takeIf { it >= 0 } ?: anchor.length
            bytes.writeBytes(anchor.substring(index, next).toByteArray(Charsets.UTF_8))
            index = next
        }
    }
    val decoder = Charsets.UTF_8.newDecoder()
        .onMalformedInput(CodingErrorAction.REPORT)
        .onUnmappableCharacter(CodingErrorAction.REPORT)
    return try {
        decoder.decode(ByteBuffer.wrap(bytes.toByteArray())).toString()
    } catch (_: CharacterCodingException) {
        null
    }
}

/**
 * ASCII 的十六進位數字（`0`–`9`、`A`–`F`、`a`–`f`）代表的值。全形數字等其他字元不算。
 *
 * @return 0 到 15 的值。不是 ASCII 十六進位數字時為 null。
 */
private fun Char.asciiHexDigit(): Int? = when (this) {
    in '0'..'9' -> this - '0'
    in 'A'..'F' -> this - 'A' + 10
    in 'a'..'f' -> this - 'a' + 10
    else -> null
}

/**
 * 判斷目錄是否不屬於人工維護的文件，例如建置輸出、執行目錄與 `docs/temp`。
 *
 * @param root repository 根目錄。
 * @param directory 要判斷的目錄。
 * @return 要略過時為 true。
 */
private fun isSkippedDirectory(root: File, directory: File): Boolean = directory.name in SKIPPED_DIRECTORY_NAMES ||
    directory.relativeTo(root).invariantSeparatorsPath == DOCS_TEMP_DIRECTORY

/** 不掃描的目錄名稱：建置輸出、Gradle 與 IDE 的資料，以及開發執行目錄。 */
private val SKIPPED_DIRECTORY_NAMES = setOf("build", ".gradle", ".git", ".idea", ".kotlin", "run", "out", "node_modules")

/** 不進版控的施工筆記目錄，相對於根目錄。 */
private const val DOCS_TEMP_DIRECTORY = "docs/temp"

/** 帶有協定的網址，例如 `https:` 與 `mailto:`。 */
private val EXTERNAL_LINK = Regex("^[a-zA-Z][a-zA-Z0-9+.-]*:")

/** 錨點中去掉的字元：保留文字、數字、底線、連字號與空白。 */
private val HEADING_PUNCTUATION = Regex("[^\\p{L}\\p{N}_\\- ]")
