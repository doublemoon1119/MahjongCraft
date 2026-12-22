package com.doublemoon1119.mahjongcraft.buildlogic

import org.gradle.testkit.runner.GradleRunner
import org.gradle.testkit.runner.TaskOutcome
import java.io.File
import java.util.zip.ZipFile
import kotlin.io.path.createTempDirectory
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFalse

/** 驗證發布的函式庫附有文件 JAR，以及整理出的檔案可以交給簽名與上傳的步驟。 */
class PublishedLibraryPluginTest {
    /**
     * 每份發布各有一個文件 JAR，寫明完整名稱、說明與模組位置，並附授權條款。
     *
     * 整理出的檔案不含索引檔與不需要的校驗檔，清單列出每個檔案；上一次留下的檔案不會留著。
     */
    @Test
    fun `the bundle holds every publication with its documentation`() = withFixture(version = "1.0.0") { root ->
        val prepare = arrayOf("prepareLibraryBundle", "--configuration-cache")
        runner(root, *prepare).build()
        val bundle = root.resolve("build/library-bundle")
        val manifest = bundle.resolve("files.sha256").readText()
        val folder = "com/doublemoon1119/mahjongcraft"
        val names = listOf(
            "lib/1.0.0/lib-1.0.0" to listOf("-javadoc.jar", "-kotlin-tooling-metadata.json", "-sources.jar", ".jar", ".module", ".pom"),
            "lib-jvm/1.0.0/lib-jvm-1.0.0" to listOf("-javadoc.jar", "-sources.jar", ".jar", ".module", ".pom"),
        )
        val expected = names.flatMap { (name, endings) -> endings.flatMap { listOf(it, "$it.md5", "$it.sha1") }.map { "$folder/$name$it" } }.toSet()
        assertEquals(expected, filesIn(bundle.resolve("files")))
        assertEquals(expected, manifest.lines().filter { it.isNotEmpty() }.map { it.substringAfter("  ") }.toSet())

        val readme = ZipFile(bundle.resolve("files/$folder/lib-jvm/1.0.0/lib-jvm-1.0.0-javadoc.jar")).use { zip ->
            assertEquals("license text", zip.getInputStream(zip.getEntry("LICENSE")).readBytes().decodeToString())
            zip.getInputStream(zip.getEntry("README.md")).readBytes().decodeToString()
        }
        assertContains(readme, "# lib-jvm\n\nA library for the test.\n")
        assertContains(readme, "- Coordinates: `com.doublemoon1119.mahjongcraft:lib-jvm:1.0.0`\n")
        assertContains(readme, "/MahjongCraft/tree/main/modules/lib\n")

        bundle.resolve("files/stale.jar").writeText("stale")
        root.resolve("build/library-bundle-repository/stale.jar").writeText("stale")
        // Gradle 不理會輸出資料夾裡多出的檔案，因此另外改動一個上次寫出的檔案，讓任務必須重跑；重跑時不能留下多出的檔案。
        // 檔案監看可能還沒收到剛寫入的改動，這一次改為直接檢查檔案。
        bundle.resolve("files.sha256").writeText("changed")
        val rerun = runner(root, *prepare, "--no-watch-fs").build()
        assertContains(rerun.output, "Configuration cache entry reused")
        assertEquals(TaskOutcome.SUCCESS, rerun.task(":prepareLibraryBundle")?.outcome)
        assertEquals(manifest, bundle.resolve("files.sha256").readText())
        assertEquals(expected, filesIn(bundle.resolve("files")))
    }

    /** 開發中的版本不能發布，只有測試這個流程時才接受。 */
    @Test
    fun `a version in development is refused`() = withFixture(version = "1.0.0-SNAPSHOT") { root ->
        val result = runner(root, "prepareLibraryBundle").buildAndFail()
        assertContains(result.output, "Versions in development cannot be released: [lib-jvm:1.0.0-SNAPSHOT, lib:1.0.0-SNAPSHOT]")
        assertFalse(root.resolve("build/library-bundle/files").exists())

        runner(root, "prepareLibraryBundle", "-PmahjongcraftAllowSnapshotBundle=true").build()
    }

    /** 依賴開發中的版本的函式庫不能發布，即使自己的版本已經確定。 */
    @Test
    fun `a dependency in development is refused`() = withFixture(version = "1.0.0") { root ->
        root.resolve("modules/lib/build.gradle.kts").appendText("kotlin { sourceSets { commonMain { dependencies { api(project(\":other\")) } } } }\n")
        root.resolve("settings.gradle.kts").appendText("include(\":other\")\n")
        root.resolve("other").mkdirs()
        root.resolve("other/build.gradle.kts").writeText(
            """
            plugins { id("org.jetbrains.kotlin.multiplatform") }
            group = "com.doublemoon1119.mahjongcraft"
            version = "2.0.0-SNAPSHOT"
            kotlin { jvm() }
            """.trimIndent() + "\n",
        )

        val result = runner(root, "prepareLibraryBundle").buildAndFail()

        assertContains(result.output, "These files depend on a version in development: [com/doublemoon1119/mahjongcraft/lib-jvm/1.0.0/lib-jvm-1.0.0.module, ")
    }

