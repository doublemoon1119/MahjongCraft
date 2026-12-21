package com.doublemoon1119.mahjongcraft.buildlogic.verification

import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.provider.SetProperty
import org.gradle.api.tasks.Internal
import org.gradle.api.tasks.TaskAction
import java.io.File

/** 每個版本段落固定的小節，依序出現，即使沒有內容也保留。 */
private val REQUIRED_SUBSECTIONS: List<String> = listOf("Breaking changes", "Deprecated")

/** 固定小節之後可依需要出現的小節，依此順序。 */
private val OPTIONAL_SUBSECTIONS: List<String> = listOf("Added", "Changed", "Fixed")

/** 每個英文小節對應的繁體中文小節標題，用於兩種語言的更新說明。 */
private val CHINESE_SUBSECTIONS: Map<String, String> = mapOf(
    "Breaking changes" to "不相容改動",
    "Deprecated" to "已棄用",
    "Added" to "新增",
    "Changed" to "變更",
    "Fixed" to "修正",
)

/** 尚未發布的段落標題。 */
private const val UNRELEASED_HEADING: String = "Unreleased"

/** 已發布段落的標題：版本與日期，例如 `0.4.1 - 2027-01-15`。 */
private val RELEASED_HEADING: Regex = Regex("""\d+\.\d+\.\d+(-[0-9A-Za-z.]+)? - \d{4}-\d{2}-\d{2}""")

/** 驗證每條版本線的 `CHANGELOG.md` 存在，且段落與小節符合版本指南的格式。 */
abstract class VerifyChangelogsTask : DefaultTask() {
    /** repository 根目錄。 */
    @get:Internal
    abstract val rootDirectory: DirectoryProperty

    /** 每條版本線的資料夾，`CHANGELOG.md` 放在其中。 */
    @get:Internal
    abstract val versionLineDirectories: SetProperty<File>

    /** [versionLineDirectories] 中，更新說明以英文與繁體中文撰寫的資料夾。 */
    @get:Internal
    abstract val bilingualDirectories: SetProperty<File>

    /** 一次列出所有版本線的問題。 */
    @TaskAction
    fun verifyChangelogs() {
        val root = rootDirectory.get().asFile
        val bilingual = bilingualDirectories.get()
        val problems = versionLineDirectories.get().sorted().flatMap { directory ->
            val changelog = directory.resolve("CHANGELOG.md")
            val path = changelog.relativeTo(root).invariantSeparatorsPath
            if (!changelog.isFile) listOf("$path: missing") else changelogProblems(changelog.readText(), bilingual = directory in bilingual).map { "$path: $it" }
        }
        if (problems.isNotEmpty()) {
            throw GradleException("Changelogs do not follow docs/contributing/versioning.md:\n" + problems.joinToString("\n") { "  - $it" })
        }
    }
}

/**
 * 檢查一份更新說明的結構。
 *
 * - 第一行是 `# Changelog`，至少有一個版本段落。
 * - 版本段落的標題是 `Unreleased` 或「版本 - 日期」；`Unreleased` 最多一個，且在最前面。
 * - 每個版本段落依序有 [REQUIRED_SUBSECTIONS]，之後只能依序出現 [OPTIONAL_SUBSECTIONS]，不重複。
 * - [bilingual] 時，英文小節全部結束後，以相同順序列出同一組小節的繁體中文版（標題見 [CHINESE_SUBSECTIONS]），每個小節的條數與英文相同。
 *
 * @param text 更新說明的內容。
 * @param bilingual 是否以英文與繁體中文撰寫。
 * @return 找到的問題；沒有問題時為空。
 */
internal fun changelogProblems(text: String, bilingual: Boolean = false): List<String> {
    val lines = text.lines()
    val problems = mutableListOf<String>()
    if (lines.firstOrNull() != "# Changelog") problems += "the first line must be \"# Changelog\""
    val sections = mutableListOf<Pair<String, MutableList<ChangelogSubsection>>>()
    lines.forEach { line ->
        when {
            line.startsWith("## ") -> sections += line.removePrefix("## ").trim() to mutableListOf()
            line.startsWith("### ") -> sections.lastOrNull()?.second?.add(ChangelogSubsection(line.removePrefix("### ").trim()))
                ?: problems.add("\"$line\" comes before any version section")
            line.startsWith("- ") -> sections.lastOrNull()?.second?.lastOrNull()?.let { it.entries++ }
        }
    }
    if (sections.isEmpty()) problems += "no version section"
    sections.forEachIndexed { index, (heading, subsections) ->
        when {
            heading == UNRELEASED_HEADING && index > 0 -> problems += "\"$UNRELEASED_HEADING\" must be the first section"
            heading != UNRELEASED_HEADING && !RELEASED_HEADING.matches(heading) ->
                problems += "section \"$heading\" must be \"$UNRELEASED_HEADING\" or \"<version> - <yyyy-mm-dd>\""
        }
        val english = if (bilingual) subsections.takeWhile { it.title !in CHINESE_SUBSECTIONS.values } else subsections
        val titles = english.map { it.title }
        val required = titles.take(REQUIRED_SUBSECTIONS.size)
        if (required != REQUIRED_SUBSECTIONS) problems += "section \"$heading\" must start with ${REQUIRED_SUBSECTIONS.joinToString { "\"$it\"" }}"
        val optional = titles.drop(REQUIRED_SUBSECTIONS.size)
        val ordered = optional.all { it in OPTIONAL_SUBSECTIONS } &&
            optional.zipWithNext().all { (a, b) -> OPTIONAL_SUBSECTIONS.indexOf(a) < OPTIONAL_SUBSECTIONS.indexOf(b) }
        if (!ordered) problems += "section \"$heading\" may then have only ${OPTIONAL_SUBSECTIONS.joinToString { "\"$it\"" }}, in this order"
        if (bilingual) problems += translationProblems(heading, english, chinese = subsections.drop(english.size))
    }
    return problems
}

/**
 * 更新說明中的一個小節。
 *
 * @property title 小節標題。
 * @property entries 最外層的條目數。
 */
private class ChangelogSubsection(val title: String, var entries: Int = 0)

/**
 * 檢查一個版本段落的繁體中文小節是否與英文小節一一對應。
 *
 * @param heading 版本段落的標題。
 * @param english 英文小節，依出現順序。
 * @param chinese 英文小節之後的所有小節，依出現順序。
 * @return 找到的問題；沒有問題時為空。
 */
private fun translationProblems(heading: String, english: List<ChangelogSubsection>, chinese: List<ChangelogSubsection>): List<String> {
    val expected = english.mapNotNull { CHINESE_SUBSECTIONS[it.title] }
    if (chinese.map { it.title } != expected) {
        return listOf("section \"$heading\" must have ${expected.joinToString { "\"$it\"" }} after the English text, in this order")
    }
    return english.zip(chinese).filter { (original, translated) -> original.entries != translated.entries }.map { (original, translated) ->
        "section \"$heading\" has ${original.entries} entries under \"${original.title}\" but ${translated.entries} under \"${translated.title}\""
    }
}
