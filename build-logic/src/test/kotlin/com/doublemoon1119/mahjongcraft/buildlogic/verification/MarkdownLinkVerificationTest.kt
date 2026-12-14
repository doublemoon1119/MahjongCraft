package com.doublemoon1119.mahjongcraft.buildlogic.verification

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

    /** 參照定義的目標寫在下一行，或以角括號包住含空白的路徑時，同樣檢查目標。回報定義開始的行。 */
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
            listOf("README.md:2: docs/missing.md", "README.md:5: docs/my missing.md"),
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

    /** 連結、圖片與參照定義跨行時，回報開始的行，不是目標所在的行。 */
    @Test
    fun `links spanning lines report the line they start on`() {
        val text = """
            # Root
            [wrapped
            link](missing-a.md) ![wrapped
            image](missing-b.png)

            [label]:
              missing-c.md "missing-c.md"
        """.trimIndent()

        assertEquals(listOf(2 to "missing-a.md", 3 to "missing-b.png", 6 to "missing-c.md"), markdownLinkTargets(text))
    }

    /**
     * HTML 的連結取自解析後的元素：屬性名稱要剛好是 `href` 或 `src`，值解碼字元參照並去掉頭尾空白；
     * 註解、`<script>` 與行內程式碼裡的文字不算。行號是該段 HTML 開始的行。
     */
    @Test
    fun `html links come from the parsed elements`() {
        val text = """
            # Root
            <p align="center"><img src="docs/assets/logo.png" alt="logo" width="200"></p>

            <div>
            <img data-src="data.png" x:src="prefixed.png" src=real.png>
            <IMG SRC="upper.png">
            <!-- <img src="comment.png"> -->
            <script>var tag = '<img src="script.png">';</script>
            <pre><a href="pre.md">pre</a></pre>
            <a href="a&amp;b.md">entity</a> <a href=" spaced.md ">spaced</a> <a href="  ">blank</a>
            </div>

            Text `<img src="code.png">` then <img src="a.png"> [B](b.md) <img src="c.png">

            <link href="head.css">
        """.trimIndent()

        assertEquals(
            listOf(
                2 to "docs/assets/logo.png",
                4 to "real.png",
                4 to "upper.png",
                4 to "pre.md",
                4 to "a&b.md",
                4 to "spaced.md",
                13 to "a.png",
                13 to "b.md",
                13 to "c.png",
                15 to "head.css",
            ),
            MarkdownDocument(text).linkTargets(),
        )
    }

    /** README 開頭的置中圖片與標題寫法：取出本地圖片，外部網址不檢查，行號是整段 HTML 開始的行。 */
    @Test
    fun `readme banners yield their local images`() {
        val text = """
            <p align="center"><img src="docs/assets/branding/logo.png" alt="logo" width="200"></p>
            <h1 align="center">MahjongCraft  <br>
                <a href="https://example.com/a"><img src="https://example.com/a.svg" alt="a"></a>
                <br>
            </h1>

            <p align="center"><img src="../../docs/assets/branding/banner.jpg" alt="banner"></p>
        """.trimIndent()

        assertEquals(listOf(1 to "docs/assets/branding/logo.png", 7 to "../../docs/assets/branding/banner.jpg"), markdownLinkTargets(text))
    }

    /** 重複的標題依 GitHub 的規則加上沒用過的編號。 */
    @Test
    fun `repeated headings get unused suffixes`() {
        assertEquals(listOf("guide", "guide-1", "guide-1-1"), markdownHeadingAnchors("# Guide\n# Guide\n# Guide-1\n"))
        assertEquals(
            listOf("guide", "guide-1", "guide-2", "guide-3", "guide-4"),
            markdownHeadingAnchors("# Guide\n# Guide-1\n# Guide-2\n# Guide\n# Guide\n"),
        )
    }

    /** `<a name>` 的自訂錨點可以連結，但不佔用標題的編號；其他元素的 `name` 不是錨點，標題裡的自訂錨點也算。 */
    @Test
    fun `custom anchors come from named links`() {
        assertEquals(setOf("guide"), markdownAnchors("<a name=\"guide\"></a>\n\n# Guide\n"))
        assertEquals(setOf("guide", "guide-1"), markdownAnchors("<a name=\"guide\"></a>\n\n# Guide\n# Guide\n"))
        assertEquals(setOf("guide", "index"), markdownAnchors("# Guide <a name=\"index\"></a>\n\n<input name=\"field\">\n"))
        assertEquals(setOf(" Spaced "), markdownAnchors("<a name=\" Spaced \"></a> <a name=\"\"></a>\n"))
    }

    /** 連結中的錨點以 UTF-8 百分比解碼一次再比對，加號保持原樣；編碼不完整或不是有效的 UTF-8 時是壞連結。 */
    @Test
    fun `anchors are percent-decoded once`() = withFixture { root ->
        root.resolve("docs/guide.md").write(
            """
            <a name="named"></a> <a name="a+b"></a> <a name="中"></a> <a name="${'\uFFFD'}"></a>

            # Guide
            """.trimIndent(),
        )
        root.resolve("README.md").write(
            """
            # Root
            [named](docs/guide.md#named) [plus](docs/guide.md#a+b) [encoded plus](docs/guide.md#a%2Bb)
            [chinese](docs/guide.md#%E4%B8%AD) [replacement](docs/guide.md#%EF%BF%BD) [heading](docs/guide.md#gu%69de)
            [twice](docs/guide.md#%2567uide)
            [malformed](docs/guide.md#%zz) [full width](docs/guide.md#gu%６９de)
            [invalid](docs/guide.md#%FF)
            [missing](docs/guide.md#nowhere)
            """.trimIndent(),
        )

        assertEquals(
            listOf(
                "README.md:4: docs/guide.md#%2567uide",
                "README.md:5: docs/guide.md#%zz",
                "README.md:5: docs/guide.md#gu%６９de",
                "README.md:6: docs/guide.md#%FF",
                "README.md:7: docs/guide.md#nowhere",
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