    /** 有發布計畫時只準備計畫指派給選擇的 target 的內容；發布的內容與計畫不同，或沒有要準備的內容時失敗。計畫檔案改變後不沿用舊的設定。 */
    @Test
    fun `a release plan decides what the bundle holds`() = withFixture(version = "1.0.0") { root ->
        val group = "com.doublemoon1119.mahjongcraft"
        fun plan(vararg publications: Triple<String, String, String>): String {
            val entries = publications.joinToString { (name, module, producer) ->
                """{"coordinates":"$group:$name","module":"$module","producer":"$producer"}"""
            }
            root.resolve("plan.json").writeText(
                """{"schemaVersion":1,"releases":[{"id":"logic","version":"1.0.0","tag":"logic/v1.0.0","directory":"mahjong-logic","publications":[$entries],"distributions":[]}],"skipped":[]}""",
            )
            return "-PmahjongcraftReleasePlan=plan.json"
        }
        val lib = Triple("lib:1.0.0", ":lib", "core")
        val libJvm = Triple("lib-jvm:1.0.0", ":lib", "core")

        val prepared = runner(root, "prepareLibraryBundle", "--configuration-cache", plan(lib, libJvm, Triple("mod-api:1.0.0", ":mod", "platform"))).build()
        val missing = runner(root, "prepareLibraryBundle", "--configuration-cache", plan(lib, libJvm, Triple("gone:1.0.0", ":gone", "core"))).buildAndFail()
        val extra = runner(root, "prepareLibraryBundle", "--configuration-cache", plan(lib)).buildAndFail()
        val nothing = runner(root, "prepareLibraryBundle", "--configuration-cache", plan(Triple("mod-api:1.0.0", ":mod", "platform"))).buildAndFail()

        assertEquals(TaskOutcome.SUCCESS, prepared.task(":prepareLibraryBundle")?.outcome)
        assertContains(missing.output, "The published files do not match the release: not expected [], missing [$group:gone:1.0.0]")
        assertContains(extra.output, "The published files do not match the release: not expected [$group:lib-jvm:1.0.0], missing []")
        assertContains(nothing.output, "The selected targets produce nothing to publish")
    }

    /** 發布的檔案不能寫有專案在建置機器上的位置。 */
    @Test
    fun `a file that names the build folder is refused`() = withFixture(version = "1.0.0") { root ->
        val resource = root.resolve("modules/lib/src/jvmMain/resources/origin.txt")
        resource.parentFile.mkdirs()
        val location = root.canonicalFile

        listOf(location.invariantSeparatorsPath, location.path.replace("\\", "\\\\")).forEach { spelling ->
            resource.writeText("{\"origin\":\"$spelling\"}")

            val result = runner(root, "prepareLibraryBundle").buildAndFail()

            assertContains(result.output, "These files name the project's folder on this machine: [com/doublemoon1119/mahjongcraft/lib-jvm/1.0.0/lib-jvm-1.0.0.jar]")
        }
    }

    /**
     * 列出資料夾中的檔案。
     *
     * @param folder 資料夾。
     * @return 相對於 [folder] 的路徑。
     */
    private fun filesIn(folder: File): Set<String> = folder.walk().filter { it.isFile }.map { it.relativeTo(folder).invariantSeparatorsPath }.toSet()

    /**
     * 建立執行 fixture Gradle 任務的 TestKit runner。
     *
     * @param root fixture 根目錄。
     * @param arguments 要傳給 Gradle 的任務與選項。
     * @return 已設定 fixture 與 plugin classpath 的 runner。
     */
    private fun runner(root: File, vararg arguments: String): GradleRunner = GradleRunner.create()
        .withProjectDir(root)
        .withPluginClasspath()
        // 在 Gradle 程序內編譯，不留下測試結束後仍在執行、開著暫存資料夾中記錄檔的 Kotlin 背景程序。
        .withArguments(*arguments, "-Pkotlin.compiler.execution.strategy=in-process")
        .forwardOutput()

    /**
     * 建立發布一個函式庫的臨時 fixture，並在測試結束後清理。
     *
     * @param version 函式庫的版本。
     * @param block 使用 fixture 根目錄的測試動作。
     */
    private fun withFixture(version: String, block: (File) -> Unit) {
        val root = createTempDirectory("mahjongcraft-published-library-test").toFile()
        try {
            root.resolve("settings.gradle.kts").writeText(
                """
                pluginManagement { repositories { gradlePluginPortal() } }
                dependencyResolutionManagement { repositories { mavenCentral() } }
                rootProject.name = "fixture"
                include(":lib")
                project(":lib").projectDir = file("modules/lib")
                """.trimIndent() + "\n",
            )
            root.resolve("build.gradle.kts").writeText(
                """
                import com.doublemoon1119.mahjongcraft.buildlogic.publishing.registerLibraryBundle

                plugins { id("mahjongcraft.published-library") apply false }

                registerLibraryBundle()
                """.trimIndent() + "\n",
            )
            root.resolve("LICENSE").writeText("license text")
            val module = root.resolve("modules/lib")
            module.resolve("src/commonMain/kotlin").mkdirs()
            module.resolve("src/commonMain/kotlin/Lib.kt").writeText("package lib\n\nclass Lib\n")
            module.resolve("build.gradle.kts").writeText(
                """
                plugins {
                    id("org.jetbrains.kotlin.multiplatform")
                    id("mahjongcraft.published-library")
                }

                group = "com.doublemoon1119.mahjongcraft"
                version = "$version"
                description = "A library for the test."

                kotlin { jvm() }
                """.trimIndent() + "\n",
            )
            block(root)
        } finally {
            root.deleteRecursively()
        }
    }
}
