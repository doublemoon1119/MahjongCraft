package com.doublemoon1119.mahjongcraft.buildlogic.verification

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** 更新說明的段落與小節格式。 */
class ChangelogVerificationTest {
    /** 尚未發布的段落在前，已發布的段落帶版本與日期，固定小節即使空著也保留。 */
    @Test
    fun `a changelog in the guide's format passes`() {
        val text = """
            # Changelog

            ## Unreleased

            ### Breaking changes

            ### Deprecated

            ### Added

            - A thing.

            ## 0.4.1-beta.1 - 2027-01-15

            ### Breaking changes

            ### Deprecated

            ### Changed

            ### Fixed
        """.trimIndent()

        assertEquals(emptyList(), changelogProblems(text))
    }

    /** 缺少固定小節、順序錯誤、多出的小節與格式不對的標題都會被列出。 */
    @Test
    fun `missing or misplaced sections are reported`() {
        val text = """
            # Changelog

            ## 0.4.0 - 2027-01-01

            ### Deprecated

            ### Breaking changes

            ## Unreleased

            ### Breaking changes

            ### Deprecated

            ### Fixed

            ### Added

            ## 0.3
        """.trimIndent()

        val problems = changelogProblems(text)

        assertEquals(5, problems.size, problems.joinToString("\n"))
        assertTrue(problems.any { "\"0.4.0 - 2027-01-01\" must start with" in it })
        assertTrue(problems.any { "\"Unreleased\" must be the first section" in it })
        assertTrue(problems.any { "section \"Unreleased\" may then have only" in it })
        assertTrue(problems.any { "section \"0.3\" must be" in it })
        assertTrue(problems.any { "section \"0.3\" must start with" in it })
    }

    /** 沒有標題或版本段落的檔案不通過。 */
    @Test
    fun `a file without the title or any section fails`() {
        assertEquals(
            listOf("the first line must be \"# Changelog\"", "no version section"),
            changelogProblems("Changes\n\n- something\n"),
        )
    }

    /** 兩種語言的更新說明先列完英文，再以相同順序列出條數相同的中文；續行與內層條目不計入條數。 */
    @Test
    fun `a bilingual changelog lists all English text before the Chinese text`() {
        val text = """
            # Changelog

            ## Unreleased

            ### Breaking changes

            - One entry that
              continues.
              - A detail.

            ### Deprecated

            ### Fixed

            - A fix.
            - Another fix.

            ### 不相容改動

            - 一條。

            ### 已棄用

            ### 修正

            - 一個修正。
            - 另一個修正。
        """.trimIndent()

        assertEquals(emptyList(), changelogProblems(text, bilingual = true))
    }

    /** 中文條數不同、缺少或順序不同的中文小節都會被列出；只有英文的更新說明不接受中文小節。 */
    @Test
    fun `a bilingual changelog with missing translations is reported`() {
        val missingEntry = "# Changelog\n## Unreleased\n### Breaking changes\n- One.\n- Two.\n### Deprecated\n### 不相容改動\n- 一。\n### 已棄用\n"
        val wrongOrder = "# Changelog\n## Unreleased\n### Breaking changes\n### Deprecated\n### 已棄用\n### 不相容改動\n"
        val englishOnly = "# Changelog\n## Unreleased\n### Breaking changes\n### Deprecated\n"

        assertEquals(
            listOf("section \"Unreleased\" has 2 entries under \"Breaking changes\" but 1 under \"不相容改動\""),
            changelogProblems(missingEntry, bilingual = true),
        )
        val missingSections = listOf("section \"Unreleased\" must have \"不相容改動\", \"已棄用\" after the English text, in this order")
        assertEquals(missingSections, changelogProblems(wrongOrder, bilingual = true))
        assertEquals(missingSections, changelogProblems(englishOnly, bilingual = true))
        assertEquals(1, changelogProblems(wrongOrder).size)
    }
}
