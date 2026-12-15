package com.doublemoon1119.mahjongcraft.buildlogic.verification

import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.provider.ListProperty
import org.gradle.api.tasks.Internal
import org.gradle.api.tasks.TaskAction
import java.io.File

/**
 * 要求格式模組正式程式碼中每個 `@Serializable` 類別、物件與介面都有自己的 `@SerialName`。
 *
 * 沒有 `@SerialName` 時，序列化名稱是類別全名；多型資料會把它寫進 `type` 欄位，搬 package 或改類別名稱就讓舊資料
 * 無法讀取。明確名稱讓資料格式不受程式碼搬移影響。enum 型別除外，資料中寫的是項目名稱。
 */
abstract class VerifySerialNamesTask : DefaultTask() {
    /** repository 根目錄。 */
    @get:Internal
    abstract val rootDirectory: DirectoryProperty

    /** 需要檢查的格式模組 project 目錄。 */
    @get:Internal
    abstract val formatProjectDirectories: ListProperty<File>

    /** 一次列出所有缺少名稱的宣告。 */
    @TaskAction
    fun verifySerialNames() {
        val root = rootDirectory.get().asFile
        val violations = missingSerialNames(root, formatProjectDirectories.get())
        if (violations.isNotEmpty()) {
            throw GradleException(
                "Found @Serializable declarations without @SerialName in format modules " +
                    "(the class name would become part of the data):\n" +
                    violations.joinToString("\n") { "  - $it" },
            )
        }
    }
}

/**
 * 掃描格式模組的正式 source set，找出沒有 `@SerialName` 的 `@Serializable` 宣告。
 *
 * - 只檢查名稱以 `Main` 結尾的 source set。
 * - `@SerialName` 必須與 `@Serializable` 位於同一個宣告的註解中；巢狀宣告各自檢查。
 * - 名稱可以是字串或常數；註解可以寫完整名稱（例如 `@kotlinx.serialization.Serializable`）。
 * - 註解與字串的內容不算宣告。
 * - enum 型別略過。
 *
 * @param root repository 根目錄，用於產生相對路徑。
 * @param projectDirectories 格式模組 project 目錄。
 * @return 以「相對路徑:宣告所在行號 宣告名稱」標示的違規位置。
 */
internal fun missingSerialNames(root: File, projectDirectories: List<File>): List<String> = projectDirectories
    .flatMap { projectDir ->
        projectDir.resolve("src").listFiles()
            ?.filter { it.isDirectory && it.name.endsWith("Main") }
            .orEmpty()
    }
    .flatMap { sourceSet -> sourceSet.walkTopDown().filter { it.isFile && it.extension == "kt" }.toList() }
    .flatMap { source ->
        val text = source.readText().withoutCommentsAndStrings()
        DECLARATION.findAll(text)
            .filter { match ->
                val annotations = match.groupValues[1]
                SERIALIZABLE.containsMatchIn(annotations) &&
                    !SERIAL_NAME.containsMatchIn(annotations) &&
                    !ENUM.containsMatchIn(match.groupValues[2])
            }
            .map { match ->
                // 宣告名稱是比對結果的最後一段。
                val nameStart = match.range.last + 1 - match.groupValues[3].length
                val line = text.substring(0, nameStart).count { it == '\n' } + 1
                "${source.relativeTo(root).invariantSeparatorsPath}:$line ${match.groupValues[3]}"
            }
            .toList()
    }
    .sorted()

/**
 * 把註解與字串的內容換成空白，保留換行，讓行號不變。
 *
 * 字串只處理單行與三引號字串，足以涵蓋 DTO 原始碼；字串模板中的巢狀字串視為字串的一部分。
 */
internal fun String.withoutCommentsAndStrings(): String {
    val result = StringBuilder(length)
    var index = 0
    while (index < length) {
        val end = when {
            startsWith("//", index) -> indexOf('\n', index).let { if (it < 0) length else it }
            startsWith("/*", index) -> indexOf("*/", index + 2).let { if (it < 0) length else it + 2 }
            startsWith("\"\"\"", index) -> indexOf("\"\"\"", index + 3).let { if (it < 0) length else it + 3 }
            this[index] == '"' -> stringLiteralEnd(index)
            else -> -1
        }
        if (end < 0) {
            result.append(this[index])
            index++
        } else {
            substring(index, end).forEach { result.append(if (it == '\n') '\n' else ' ') }
            index = end
        }
    }
    return result.toString()
}

/** 從開頭的引號找出單行字串的結尾（含結尾引號），略過跳脫字元。 */
private fun String.stringLiteralEnd(start: Int): Int {
    var index = start + 1
    while (index < length && this[index] != '"' && this[index] != '\n') {
        index += if (this[index] == '\\') 2 else 1
    }
    return minOf(index + 1, length)
}

/** 一組註解（名稱可含套件；允許一層括號巢狀的參數）、修飾詞與宣告名稱。 */
private val DECLARATION: Regex = Regex(
    """((?:@[\w.]+\s*(?:\((?:[^()]|\([^()]*\))*\))?\s+)+)((?:\w+\s+)*?)(?:class|object|interface)\s+(\w+)""",
)

/** `@Serializable` 註解，可寫完整名稱、可帶參數。 */
private val SERIALIZABLE: Regex = Regex("""@(?:kotlinx\.serialization\.)?Serializable\b""")

/** `@SerialName` 註解，可寫完整名稱。 */
private val SERIAL_NAME: Regex = Regex("""@(?:kotlinx\.serialization\.)?SerialName\s*\(""")

/** enum 修飾詞。 */
private val ENUM: Regex = Regex("""\benum\b""")
