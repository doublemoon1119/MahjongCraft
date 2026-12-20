package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.loader

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/** 驗證 mod 中繼資料宣告的類別名稱讀取。 */
class ModPropertyClassesTest {
    /** 沒有宣告、單一類別與類別陣列都能讀出。 */
    @Test
    fun `reads a class name or a list of class names`() {
        assertEquals(emptyList(), ModPropertyClasses.classNames("example", PROPERTY, null))
        assertEquals(listOf("com.example.One"), ModPropertyClasses.classNames("example", PROPERTY, " com.example.One "))
        assertEquals(
            expected = listOf("com.example.One", "com.example.Two"),
            actual = ModPropertyClasses.classNames("example", PROPERTY, listOf("com.example.One", "com.example.Two")),
        )
    }

    /** 不是字串或字串陣列的值會被拒絕。 */
    @Test
    fun `rejects values that are not class names`() {
        assertFailsWith<IllegalStateException> { ModPropertyClasses.classNames("example", PROPERTY, 1) }
        assertFailsWith<IllegalStateException> { ModPropertyClasses.classNames("example", PROPERTY, listOf("com.example.One", 2)) }
    }

    /** 每個類別名稱一個宣告，載入時才建立實例；類別不存在或沒有實作要求的型別時，該宣告載入失敗。 */
    @Test
    fun `declarations load their own class when loaded`() {
        val declarations = ModPropertyClasses.declarations(
            modId = "example",
            property = PROPERTY,
            value = listOf(DeclaredRunnable::class.java.name, "com.example.Missing", String::class.java.name),
            type = Runnable::class.java,
        )

        assertEquals(listOf(DeclaredRunnable::class.java.name, "com.example.Missing", String::class.java.name), declarations.map { it.name })
        assertTrue(declarations[0].load() is DeclaredRunnable)
        assertFailsWith<IllegalStateException> { declarations[1].load() }
        assertFailsWith<IllegalStateException> { declarations[2].load() }
    }

    /** 格式錯誤只影響錯誤的部分：陣列中不是字串的項目自成一個載入失敗的宣告，同一陣列的其他類別照常載入。 */
    @Test
    fun `a malformed entry fails on its own`() {
        val listed = ModPropertyClasses.declarations("example", PROPERTY, listOf(2, DeclaredRunnable::class.java.name), Runnable::class.java)

        assertEquals(listOf("$PROPERTY[0]", DeclaredRunnable::class.java.name), listed.map { it.name })
        assertFailsWith<IllegalStateException> { listed[0].load() }
        assertTrue(listed[1].load() is DeclaredRunnable)

        val single = ModPropertyClasses.declarations("example", PROPERTY, 1, Runnable::class.java)
        assertEquals(listOf("example" to PROPERTY), single.map { it.modId to it.name })
        assertFailsWith<IllegalStateException> { single.single().load() }
    }

    /** 建構子丟出的失敗經反射包裝後丟出，原因仍是原本的失敗。 */
    @Test
    fun `a constructor failure keeps its original cause`() {
        val declaration = ModPropertyClasses.declarations("example", PROPERTY, FailingRunnable::class.java.name, Runnable::class.java).single()

        val thrown = assertFailsWith<Throwable> { declaration.load() }
        assertTrue(generateSequence(thrown) { it.cause }.any { it is OutOfMemoryError }, thrown.toString())
    }

    /** 宣告測試用的類別。 */
    class DeclaredRunnable : Runnable {
        override fun run() = Unit
    }

    /** 建構時丟出無法隔離錯誤的類別。 */
    class FailingRunnable : Runnable {
        init {
            throw OutOfMemoryError("constructor")
        }

        override fun run() = Unit
    }

    private companion object {
        /** 測試使用的屬性名稱。 */
        const val PROPERTY = "mahjongcraft:extension"
    }
}
