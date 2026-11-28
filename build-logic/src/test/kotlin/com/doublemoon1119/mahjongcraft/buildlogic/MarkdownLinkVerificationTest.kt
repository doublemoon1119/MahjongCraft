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
