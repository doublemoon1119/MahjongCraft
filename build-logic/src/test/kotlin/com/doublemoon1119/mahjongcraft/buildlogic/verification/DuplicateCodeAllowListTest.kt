package com.doublemoon1119.mahjongcraft.buildlogic.verification

import kotlin.io.path.createTempDirectory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** [DuplicateCodeAllowList] 的格式、路徑樣式與分類測試，以及 [DuplicateCodeGroup] 結果檔的讀寫。 */
class DuplicateCodeAllowListTest {
    /** 只有原因的段落是說明；項目記錄第一行的行號、去掉 `# ` 的原因與路徑樣式。 */
    @Test
    fun `parses entries and skips comment-only blocks`() {
        val list = DuplicateCodeAllowList.parse(
            """
            # How this file works.

            # Each loader registers the same events.
            # Second reason line.
            platform/**/forge/**/ClientEvents.kt
            platform/**/neoforge/**/ClientEvents.kt

            # Example modules copy the built-in setup on purpose.
            example/**
            """.trimIndent(),
        )

        assertEquals(listOf(3, 8), list.entries.map { it.line })
        assertEquals(listOf("Each loader registers the same events.", "Second reason line."), list.entries[0].reasons)
        assertEquals(listOf("example/**"), list.entries[1].patterns)
    }

    /** 有路徑樣式卻沒有原因，或原因行只有 `#`，都是格式錯誤。 */
    @Test
    fun `rejects entries without a reason`() {
        assertFailsWith<IllegalArgumentException> { DuplicateCodeAllowList.parse("a/B.kt\n") }
        assertFailsWith<IllegalArgumentException> { DuplicateCodeAllowList.parse("#\na/B.kt\n") }
        assertFailsWith<IllegalArgumentException> { DuplicateCodeAllowList.parse("#reason\na/B.kt\n") }
    }

    /** `**` 跨目錄，`*` 與 `?` 只在一層之內；樣式比對整個路徑。 */
    @Test
    fun `matches path patterns`() {
        val entry = DuplicateCodeAllowList.parse("# reason\nsrc/**/Block.kt\nlib/*.kt\nv?/X.kt\n").entries.single()

        assertTrue(entry.allows(group("src/Block.kt")))
        assertTrue(entry.allows(group("src/a/b/Block.kt")))
        assertTrue(entry.allows(group("lib/A.kt")))
        assertTrue(entry.allows(group("v1/X.kt")))
        assertFalse(entry.allows(group("lib/a/A.kt")))
        assertFalse(entry.allows(group("v12/X.kt")))
        assertFalse(entry.allows(group("other/src/Block.kt")))
        assertFalse(entry.allows(group("src/a/MahjongBlock.kt")))
    }

    /** 每一處都符合同一項才保留；沒有保留任何重複的項目過時。 */
    @Test
    fun `classifies groups and finds stale entries`() {
        val list = DuplicateCodeAllowList.parse(
            """
            # Loader pairs.
            forge/**
            neoforge/**

            # Unused.
            gone/**
            """.trimIndent(),
        )
        val kept = group("forge/A.kt", "neoforge/A.kt")
        val mixed = group("forge/B.kt", "common/B.kt")

        val verdict = list.evaluate(listOf(kept, mixed))

        assertEquals(listOf(mixed), verdict.unexpected)
        assertEquals(mapOf(list.entries[0] to listOf(kept)), verdict.allowed)
        assertEquals(listOf(list.entries[1]), verdict.stale)
        assertFalse(verdict.passed)
    }

    /** 寫出的結果檔讀回後相同，路徑中的空白也保留。 */
    @Test
    fun `round-trips scan results`() {
        val directory = createTempDirectory("duplicate-code").toFile()
        try {
            val groups = listOf(
                DuplicateCodeGroup(tokens = 120, lines = 14, places = listOf(DuplicateCodePlace("a b/C.kt", 3, 16), DuplicateCodePlace("d/E.kt", 40, 53))),
                DuplicateCodeGroup(tokens = 101, lines = 9, places = listOf(DuplicateCodePlace("f/G.kt", 1, 9), DuplicateCodePlace("f/G.kt", 20, 28))),
            )
            val file = directory.resolve("scan.txt")

            DuplicateCodeGroup.writeAll(groups, file)

            assertEquals(groups, DuplicateCodeGroup.readAll(file))
        } finally {
            directory.deleteRecursively()
        }
    }

    private fun group(vararg paths: String): DuplicateCodeGroup =
        DuplicateCodeGroup(tokens = 100, lines = 10, places = paths.map { DuplicateCodePlace(it, 1, 10) })
}
