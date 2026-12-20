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

    /** 一次列出所有版本線的問題。 */
    @TaskAction
    fun verifyChangelogs() {
        val root = rootDirectory.get().asFile
        val problems = versionLineDirectories.get().sorted().flatMap { directory ->
            val changelog = directory.resolve("CHANGELOG.md")
            val path = changelog.relativeTo(root).invariantSeparatorsPath
            if (!changelog.isFile) listOf("$path: missing") else changelogProblems(changelog.readText()).map { "$path: $it" }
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
 *
 * @param text 更新說明的內容。
 * @return 找到的問題；沒有問題時為空。
 */
internal fun changelogProblems(text: String): List<String> {
    val lines = text.lines()
    val problems = mutableListOf<String>()
    if (lines.firstOrNull() != "# Changelog") problems += "the first line must be \"# Changelog\""
    val sections = mutableListOf<Pair<String, MutableList<String>>>()
    lines.forEach { line ->
        when {
            line.startsWith("## ") -> sections += line.removePrefix("## ").trim() to mutableListOf()
            line.startsWith("### ") -> sections.lastOrNull()?.second?.add(line.removePrefix("### ").trim())
                ?: problems.add("\"$line\" comes before any version section")
        }
    }
    if (sections.isEmpty()) problems += "no version section"
    sections.forEachIndexed { index, (heading, subsections) ->
        when {
            heading == UNRELEASED_HEADING && index > 0 -> problems += "\"$UNRELEASED_HEADING\" must be the first section"
            heading != UNRELEASED_HEADING && !RELEASED_HEADING.matches(heading) ->
                problems += "section \"$heading\" must be \"$UNRELEASED_HEADING\" or \"<version> - <yyyy-mm-dd>\""
        }
        val required = subsections.take(REQUIRED_SUBSECTIONS.size)
        if (required != REQUIRED_SUBSECTIONS) problems += "section \"$heading\" must start with ${REQUIRED_SUBSECTIONS.joinToString { "\"$it\"" }}"
        val optional = subsections.drop(REQUIRED_SUBSECTIONS.size)
        val ordered = optional.all { it in OPTIONAL_SUBSECTIONS } &&
            optional.zipWithNext().all { (a, b) -> OPTIONAL_SUBSECTIONS.indexOf(a) < OPTIONAL_SUBSECTIONS.indexOf(b) }
        if (!ordered) problems += "section \"$heading\" may then have only ${OPTIONAL_SUBSECTIONS.joinToString { "\"$it\"" }}, in this order"
    }
    return problems
}
