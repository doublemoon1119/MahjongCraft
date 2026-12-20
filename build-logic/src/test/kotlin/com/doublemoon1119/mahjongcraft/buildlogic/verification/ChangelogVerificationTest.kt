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
}
