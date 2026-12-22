package com.doublemoon1119.mahjongcraft.buildlogic.publishing.compatibility

import kotlin.test.Test
import kotlin.test.assertEquals

/** klib 簽章檔的比對。 */
class KlibApiTest {
    /** 新增成員、預設值與 sealed 介面必須實作的成員，都不影響既有的程式。 */
    @Test
    fun `compatible additions pass`() {
        val current = BASELINE.replace("final fun copy(kotlin/Int)", "open fun copy(kotlin/Int = ...)")
            .replace(
                "    abstract val id // a/Kind.id|{}id[0]\n",
                "    abstract val id // a/Kind.id|{}id[0]\n    abstract val name // a/Kind.name|{}name[0]\n        abstract fun <get-name>(): kotlin/String // a/Kind.name.<get-name>|<get-name>(){}[0]\n",
            ) + "final fun a/helper(): kotlin/Int // a/helper|helper(){}[0]\n"

        assertEquals(emptyList(), klibApiProblems(BASELINE, current))
    }

    /** 移除類別時不逐一列出它的成員；回傳型別、上層型別與能否覆寫的改變各自列出。 */
    @Test
    fun `removed and changed declarations are listed`() {
        val current = BASELINE.replace(Regex("final class a/Gone(.|\n)*?\n}\n"), "")
            .replace("final class a/Point : a/Base<kotlin/Int, a/Kind>, a/Kind {", "final class a/Point : a/Kind {")
            .replace("final fun move(kotlin/Int = ...): a/Point", "final fun move(kotlin/Int = ...): a/Point?")
            .replace("open fun reset()", "final fun reset()")

        assertEquals(
            listOf(
                "a/Point|null[0] no longer extends a/Base<kotlin/Int, a/Kind>",
                "a/Point.move|move(kotlin.Int){}[0] changed from 'fun move(kotlin/Int): a/Point' to 'fun move(kotlin/Int): a/Point?'",
                "a/Point.reset|reset(){}[0] changed from open to final",
                "removed a/Gone|null[0]",
            ),
            klibApiProblems(BASELINE, current),
        )
    }

    /** 可實作的介面新增必須實作的成員、enum 新增項目與 sealed 型別新增子型別都會列出。 */
    @Test
    fun `additions that break implementations or exhaustive matches are listed`() {
        val current = BASELINE.replace("    abstract fun size(): kotlin/Int // a/Sized.size|size(){}[0]\n", "    abstract fun depth(): kotlin/Int // a/Sized.depth|depth(){}[0]\n    abstract fun size(): kotlin/Int // a/Sized.size|size(){}[0]\n")
            .replace("    enum entry RED", "    enum entry BLUE // a/Color.BLUE|null[0]\n    enum entry RED") +
            "final object a/Third : a/Kind { // a/Third|null[0]\n}\n"

        assertEquals(
            listOf("added abstract a/Sized.depth|depth(){}[0]", "added enum entry a/Color.BLUE", "added a/Third to sealed a/Kind"),
            klibApiProblems(BASELINE, current),
        )
    }

    /** 可實作的型別新增上層型別、既有的型別成為 sealed 型別的子型別時列出；sealed 型別有可實作的子型別時，新增必須實作的成員也列出。 */
    @Test
    fun `requirements that reach implementations through parents are listed`() {
        val parent = BASELINE.replace("abstract interface a/Sized {", "abstract interface a/Sized : a/Named {")
        assertEquals(listOf("a/Sized|null[0] now also extends a/Named"), klibApiProblems(BASELINE, parent))

        val existing = "final class a/Later { // a/Later|null[0]\n}\n"
        val sealed = existing.replace("a/Later {", "a/Later : a/Kind {")
        assertEquals(listOf("added a/Later to sealed a/Kind"), klibApiProblems(BASELINE + existing, BASELINE + sealed))

        val baseline = BASELINE + "abstract interface a/OpenKind : a/Kind { // a/OpenKind|null[0]\n}\n"
        val member = baseline.replace("    abstract val id //", "    abstract fun depth(): kotlin/Int // a/Kind.depth|depth(){}[0]\n    abstract val id //")
        assertEquals(listOf("added abstract a/Kind.depth|depth(){}[0]"), klibApiProblems(baseline, member))
    }

    /** 唯讀屬性可以改成可寫；介面因此多出必須實作的 setter 時列出。預設值移到別的參數時，原本的參數算失去預設值。 */
    @Test
    fun `setters and moved default values are compared`() {
        val setter = "        abstract fun <set-count>(kotlin/Int) // a/Sized.count.<set-count>|<set-count>(kotlin.Int){}[0]\n"
        assertEquals(
            listOf("added abstract a/Sized.count.<set-count>|<set-count>(kotlin.Int){}[0]"),
            klibApiProblems(BASELINE, BASELINE.replace("    abstract val count // a/Sized.count|{}count[0]\n", "    abstract var count // a/Sized.count|{}count[0]\n$setter")),
        )
        assertEquals(
            listOf("a/Point.scale|scale(kotlin.Int;kotlin.Int){}[0] lost a default value"),
            klibApiProblems(BASELINE, BASELINE.replace("scale(kotlin/Int, kotlin/Int = ...)", "scale(kotlin/Int = ..., kotlin/Int)")),
        )
    }

    private companion object {
        /** 舊版本的簽章檔。 */
        val BASELINE = """
            // Klib ABI Dump
            abstract interface a/Sized { // a/Sized|null[0]
                abstract val count // a/Sized.count|{}count[0]
                    abstract fun <get-count>(): kotlin/Int // a/Sized.count.<get-count>|<get-count>(){}[0]
                abstract fun size(): kotlin/Int // a/Sized.size|size(){}[0]
            }

            sealed interface a/Kind { // a/Kind|null[0]
                abstract val id // a/Kind.id|{}id[0]
                    abstract fun <get-id>(): kotlin/String // a/Kind.id.<get-id>|<get-id>(){}[0]
            }

            final enum class a/Color : kotlin/Enum<a/Color> { // a/Color|null[0]
                enum entry RED // a/Color.RED|null[0]
            }

            final class a/Point : a/Base<kotlin/Int, a/Kind>, a/Kind { // a/Point|null[0]
                final fun copy(kotlin/Int): a/Point // a/Point.copy|copy(kotlin.Int){}[0]
                final fun move(kotlin/Int = ...): a/Point // a/Point.move|move(kotlin.Int){}[0]
                final fun scale(kotlin/Int, kotlin/Int = ...) // a/Point.scale|scale(kotlin.Int;kotlin.Int){}[0]
                open fun reset() // a/Point.reset|reset(){}[0]
            }

            final class a/Gone { // a/Gone|null[0]
                final fun run() // a/Gone.run|run(){}[0]
            }
        """.trimIndent() + "\n"
    }
}
