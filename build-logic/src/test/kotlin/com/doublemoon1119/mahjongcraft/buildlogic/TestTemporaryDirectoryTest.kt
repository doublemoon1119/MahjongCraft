package com.doublemoon1119.mahjongcraft.buildlogic

import org.gradle.api.GradleException
import java.io.File
import java.nio.file.Files
import java.nio.file.LinkOption
import java.util.concurrent.CyclicBarrier
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.io.path.createTempDirectory
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class TestTemporaryDirectoryTest {
    private val parent: File = createTempDirectory("test-temporary-directory").toFile()
    private val build: File = parent.resolve("build")

    @AfterTest
    fun cleanUp() {
        deleteTree(parent.toPath())
    }

    @Test
    fun `reset creates the folder under build test-tmp`() {
        resetTestTemporaryDirectory(build, "test")

        assertTrue(build.resolve("test-tmp/test").isDirectory)
    }

    @Test
    fun `deletes nested folders and read-only files`() {
        resetTestTemporaryDirectory(build, "test")
        val file = build.resolve("test-tmp/test/repo/.git/objects/ab/cdef").apply {
            parentFile.mkdirs()
            writeText("object")
            setReadOnly()
        }

        deleteTestTemporaryDirectory(build, "test")

        assertFalse(file.exists())
        assertFalse(build.resolve("test-tmp/test").exists())
    }

    @Test
    fun `reset empties an existing folder`() {
        resetTestTemporaryDirectory(build, "test")
        val stale = build.resolve("test-tmp/test/stale.txt").apply { writeText("stale") }

        resetTestTemporaryDirectory(build, "test")

        assertFalse(stale.exists())
        assertTrue(build.resolve("test-tmp/test").isDirectory)
    }

    @Test
    fun `tasks of one module can prepare their folders at the same time`() {
        val names = List(4) { "test$it" }
        val threads = Executors.newFixedThreadPool(names.size)
        try {
            repeat(50) { round ->
                val roundBuild = parent.resolve("build-$round")
                val barrier = CyclicBarrier(names.size)
                val tasks = names.map { name ->
                    threads.submit {
                        barrier.await(10, TimeUnit.SECONDS)
                        resetTestTemporaryDirectory(roundBuild, name)
                    }
                }
                tasks.forEach { it.get(10, TimeUnit.SECONDS) }
                names.forEach { assertTrue(roundBuild.resolve("test-tmp/$it").isDirectory) }
            }
        } finally {
            threads.shutdownNow()
        }
    }

    @Test
    fun `deleting without a test-tmp folder creates nothing`() {
        deleteTestTemporaryDirectory(build, "test")

        assertFalse(build.exists())
    }

    @Test
    fun `a linked folder inside is removed without touching its target`() {
        val outside = parent.resolve("outside").apply { mkdirs() }
        val sentinel = outside.resolve("keep.txt").apply { writeText("keep") }
        resetTestTemporaryDirectory(build, "test")
        linkDirectory(link = build.resolve("test-tmp/test/link"), target = outside)

        deleteTestTemporaryDirectory(build, "test")

        assertFalse(build.resolve("test-tmp/test").exists())
        assertTrue(sentinel.exists())
    }

    @Test
    fun `a linked build folder is followed`() {
        val realBuild = parent.resolve("real-build").apply { mkdirs() }
        linkDirectory(link = build, target = realBuild)

        resetTestTemporaryDirectory(build, "test")
        assertTrue(realBuild.resolve("test-tmp/test").isDirectory)

        deleteTestTemporaryDirectory(build, "test")
        assertFalse(realBuild.resolve("test-tmp/test").exists())
    }

    @Test
    fun `a link whose target is gone is removed`() {
        val outside = parent.resolve("outside").apply { mkdirs() }
        resetTestTemporaryDirectory(build, "test")
        linkDirectory(link = build.resolve("test-tmp/test/link"), target = outside)
        outside.delete()

        deleteTestTemporaryDirectory(build, "test")

        assertFalse(build.resolve("test-tmp/test").exists())
    }

    @Test
    fun `a linked test-tmp outside the build folder leaves the outside unchanged`() {
        val outside = parent.resolve("outside").apply { mkdirs() }
        val sentinel = outside.resolve("test/keep.txt").apply {
            parentFile.mkdirs()
            writeText("keep")
        }
        val target = parent.resolve("target").apply { mkdirs() }
        linkDirectory(link = outside.resolve("other"), target = target)
        build.mkdirs()
        linkDirectory(link = build.resolve("test-tmp"), target = outside)

        assertFailsWith<GradleException> { deleteTestTemporaryDirectory(build, "test") }
        assertFailsWith<GradleException> { resetTestTemporaryDirectory(build, "test") }
        assertFailsWith<GradleException> { deleteTestTemporaryDirectory(build, "other") }
        assertFailsWith<GradleException> { resetTestTemporaryDirectory(build, "missing") }
        assertTrue(sentinel.exists())
        assertTrue(Files.exists(outside.resolve("other").toPath(), LinkOption.NOFOLLOW_LINKS))
        assertFalse(outside.resolve("missing").exists())
    }

    @Test
    fun `a linked test-tmp inside the build folder is refused`() {
        val classes = build.resolve("classes/kotlin").apply { mkdirs() }
        val sentinel = classes.resolve("test/Compiled.class").apply {
            parentFile.mkdirs()
            writeText("class")
        }
        linkDirectory(link = build.resolve("test-tmp"), target = classes)

        assertFailsWith<GradleException> { resetTestTemporaryDirectory(build, "test") }
        assertFailsWith<GradleException> { deleteTestTemporaryDirectory(build, "test") }
        assertTrue(sentinel.exists())
    }

    @Test
    fun `a test-tmp linked to the build folder's parent is refused`() {
        val sentinel = build.resolve("keep.txt").apply {
            parentFile.mkdirs()
            writeText("keep")
        }
        linkDirectory(link = build.resolve("test-tmp"), target = parent)

        assertFailsWith<GradleException> { deleteTestTemporaryDirectory(build, "build") }
        assertTrue(sentinel.exists())
    }

    /**
     * 建立指向 [target] 的資料夾連結：Windows 上建不需要特別權限的 junction，其他系統建符號連結。
     *
     * @param link 連結的位置。
     * @param target 指向的資料夾。
     */
    private fun linkDirectory(link: File, target: File) {
        if (System.getProperty("os.name").startsWith("Windows")) {
            val process = ProcessBuilder("cmd", "/c", "mklink", "/J", link.absolutePath, target.absolutePath).redirectErrorStream(true).start()
            val output = process.inputStream.bufferedReader().readText()
            check(process.waitFor() == 0) { "mklink failed: $output" }
        } else {
            Files.createSymbolicLink(link.toPath(), target.toPath())
        }
    }
}
