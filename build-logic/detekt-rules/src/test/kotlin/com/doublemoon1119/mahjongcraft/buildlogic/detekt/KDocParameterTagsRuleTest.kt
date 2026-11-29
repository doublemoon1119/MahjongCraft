package com.doublemoon1119.mahjongcraft.buildlogic.detekt

import dev.detekt.test.lint
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** 驗證 KDoc 參數標籤規則對名稱、種類、順序與缺漏的判定。 */
class KDocParameterTagsRuleTest {
    /** 依專案規範寫成的標籤都不回報，包含 private 建構子屬性、型別參數、沒寫說明的覆寫屬性與沒有參數標籤的 KDoc。 */
    @Test
    fun `accepts tags that follow the convention`() {
        val source = """
            /**
             * Description.
             *
             * @param T element type.
             * @property id identifier.
             * @param seed seed.
             * @property cache private cache.
             * @property size body property.
             */
            class Sample<T>(val id: String, seed: Int, private val cache: List<T>) {
                val size: Int = cache.size

                /**
                 * Function.
                 *
                 * @param first first.
                 * @param second second.
                 * @return sum.
                 */
                fun add(first: Int, second: Int): Int = first + second
            }

            /** No parameter tags at all. */
            fun undocumented(value: Int) = value

            /** Shared property. */
            interface Identified {
                /** Identifier. */
                val id: String
            }

            /**
             * Overriding properties keep the interface documentation.
             *
             * @property name name.
             */
            class Named(override val id: String, val name: String) : Identified

            /**
             * Many properties with code spans, links and wrapped text.
             *
             * @property first `FIRST` value.
             * @property second second value,
             *   wrapped onto a second line.
             * @property third [kotlin.time.Duration.ZERO] means no limit.
             * @property fourth fourth.
             * @property fifth fifth.
             */
            data class Many(val first: Int, val second: Int, val third: Int, val fourth: Int, val fifth: Int)

            /**
             * A constructor parameter and a body property with the same name.
             *
             * @param items source items.
             * @property items copied items.
             */
            class Copied(items: List<Int>) {
                val items: List<Int> = items.toList()
            }

            /**
             * A constructor property and a body extension property with the same name.
             *
             * @property count count.
             */
            class Counted(private val count: Int) {
                private val String.count: Int get() = length
            }
        """.trimIndent()

        assertEquals(emptyList(), KDocParameterTagsRule().lint(source).map { it.message })
    }

    /** 同一種標籤重複記錄同一個名稱時回報，即使名稱對得上參數。 */
    @Test
    fun `reports a tag that documents the same name twice`() {
        val source = """
            /**
             * Duplicated parameter.
             *
             * @param items source items.
             * @param items copied items.
             */
            class Copied(items: List<Int>) {
                val items: List<Int> = items.toList()
            }

            /**
             * Duplicated property.
             *
             * @property id identifier.
             * @property id identifier again.
             */
            class Identified(val id: String)
        """.trimIndent()

        val messages = KDocParameterTagsRule().lint(source).map { it.message }

        assertEquals(2, messages.size, messages.joinToString("\n"))
        assertTrue(messages.any { "'items' with @param more than once" in it })
        assertTrue(messages.any { "'id' with @property more than once" in it })
    }

    /** 名稱不存在、種類錯誤、順序錯誤（含覆寫屬性）與缺漏各回報一次。 */
    @Test
    fun `reports unknown names, wrong kinds, order and missing parameters`() {
        val source = """
            /**
             * Unknown name.
             *
             * @param value value.
             * @param removed no longer exists.
             */
            fun unknown(value: Int) = value

            /**
             * Wrong kind.
             *
             * @param id should be a property.
             * @property seed should be a param.
             */
            class WrongKind(private val id: String, seed: Int)

            /**
             * Wrong order.
             *
             * @param second second.
             * @param first first.
             */
            fun order(first: Int, second: Int) = first + second

            /**
             * Missing.
             *
             * @param first first.
             */
            fun missing(first: Int, second: Int) = first + second

            /**
             * Wrong order of an overriding property.
             *
             * @property name name.
             * @property id identifier.
             */
            class OverrideOrder(override val id: String, val name: String) : Identified

            /** Shared property. */
            interface Identified {
                /** Identifier. */
                val id: String
            }
        """.trimIndent()

        val messages = KDocParameterTagsRule().lint(source).map { it.message }

        assertEquals(6, messages.size, messages.joinToString("\n"))
        assertTrue(messages.any { "'removed'" in it })
        assertTrue(messages.any { "'id' with @property" in it })
        assertTrue(messages.any { "'seed' with @param" in it })
        assertTrue(messages.any { "order" in it && "first, second" in it })
        assertTrue(messages.any { "order" in it && "id, name" in it })
        assertTrue(messages.any { "not 'second'" in it })
    }
}
