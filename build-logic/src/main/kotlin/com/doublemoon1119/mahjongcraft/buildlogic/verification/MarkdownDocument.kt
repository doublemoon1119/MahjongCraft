package com.doublemoon1119.mahjongcraft.buildlogic.verification

import org.commonmark.node.AbstractVisitor
import org.commonmark.node.Code
import org.commonmark.node.Heading
import org.commonmark.node.HtmlBlock
import org.commonmark.node.HtmlInline
import org.commonmark.node.Image
import org.commonmark.node.Link
import org.commonmark.node.LinkReferenceDefinition
import org.commonmark.node.Node
import org.commonmark.node.SourceSpan
import org.commonmark.node.Text
import org.commonmark.parser.IncludeSourceSpans
import org.commonmark.parser.Parser
import org.jsoup.Jsoup
import org.jsoup.nodes.Element

/**
 * 依 CommonMark 規格解析一份 Markdown 文件，取出連結目標、標題文字與自訂錨點。
 *
 * - 連結目標包含行內連結與圖片、參照式連結的定義，以及 HTML 的 `href` 與 `src`。註腳的定義（`[^1]:`）不是連結。
 * - 使用參照式連結的地方（例如 `[文字][名稱]`）不另外列出，它的目標在定義那一行列出一次。
 * - 程式碼區塊（反引號、`~~~` 與縮排）與行內程式碼裡的內容都不算。
 * - 標題包含 `#` 開頭的標題與底線式標題，文字是標題顯示出來的文字。
 * - 回報的行號是連結、圖片、參照定義或該段 HTML 開始的行，不是目標本身所在的行。
 *
 * HTML 只支援簡單的寫法：
 * - CommonMark 切出的每一段 HTML（HTML 區塊或段落中的一段行內 HTML）各自以 HTML5 規則解析，只取解析結果中保留下來的元素，
 *   依解析後的元素順序列出。
 * - 被 Markdown 拆成多段的 HTML 不保證正確，例如段落中跨好幾段的 `<script>`，或被空行拆開的表格。
 *   單獨一段裡缺少外層的標籤（例如沒有 `<table>` 的 `<td>`）會被解析規則捨棄；解析時搬動或重建的元素依解析結果的順序列出，可能重複。
 * - HTML 區塊裡的 Markdown 語法不另外解析。
 * - 屬性名稱不分大小寫，屬性值先解碼字元參照（例如 `&amp;`）。
 * - `href` 與 `src` 的值去掉頭尾空白後作為連結目標，空值略過。
 * - 自訂錨點只認 `<a name="...">` 的 `name`，照解碼後的值原樣比對，區分大小寫、不去空白，空的 `name` 不算。
 * - 結果不保證與 GitHub 的渲染相同，例如 GitHub 會過濾 `<script>` 等標籤。
 *
 * @param text Markdown 全文。
 */
internal class MarkdownDocument(private val text: String) {
    /** 解析後的文件，保留每個節點在原文中的位置。 */
    private val document: Node = Parser.builder().includeSourceSpans(IncludeSourceSpans.BLOCKS_AND_INLINES).build().parse(text)

    /** 原文的每一行，用來判斷連結是否直接寫出目標。 */
    private val lines: List<String> = text.lines()

