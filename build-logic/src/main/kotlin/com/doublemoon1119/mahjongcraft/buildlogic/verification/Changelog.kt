package com.doublemoon1119.mahjongcraft.buildlogic.verification

/** 尚未發布的段落標題。 */
internal const val UNRELEASED_HEADING: String = "Unreleased"

/** 已發布段落的標題：版本與日期，例如 `0.4.1 - 2027-01-15`。 */
private val RELEASED_HEADING: Regex = Regex("""(\d+\.\d+\.\d+(?:-[0-9A-Za-z.]+)?) - \d{4}-\d{2}-\d{2}""")

/**
 * 更新說明中的一個版本段落。
 *
 * @property heading 標題，不含 `## `。
 * @property subsections 段落中的小節，依出現順序。
 */
internal class ChangelogSection(val heading: String, val subsections: List<ChangelogSubsection>) {
    /** 已發布的段落的版本；尚未發布或標題格式不對時為 null。 */
    val version: String? get() = RELEASED_HEADING.matchEntire(heading)?.groupValues?.get(1)
}

/**
 * 更新說明中的一個小節。
 *
 * @property title 標題，不含 `### `。
 * @property lines 標題之後、下一個標題之前的內容。
 */
internal class ChangelogSubsection(val title: String, val lines: List<String>) {
    /** 最外層的條目數。 */
    val entries: Int get() = lines.count { it.startsWith("- ") }
}

/**
 * 把更新說明分成版本段落與小節。
 *
 * @param text 更新說明的內容。
 * @return 版本段落，依出現順序。小節之外的內容不在其中。
 */
internal fun changelogSections(text: String): List<ChangelogSection> {
    val sections = mutableListOf<Pair<String, MutableList<Pair<String, MutableList<String>>>>>()
    text.lines().forEach { line ->
        when {
            line.startsWith("## ") -> sections += line.removePrefix("## ").trim() to mutableListOf()
            line.startsWith("### ") -> sections.lastOrNull()?.second?.add(line.removePrefix("### ").trim() to mutableListOf())
            else -> sections.lastOrNull()?.second?.lastOrNull()?.second?.add(line)
        }
    }
    return sections.map { (heading, subsections) -> ChangelogSection(heading, subsections.map { (title, lines) -> ChangelogSubsection(title, lines) }) }
}
