package com.doublemoon1119.mahjongcraft.buildlogic

import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.tasks.Internal
import org.gradle.api.tasks.TaskAction
import java.io.File

/**
 * 驗證 repository 中 Markdown 文件的相對連結都指到存在的檔案，連到 Markdown 標題的錨點也存在。
 *
 * - 掃描工作目錄下所有 `.md` 檔，不論是否進版控，略過建置輸出、執行目錄與不進版控的 `docs/temp`。
 * - 檢查行內連結與圖片、參照式連結的定義，以及 HTML 的 `href` 與 `src`；網址與程式碼中的內容不檢查。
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
    val headingsByFile = mutableMapOf<File, Set<String>>()
    fun headingsOf(file: File) = headingsByFile.getOrPut(file.canonicalFile) { markdownHeadingAnchors(file.readText()) }
    return files.flatMap { file ->
        markdownLinkTargets(file.readText()).mapNotNull { (line, target) ->
            val path = target.substringBefore('#')
            val anchor = target.substringAfter('#', missingDelimiterValue = "")
            val destination = if (path.isEmpty()) file else file.parentFile.resolve(path)
            val broken = when {
                !destination.exists() -> true
                anchor.isEmpty() || destination.extension != "md" -> false
                else -> anchor !in headingsOf(destination)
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
internal fun markdownLinkTargets(text: String): List<Pair<Int, String>> {
    val fences = CodeFenceTracker()
    return text.lines().flatMapIndexed { index, rawLine ->
        if (fences.isCode(rawLine)) return@flatMapIndexed emptyList()
        val line = rawLine.replace(INLINE_CODE, "")
        (MARKDOWN_LINK.findAll(line) + LINK_DEFINITION.findAll(line) + HTML_LINK.findAll(line))
            .map { match -> match.groupValues.drop(1).first(String::isNotEmpty).trim() }
            .filter { target -> target.isNotEmpty() && !EXTERNAL_LINK.containsMatchIn(target) && !target.startsWith("/") }
            .map { target -> index + 1 to target }
            .toList()
    }
}

/**
 * 依 GitHub 的規則算出 Markdown 標題的錨點：轉小寫、去掉標點、空白換成 `-`，重複的標題依序加上 `-1`、`-2`。
 *
 * @param text Markdown 全文。
 * @return 所有標題的錨點。
 */
internal fun markdownHeadingAnchors(text: String): Set<String> {
    val fences = CodeFenceTracker()
    val counts = mutableMapOf<String, Int>()
    return buildSet {
        text.lines().forEach { line ->
            val heading = HEADING.matchEntire(line)
            if (!fences.isCode(line) && heading != null) {
                val base = heading.groupValues[1].trim().lowercase()
                    .replace(HEADING_PUNCTUATION, "")
                    .replace(' ', '-')
                val count = counts.getOrDefault(base, 0)
                counts[base] = count + 1
                add(if (count == 0) base else "$base-$count")
            }
        }
    }
}

/**
 * 逐行追蹤 Markdown 的程式碼區塊。
 *
 * 區塊以三個以上的 `` ` `` 或 `~` 開始，以同一種符號、至少同樣多個的一行結束；另一種符號的行屬於區塊內容。
 */
private class CodeFenceTracker {
    /** 目前區塊的開頭符號。不在區塊中時為 null。 */
    private var openFence: String? = null

    /**
     * 讀入下一行並判斷它是否屬於程式碼區塊，區塊的開頭與結尾行也算在內。
     *
     * @param line 下一行文字。
     * @return 屬於程式碼區塊時為 true。
     */
    fun isCode(line: String): Boolean {
        val fence = CODE_FENCE.find(line)?.groupValues?.get(1)
        val open = openFence
        when {
            open == null && fence != null -> openFence = fence
            open != null && fence != null && fence[0] == open[0] && fence.length >= open.length &&
                line.trim() == fence -> openFence = null
            open == null -> return false
        }
        return true
    }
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

/** 連結標題的三種寫法：`"標題"`、`'標題'` 與 `(標題)`。 */
private const val LINK_TITLE = """(?:\s+(?:"[^"]*"|'[^']*'|\([^)]*\)))?"""

/** Markdown 行內連結與圖片的目標，例如 `[文字](目標 "標題")`。 */
private val MARKDOWN_LINK = Regex("""\]\(\s*<?([^)\s>]+)>?""" + LINK_TITLE + """\s*\)""")

/** 參照式連結的定義，例如 `[名稱]: 目標 "標題"`。註腳的 `[^1]:` 不是連結。 */
private val LINK_DEFINITION = Regex("""^\s*\[[^\]^][^\]]*\]:\s*<?([^\s>]+)>?""" + LINK_TITLE + """\s*$""")

/** HTML 標籤以雙引號或單引號寫的 `href` 與 `src` 屬性。 */
private val HTML_LINK = Regex("""(?:href|src)\s*=\s*(?:"([^"]+)"|'([^']+)')""")

/** 程式碼區塊的開頭或結尾符號：行首空白後的三個以上 `` ` `` 或 `~`，清單中縮排的區塊也算。 */
private val CODE_FENCE = Regex("""^\s*(`{3,}|~{3,})""")

/** 行內程式碼。 */
private val INLINE_CODE = Regex("`[^`]*`")

/** 帶有協定的網址，例如 `https:` 與 `mailto:`。 */
private val EXTERNAL_LINK = Regex("^[a-zA-Z][a-zA-Z0-9+.-]*:")

/** Markdown ATX 標題。 */
private val HEADING = Regex("^#{1,6}\\s+(.+?)\\s*#*\\s*$")

/** 錨點中去掉的字元：保留文字、數字、底線、連字號與空白。 */
private val HEADING_PUNCTUATION = Regex("[^\\p{L}\\p{N}_\\- ]")
