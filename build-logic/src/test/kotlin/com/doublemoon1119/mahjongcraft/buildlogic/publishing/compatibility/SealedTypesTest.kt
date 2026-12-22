package com.doublemoon1119.mahjongcraft.buildlogic.publishing.compatibility

import kotlin.test.Test
import kotlin.test.assertEquals

/** 從原始碼找出 sealed 型別。 */
class SealedTypesTest {
    /** 名稱包含外層型別，且不受修飾詞的順序、換行、建構子與函式內容影響。 */
    @Test
    fun `nested types keep their full names`() {
        val source = """
            package a.b

            sealed
            interface Result {
                data class Ok(val change: () -> Unit = { }) : Result {
                    sealed interface Detail
                }

                fun text(): String { return if (this is Ok) "{" else "${'$'}{Result::class to '}'}" }

                companion object {
                    sealed public class Hidden
                }
            }

            class Plain
            fun create() { }
            internal sealed class Other(val size: Int) { fun interface Named { fun name() } }
        """.trimIndent()

        assertEquals(
            setOf("a/b/Result", "a/b/Result${'$'}Ok${'$'}Detail", "a/b/Result${'$'}Companion${'$'}Hidden", "a/b/Other"),
            sealedTypes(source),
        )
    }

    /** 註解與字串中的文字不算宣告。 */
    @Test
    fun `comments and strings are ignored`() {
        assertEquals(emptySet(), sealedTypes("// sealed interface A\n/* sealed class B { */\nval text = \"sealed interface C\"\nclass Plain"))
    }
}
