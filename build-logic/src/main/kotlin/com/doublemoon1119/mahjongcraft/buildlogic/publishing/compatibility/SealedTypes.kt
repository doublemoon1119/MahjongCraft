package com.doublemoon1119.mahjongcraft.buildlogic.publishing.compatibility

/** 不含宣告的文字：字串、字元與註解。 */
private val IGNORED: Regex =
    Regex("""\"{3}.*?\"{3}|"(?:[^"\\\n]|\\.)*"|'(?:[^'\\\n]|\\.)+'|/\*.*?\*/|//[^\n]*""", RegexOption.DOT_MATCHES_ALL)

/** Kotlin 檔案宣告的套件。 */
private val PACKAGE: Regex = Regex("""^\s*package\s+([\w.]+)""", RegexOption.MULTILINE)

/** 決定型別宣告位置的內容：括號、型別的宣告，以及結束前一個型別宣告的其他宣告。 */
private val TOKEN: Regex = Regex(
    """[(){}]|(?<![:\w])(sealed\s+(?:\w+\s+)*?)?(?:class|interface|object)\s+(\w+)|\bcompanion\s+object\b(?!\s+\w)|\b(?:fun|val|var|typealias|init|constructor)\b""",
)

/**
 * 從一個 Kotlin 檔案找出宣告的 sealed 型別。
 *
 * JVM 簽章檔看不出型別是否為 sealed，因此只有 JVM 簽章檔的模組由原始碼判斷。
 *
 * @param source 檔案內容。
 * @return JVM 名稱，例如 `com/example/Outer$Inner`。
 */
internal fun sealedTypes(source: String): Set<String> {
    val text = source.replace(IGNORED, " ")
    val prefix = PACKAGE.find(text)?.let { it.groupValues[1].replace('.', '/') + "/" }.orEmpty()
    val types = mutableSetOf<String>()
    val blocks = ArrayDeque<String?>()
    var declared: String? = null
    var parentheses = 0
    TOKEN.findAll(text).forEach { token ->
        val (sealed, name) = token.destructured
        when {
            token.value == "(" -> parentheses++
            token.value == ")" -> parentheses--
            token.value == "}" -> blocks.removeLastOrNull()
            // 主要建構子中的 lambda 不是型別的內容。
            token.value == "{" && parentheses > 0 -> blocks.addLast(null)
            token.value == "{" -> {
                blocks.addLast(declared)
                declared = null
            }
            parentheses > 0 -> Unit
            name.isNotEmpty() -> {
                declared = name
                if (sealed.isNotEmpty()) types += prefix + (blocks.filterNotNull() + name).joinToString("$")
            }
            else -> declared = "Companion".takeIf { token.value.startsWith("companion") }
        }
    }
    return types
}
