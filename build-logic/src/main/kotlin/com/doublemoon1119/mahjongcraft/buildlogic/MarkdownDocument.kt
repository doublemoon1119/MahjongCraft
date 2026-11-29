package com.doublemoon1119.mahjongcraft.buildlogic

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

/**
 * 依 CommonMark 規格解析一份 Markdown 文件，取出連結目標與標題文字。
 *
 * - 連結目標包含行內連結與圖片、參照式連結的定義，以及 HTML 的 `href` 與 `src`。註腳的定義（`[^1]:`）不是連結。
 * - 使用參照式連結的地方（例如 `[文字][名稱]`）不另外列出，它的目標在定義那一行列出一次。
 * - 程式碼區塊（反引號、`~~~` 與縮排）與行內程式碼裡的內容都不算。
 * - 標題包含 `#` 開頭的標題與底線式標題，文字是標題顯示出來的文字。
 *
 * @param text Markdown 全文。
 */
internal class MarkdownDocument(private val text: String) {
    /** 解析後的文件，保留每個節點在原文中的位置。 */
    private val document: Node = Parser.builder().includeSourceSpans(IncludeSourceSpans.BLOCKS_AND_INLINES).build().parse(text)

    /** 原文的每一行，用來找出目標所在的行。 */
    private val lines: List<String> = text.lines()

    /**
     * 文件中的所有連結目標，依出現順序排列。
     *
     * @return 目標所在的行號（從 1 開始）與目標文字。
     */
    fun linkTargets(): List<Pair<Int, String>> = buildList {
        document.accept(
            object : AbstractVisitor() {
                override fun visit(link: Link) {
                    if (isInline(link.sourceSpans)) add(lineOf(link.sourceSpans, link.destination) to link.destination)
                    visitChildren(link)
                }

                override fun visit(image: Image) {
                    if (isInline(image.sourceSpans)) add(lineOf(image.sourceSpans, image.destination) to image.destination)
                    visitChildren(image)
                }

                override fun visit(definition: LinkReferenceDefinition) {
                    if (!definition.label.startsWith("^")) add(lineOf(definition.sourceSpans, definition.destination) to definition.destination)
                }

                override fun visit(htmlBlock: HtmlBlock) = addHtmlLinks(htmlBlock.literal, htmlBlock.sourceSpans)

                override fun visit(htmlInline: HtmlInline) = addHtmlLinks(htmlInline.literal, htmlInline.sourceSpans)

                /**
                 * 取出一段 HTML 的 `href` 與 `src`。
                 *
                 * @param html HTML 原文。
                 * @param spans 這段 HTML 在原文中的位置。
                 */
                private fun addHtmlLinks(html: String, spans: List<SourceSpan>) {
                    val firstLine = spans.firstOrNull()?.lineIndex ?: 0
                    HTML_LINK.findAll(html).forEach { match ->
                        val value = match.groups[1] ?: match.groups[2] ?: return@forEach
                        add(firstLine + html.substring(0, value.range.first).count { it == '\n' } + 1 to value.value.trim())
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

    /**
     * 找出目標所在的行：節點跨越多行時（例如參照定義的目標寫在下一行），取第一個含有目標文字的行。
     *
     * @param spans 節點在原文中的位置。
     * @param destination 目標文字。
     * @return 從 1 開始的行號。
     */
    private fun lineOf(spans: List<SourceSpan>, destination: String): Int {
        val span = spans.firstOrNull { span -> lines.getOrNull(span.lineIndex)?.contains(destination) == true } ?: spans.firstOrNull()
        return (span?.lineIndex ?: 0) + 1
    }

    private companion object {
        /** HTML 標籤以雙引號或單引號寫的 `href` 與 `src` 屬性。 */
        val HTML_LINK = Regex("""(?:href|src)\s*=\s*(?:"([^"]+)"|'([^']+)')""")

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
