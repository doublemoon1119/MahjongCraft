package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.warmup

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.warmup.fixture.PreloadNested
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.warmup.fixture.PreloadReached
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.warmup.fixture.PreloadRoot
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ReachableClassPreloaderTest {
    /** 從起點一路找到的類別都載入，略過的與沒被參照的類別都不載入。 */
    @Test
    fun `loads every reachable class except excluded ones`() {
        val loader = RecordingClassLoader(javaClass.classLoader)
        val preloader = ReachableClassPreloader(
            classLoader = loader,
            packagePrefix = FIXTURE_PREFIX,
            excluded = { ReachableClassPreloader.hasPackageSegment(it, "mixin") },
        )

        val result = preloader.preload(listOf(loader.loadClass(PreloadRoot::class.java.name)))

        assertEquals(setOf(PreloadRoot::class, PreloadReached::class, PreloadNested::class).map { it.java.name }.toSet(), loader.defined)
        assertEquals(ReachableClassPreloader.Result(loaded = 3, failed = 0), result)
    }

    /** class 檔裡提到的類別包括方法回傳型別與欄位型別。 */
    @Test
    fun `class file references include member types`() {
        val bytes = checkNotNull(javaClass.classLoader.getResourceAsStream(internalName(PreloadRoot::class.java) + ".class")).use { it.readBytes() }

        val names = ClassFileReferences.referencedClassNames(bytes)

        assertTrue(internalName(PreloadReached::class.java) in names)
        assertFalse(internalName(PreloadNested::class.java) in names)
    }

    /** 不是 class 檔的內容被拒絕。 */
    @Test
    fun `non class files are rejected`() {
        assertFailsWith<IllegalArgumentException> { ClassFileReferences.referencedClassNames(byteArrayOf(1, 2, 3, 4)) }
    }

    /** 套件名稱只比對完整的一段，類別名稱本身不算。 */
    @Test
    fun `package segments match whole package names only`() {
        assertTrue(ReachableClassPreloader.hasPackageSegment("a/client/B", "client"))
        assertFalse(ReachableClassPreloader.hasPackageSegment("a/clientside/B", "client"))
        assertFalse(ReachableClassPreloader.hasPackageSegment("a/b/client", "client"))
    }

    /**
     * 自己定義測試套件內類別的類別載入器，記下實際定義了哪些類別。
     *
     * @param parent 提供 class 檔與其他類別的類別載入器。
     */
    private class RecordingClassLoader(parent: ClassLoader) : ClassLoader(parent) {
        /** 已定義的類別名稱。 */
        val defined = mutableSetOf<String>()

        override fun loadClass(name: String, resolve: Boolean): Class<*> = synchronized(getClassLoadingLock(name)) {
            if (!name.startsWith(FIXTURE_PREFIX.replace('/', '.'))) return super.loadClass(name, resolve)
            findLoadedClass(name) ?: run {
                val bytes = checkNotNull(parent.getResourceAsStream(name.replace('.', '/') + ".class")).use { it.readBytes() }
                defined += name
                defineClass(name, bytes, 0, bytes.size)
            }
        }
    }

    private companion object {
        /** 測試類別所在套件的前綴。 */
        const val FIXTURE_PREFIX = "com/doublemoon1119/mahjongcraft/platform/minecraft/mod/server/warmup/fixture/"

        /**
         * 類別的內部名稱。
         *
         * @param type 類別。
         * @return 內部名稱。
         */
        fun internalName(type: Class<*>): String = type.name.replace('.', '/')
    }
}
