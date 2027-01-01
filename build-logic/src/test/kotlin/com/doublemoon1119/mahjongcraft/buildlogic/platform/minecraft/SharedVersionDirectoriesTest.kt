package com.doublemoon1119.mahjongcraft.buildlogic.platform.minecraft

import java.io.File
import kotlin.io.path.createTempDirectory
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals

/** 驗證 Minecraft 版本資料夾中的模組會一起編譯哪些共用資料夾。 */
class SharedVersionDirectoriesTest {
    private val platform = createTempDirectory("shared-version-directories").toFile()

    @AfterTest
    fun cleanUp() {
        platform.deleteRecursively()
    }

    @Test
    fun `a folder that names versions is shared only by those versions`() {
        create("mod", "mod-v1.20.1-v1.21.1", "mod-v1.21.1-v26.1.2", "mod-debug", "v1.20.1/mod", "v1.21.1/mod", "v26.1.2/mod")

        assertEquals(listOf("mod", "mod-v1.20.1-v1.21.1"), shared("v1.20.1/mod"))
        assertEquals(listOf("mod", "mod-v1.20.1-v1.21.1", "mod-v1.21.1-v26.1.2"), shared("v1.21.1/mod"))
        assertEquals(listOf("mod", "mod-v1.21.1-v26.1.2"), shared("v26.1.2/mod"))
    }

    @Test
    fun `a module does not share the folders of another module`() {
        create("mod", "mod-debug", "mod-debug-v1.20.1-v1.21.1", "fabric-v1.20.1", "v1.20.1/mod", "v1.20.1/mod-debug", "v1.20.1/forge")

        assertEquals(listOf("mod"), shared("v1.20.1/mod"))
        assertEquals(listOf("mod-debug", "mod-debug-v1.20.1-v1.21.1"), shared("v1.20.1/mod-debug"))
        assertEquals(emptyList(), shared("v1.20.1/forge"))
    }

    @Test
    fun `a module outside a version folder shares nothing`() {
        create("mod", "mod-debug", "mod-v1.20.1-v1.21.1")

        assertEquals(emptyList(), shared("mod"))
    }

    private fun create(vararg paths: String) = paths.forEach { platform.resolve(it).mkdirs() }

    private fun shared(module: String): List<String> = sharedVersionDirectories(platform.resolve(module)).map(File::getName)
}