    /**
     * 文件中的所有連結目標，依原文順序排列。
     *
     * @return 連結開始的行號（從 1 開始）與目標文字。
     */
    fun linkTargets(): List<Pair<Int, String>> = buildList {
        document.accept(
            object : AbstractVisitor() {
                override fun visit(link: Link) {
                    if (isInline(link.sourceSpans)) add(startLine(link) to link.destination)
                    visitChildren(link)
                }

                override fun visit(image: Image) {
                    if (isInline(image.sourceSpans)) add(startLine(image) to image.destination)
                    visitChildren(image)
                }

                override fun visit(definition: LinkReferenceDefinition) {
                    if (!definition.label.startsWith("^")) add(startLine(definition) to definition.destination)
                }

                override fun visit(htmlBlock: HtmlBlock) = addHtmlLinks(htmlBlock, htmlBlock.literal)

                override fun visit(htmlInline: HtmlInline) = addHtmlLinks(htmlInline, htmlInline.literal)

                /**
                 * 取出一段 HTML 的 `href` 與 `src`。
                 *
                 * @param node 這段 HTML 的節點，行號取它開始的行。
                 * @param html HTML 原文。
                 */
                private fun addHtmlLinks(node: Node, html: String) {
                    val line = startLine(node)
                    htmlElements(html).forEach { element ->
                        element.attributes().forEach { attribute ->
                            val value = attribute.value.trim()
                            if (attribute.key in HTML_LINK_ATTRIBUTES && value.isNotEmpty()) add(line to value)
                        }
                    }
                }
            },
        )
    }

    /**
     * 文件中所有標題顯示出來的文字，依出現順序排列。
     *
     * @return 標題文字。
     */
    fun headingTexts(): List<String> = buildList {
        document.accept(
            object : AbstractVisitor() {
                override fun visit(heading: Heading) {
                    add(buildString { appendLiteralText(heading) }.trim())
                }
            },
        )
    }

    /**
     * 文件中 HTML 寫出的自訂錨點，也就是 `<a name="...">` 的 `name`，依出現順序排列。標題裡的 HTML 也算。
     *
     * @return 自訂錨點。
     */
    fun customAnchors(): List<String> = buildList {
        document.accept(
            object : AbstractVisitor() {
                override fun visit(htmlBlock: HtmlBlock) = addAnchors(htmlBlock.literal)

                override fun visit(htmlInline: HtmlInline) = addAnchors(htmlInline.literal)

                /**
                 * 取出一段 HTML 中 `<a>` 的 `name`。
                 *
                 * @param html HTML 原文。
                 */
                private fun addAnchors(html: String) {
                    htmlElements(html).filter { it.normalName() == "a" && it.attr("name").isNotEmpty() }.forEach { add(it.attr("name")) }
                }
            },
        )
    }

    /**
     * 判斷連結或圖片是否直接寫出目標，例如 `[文字](目標)`。使用參照定義的寫法以 `]` 結尾。
     *
     * @param spans 連結在原文中的位置。
     * @return 直接寫出目標時為 true。
     */
    private fun isInline(spans: List<SourceSpan>): Boolean {
        val last = spans.lastOrNull() ?: return false
        val line = lines.getOrNull(last.lineIndex) ?: return false
        return line.getOrNull(last.columnIndex + last.length - 1) == ')'
    }

    private companion object {
        /** 視為連結目標的 HTML 屬性。解析後的屬性名稱一律是小寫。 */
        val HTML_LINK_ATTRIBUTES = setOf("href", "src")

        /**
         * 節點開始的行。
         *
         * @param node 要查詢的節點。
         * @return 從 1 開始的行號。
         */
        fun startLine(node: Node): Int = (node.sourceSpans.firstOrNull()?.lineIndex ?: 0) + 1

        /**
         * 把一段 HTML 單獨以 HTML5 規則解析成完整文件，依文件順序列出所有元素，包含 `<head>` 裡的元素。
         *
         * @param html HTML 原文。
         * @return 解析結果中的元素。
         */
        fun htmlElements(html: String): List<Element> = Jsoup.parse(html).allElements

        /**
         * 依序接上節點底下的文字與行內程式碼，得到顯示出來的文字。
         *
         * @param node 要取出文字的節點。
         */
        fun StringBuilder.appendLiteralText(node: Node) {
            var child = node.firstChild
            while (child != null) {
                when (child) {
                    is Text -> append(child.literal)
                    is Code -> append(child.literal)
                    else -> appendLiteralText(child)
                }
                child = child.next
            }
        }
    }
}
