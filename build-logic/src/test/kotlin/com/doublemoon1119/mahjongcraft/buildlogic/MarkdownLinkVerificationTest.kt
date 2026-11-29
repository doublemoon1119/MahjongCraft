package com.doublemoon1119.mahjongcraft.buildlogic

import java.io.File
import kotlin.io.path.createTempDirectory
import kotlin.test.Test
import kotlin.test.assertEquals

/** 驗證 Markdown 連結檢查找出的壞連結，以及它略過的內容。 */
class MarkdownLinkVerificationTest {
    /** 指到存在的檔案、目錄與標題的連結都通過，網址與程式碼中的內容不檢查。 */
    @Test
    fun `valid links and ignored content pass`() = withFixture { root ->
        root.resolve("docs/guide.md").write(
            """
            # Guide

            ## Public API Compatibility

            ## Notes
            ## Notes
            """.trimIndent(),
        )
        root.resolve("docs/image.png").write("")
        root.resolve("README.md").write(
            """
            # Root
            See the [guide](docs/guide.md), [compatibility](docs/guide.md#public-api-compatibility),
            [second notes](docs/guide.md#notes-1), [docs](docs/), [top](#root) and
            <img src="docs/image.png" alt="image">.
            [site](https://example.com/missing), [mail](mailto:someone@example.com), `[code](missing.md)`

            ```
            [fenced](missing.md)
            ```
            """.trimIndent(),
        )

        assertEquals(emptyList(), brokenMarkdownLinks(root, markdownFiles(root)))
    }

    /** 不存在的檔案、標題與 HTML 屬性連結都會列出所在檔案與行號。 */
    @Test
    fun `broken files and anchors are reported`() = withFixture { root ->
        root.resolve("docs/guide.md").write("# Guide\n")
        root.resolve("README.md").write(
            """
            # Root
            [missing](docs/missing.md)
            [anchor](docs/guide.md#nowhere)
            <a href="docs/gone.md">gone</a>
            [self](#nothing)
            """.trimIndent(),
        )

        assertEquals(
            listOf(
                "README.md:2: docs/missing.md",
                "README.md:3: docs/guide.md#nowhere",
                "README.md:4: docs/gone.md",
                "README.md:5: #nothing",
            ),
            brokenMarkdownLinks(root, markdownFiles(root)),
        )
    }

    /** 參照式連結定義、三種連結標題寫法與單引號 HTML 屬性都會檢查；註腳不是連結。 */
    @Test
    fun `reference definitions, link titles and single-quoted attributes are checked`() = withFixture { root ->
        root.resolve("docs/guide.md").write("# Guide\n")
        root.resolve("README.md").write(
            """
            # Root
            [double](docs/guide.md "Guide") [single](docs/guide.md 'Guide') [paren](docs/guide.md (Guide))
            [double gone](docs/a.md "Title") [single gone](docs/b.md 'Title') [paren gone](docs/c.md (Title))
            <a href='docs/guide.md'>guide</a> <img src='docs/d.png'>

            [Guide link][guide] and [missing link][missing].
            Text with a footnote.[^1]

            [guide]: docs/guide.md "Guide"
            [missing]: <docs/e.md> 'Missing'
              [indented]: docs/f.md
            [^1]: The footnote text, not a link target.
            """.trimIndent(),
        )

        assertEquals(
            listOf(
                "README.md:3: docs/a.md",
                "README.md:3: docs/b.md",
                "README.md:3: docs/c.md",
                "README.md:4: docs/d.png",
                "README.md:10: docs/e.md",
                "README.md:11: docs/f.md",
            ),
            brokenMarkdownLinks(root, markdownFiles(root)),
        )
    }

    /** `~~~` 也是程式碼區塊；另一種符號或較短的符號不會結束區塊。 */
    @Test
    fun `tilde fences and mismatched fence markers keep code out of the check`() = withFixture { root ->
        root.resolve("README.md").write(
            """
            # Root
            ~~~
            [tilde](missing-a.md)
            ```
            [backtick inside tilde](missing-b.md)
            ~~~
            ````markdown
            ```
            [shorter fence inside](missing-c.md)
            ````
              - item
                ```
                [indented](missing-d.md)
                ```
            [after](missing-e.md)
            """.trimIndent(),
        )

        assertEquals(listOf("README.md:15: missing-e.md"), brokenMarkdownLinks(root, markdownFiles(root)))
    }

    /** 程式碼區塊中的標題不產生錨點，`~~~` 區塊也一樣。 */
    @Test
    fun `headings inside tilde fences are not anchors`() = withFixture { root ->
        root.resolve("README.md").write(
            """
            # Root
            ~~~
            # Fenced
            ~~~
            [fenced](#fenced)
            """.trimIndent(),
        )

        assertEquals(listOf("README.md:5: #fenced"), brokenMarkdownLinks(root, markdownFiles(root)))
    }

    /** 空行後縮排四格的程式碼範例不是參照定義，不檢查其中的連結。 */
    @Test
    fun `an indented code example is not a reference definition`() = withFixture { root ->
        root.resolve("README.md").write(
            """
            # Root

                [sample]: missing.md
            """.trimIndent(),
        )

        assertEquals(emptyList(), brokenMarkdownLinks(root, markdownFiles(root)))
    }

    /** 參照定義的目標寫在下一行，或以角括號包住含空白的路徑時，同樣檢查目標。 */
    @Test
    fun `wrapped definitions and spaced targets in angle brackets are checked`() = withFixture { root ->
        root.resolve("docs/my guide.md").write("# Guide\n")
        root.resolve("README.md").write(
            """
            # Root
            [wrapped]:
              docs/missing.md
            [spaced]: <docs/my guide.md>
            [spaced gone]: <docs/my missing.md>
            """.trimIndent(),
        )

        assertEquals(
            listOf("README.md:3: docs/missing.md", "README.md:5: docs/my missing.md"),
            brokenMarkdownLinks(root, markdownFiles(root)),
        )
    }

    /** 底線式標題與 `#` 開頭的標題一樣產生錨點。 */
    @Test
    fun `setext headings produce anchors`() = withFixture { root ->
        root.resolve("README.md").write(
            """
            Overview
            ========

            Details
            -------

            [overview](#overview) [details](#details) [missing](#nowhere)
            """.trimIndent(),
        )

        assertEquals(listOf("README.md:7: #nowhere"), brokenMarkdownLinks(root, markdownFiles(root)))
    }

    /** 建置輸出、執行目錄與 `docs/temp` 中的 Markdown 不在檢查範圍內。 */
    @Test
    fun `generated and temporary directories are skipped`() = withFixture { root ->
        root.resolve("README.md").write("# Root\n")
        listOf("build", "module/run", "docs/temp", ".gradle").forEach { directory ->
            root.resolve("$directory/notes.md").write("[missing](missing.md)\n")
        }

        assertEquals(listOf("README.md"), markdownFiles(root).map { it.relativeTo(root).invariantSeparatorsPath })
    }

    /**
     * 在暫存目錄執行測試，結束後刪除。
     *
     * @param block 使用暫存根目錄的測試內容。
     */
    private fun withFixture(block: (File) -> Unit) {
        val root = createTempDirectory("markdown-links").toFile()
        try {
            block(root)
        } finally {
            root.deleteRecursively()
        }
    }

    /**
     * 建立父目錄並寫入文字。
     *
     * @param text 檔案內容。
     */
    private fun File.write(text: String) {
        parentFile.mkdirs()
        writeText(text)
    }
}
