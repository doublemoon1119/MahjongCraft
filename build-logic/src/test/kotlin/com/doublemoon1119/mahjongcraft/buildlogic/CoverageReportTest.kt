package com.doublemoon1119.mahjongcraft.buildlogic

import org.gradle.api.GradleException
import org.gradle.testkit.runner.GradleRunner
import java.io.File
import kotlin.io.path.createTempDirectory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * 驗證測試覆蓋率量測的開關與根專案的合併。
 *
 * - 沒有開關時不套用 Kover，平常的建置不出現 Kover 的任務。
 * - 開啟時根專案合併各 Kotlin 模組，測試輔助模組除外。
 * - 合併報告不列入 debug 套件的類別與產生的資料庫程式。
 * - 量測的執行任務跑過的程式併入合併報告；沒有執行時報告照常產生。
 */
class CoverageReportTest {
    /** 沒有指定或指定為 false 時不量測，指定為 true 時量測每個模組，指定為 target 時只量測 target 的模組。 */
    @Test
    fun `switch selects the measured modules`() {
        assertEquals(CoverageScope.NONE, coverageScope(property = null))
        assertEquals(CoverageScope.NONE, coverageScope(property = "false"))
        assertEquals(CoverageScope.ALL, coverageScope(property = "true"))
        assertEquals(CoverageScope.TARGET, coverageScope(property = "target"))
    }

    /** 不接受其他值。 */
    @Test
    fun `switch rejects other values`() {
        assertFailsWith<GradleException> { coverageScope(property = "yes") }
    }

    /** 沒有開關時，模組與根專案都沒有 Kover 的任務。 */
    @Test
    fun `no kover tasks without the switch`() = withFixture { root ->
        val rootTasks = runner(root, "tasks", "--all").build().output

        assertFalse(rootTasks.contains("koverHtmlReport"), rootTasks)
        assertFalse(rootTasks.contains("app:koverHtmlReport"), rootTasks)
    }

    /** 開啟時根專案合併一般模組，測試輔助模組不套用 Kover，也不在合併之列。 */
    @Test
    fun `root merges every module except testing support`() = withFixture { root ->
        val merged = runner(root, "dependencies", "--configuration", "kover", "-P$COVERAGE_PROPERTY=true").build().output
        val tasks = runner(root, "tasks", "--all", "-P$COVERAGE_PROPERTY=true").build().output

        assertTrue(merged.contains("--- project app"), merged)
        assertFalse(merged.contains("support:testing"), merged)
        assertTrue(tasks.contains("app:koverHtmlReport"), tasks)
        assertFalse(tasks.contains("support:testing:koverHtmlReport"), tasks)
    }

    /** 只量測 target 的模組時，核心模組不套用 Kover，也不在合併之列。 */
    @Test
    fun `target scope leaves out modules outside the target`() = withFixture { root ->
        root.resolve("library").mkdirs()
        root.resolve("app/build.gradle.kts").copyTo(root.resolve("library/build.gradle.kts"))
        root.resolve("settings.gradle.kts").appendText(
            "include(\":library\")\ngradle.extensions.extraProperties[\"mahjongcraft.targetJavaRelease\"] = mapOf(\":app\" to 17)\n",
        )

        val target = runner(root, "dependencies", "--configuration", "kover", "-P$COVERAGE_PROPERTY=target").build().output
        val all = runner(root, "dependencies", "--configuration", "kover", "-P$COVERAGE_PROPERTY=true").build().output

        assertTrue(target.contains("--- project app"), target)
        assertFalse(target.contains("project library"), target)
        assertTrue(all.contains("project library"), all)
    }

    /** 合併報告列出發布的類別，不列出 debug 套件下的類別與產生的資料庫程式。 */
    @Test
    fun `merged report leaves out debug and generated classes`() = withFixture { root ->
        val sources = root.resolve("app/src/main/kotlin/com/doublemoon1119/mahjongcraft/app")
        sources.resolve("debug").mkdirs()
        sources.resolve("Released.kt").writeText("package com.doublemoon1119.mahjongcraft.app\n\nclass Released\n")
        sources.resolve("debug/DebugTool.kt").writeText("package com.doublemoon1119.mahjongcraft.app.debug\n\nclass DebugTool\n")
        sources.resolve("sqlite/db").mkdirs()
        sources.resolve("sqlite/Queries.kt").writeText("package com.doublemoon1119.mahjongcraft.app.sqlite\n\nclass Queries\n")
        sources.resolve("sqlite/db/Generated.kt").writeText("package com.doublemoon1119.mahjongcraft.app.sqlite.db\n\nclass Generated\n")

        runner(root, ":koverXmlReport", "-P$COVERAGE_PROPERTY=true").build()
        val report = root.resolve("build/reports/kover/report.xml").readText()

        assertTrue(report.contains("com/doublemoon1119/mahjongcraft/app/Released"), report)
        assertTrue(report.contains("com/doublemoon1119/mahjongcraft/app/sqlite/Queries"), report)
        assertFalse(report.contains("DebugTool"), report)
        assertFalse(report.contains("Generated"), report)
    }

    /**
     * 量測的執行任務跑過的發布程式併入合併報告，debug 程式不列入。同一份設定下沒有執行那個任務時，報告照常產生；之後只產生
     * 報告時，不算進先前執行留下的紀錄。每次都以 configuration cache 執行。
     */
    @Test
    fun `a measured run joins the merged report`() = withFixture { root ->
        val sources = root.resolve("app/src/main/kotlin/com/doublemoon1119/mahjongcraft/app")
        sources.resolve("debug").mkdirs()
        sources.resolve("Released.kt").writeText(
            "package com.doublemoon1119.mahjongcraft.app\n\nclass Released {\n    fun touch() = 1\n}\n",
        )
        sources.resolve("debug/DebugTool.kt").writeText("package com.doublemoon1119.mahjongcraft.app.debug\n\nclass DebugTool\n")
        sources.resolve("Main.kt").writeText(
            "package com.doublemoon1119.mahjongcraft.app\n\nfun main() {\n    Released().touch()\n    com.doublemoon1119.mahjongcraft.app.debug.DebugTool()\n}\n",
        )
        writeAppBuild(
            root = root,
            run = """
            tasks.register<JavaExec>("runApp") {
                classpath = sourceSets["main"].runtimeClasspath
                mainClass.set("com.doublemoon1119.mahjongcraft.app.MainKt")
            }
            """,
        )
        val report = root.resolve("build/reports/kover/report.xml")

        runner(root, ":koverXmlReport", "-P$COVERAGE_PROPERTY=true", "--configuration-cache").build()
        assertEquals(0, coveredLines(report.readText(), "com/doublemoon1119/mahjongcraft/app/Released"))

        runner(root, ":app:runApp", ":koverXmlReport", "-P$COVERAGE_PROPERTY=true", "--configuration-cache").build()
        val measured = report.readText()
        assertTrue(coveredLines(measured, "com/doublemoon1119/mahjongcraft/app/Released") > 0, measured)
        assertFalse(measured.contains("DebugTool"), measured)

        runner(root, ":koverXmlReport", "-P$COVERAGE_PROPERTY=true", "--configuration-cache").build()
        val reportOnly = report.readText()
        assertEquals(0, coveredLines(reportOnly, "com/doublemoon1119/mahjongcraft/app/Released"), reportOnly)
    }

    /** 沒有開關時，執行任務不帶量測 agent。 */
    @Test
    fun `runs carry no agent without the switch`() = withFixture { root ->
        writeAppBuild(
            root = root,
            run = """
            tasks.register<JavaExec>("runApp") {
                mainClass.set("Unused")
            }
            """,
            after = """
            tasks.register("printRunArguments") {
                val run = tasks.named<JavaExec>("runApp")
                doLast { println("run arguments: " + run.get().allJvmArgs.filter { it.startsWith("-javaagent") }) }
            }
            """,
        )

        val output = runner(root, ":app:printRunArguments").build().output

        assertTrue(output.contains("run arguments: []"), output)
    }

    /**
     * 改寫 `:app` 的建置檔：套用 Kotlin JVM convention、登記執行任務並量測它。
     *
     * @param root fixture 根目錄。
     * @param run 登記執行任務 `runApp` 的內容。
     * @param after 量測之後再加入的內容。
     */
    private fun writeAppBuild(root: File, run: String, after: String = "") {
        root.resolve("app/build.gradle.kts").writeText(
            text = listOf(
                "import com.doublemoon1119.mahjongcraft.buildlogic.measureRunCoverage",
                "",
                "plugins {",
                "    id(\"mahjongcraft.kotlin-jvm\")",
                "}",
                run.trimIndent(),
                "measureRunCoverage(\"runApp\")",
                after.trimIndent(),
            ).joinToString(separator = "\n", postfix = "\n"),
        )
    }

    /**
     * 讀出 Kover XML 報告中一個類別涵蓋到的行數。
     *
     * @param report XML 報告內容。
     * @param className 以斜線分隔的類別名稱。
     * @return 涵蓋到的行數。報告沒有這個類別時拋出。
     */
    private fun coveredLines(report: String, className: String): Int {
        val start = report.indexOf("<class name=\"$className\"")
        check(start >= 0) { "Class $className is not in the report" }
        val block = report.substring(start, report.indexOf("</class>", start))
        val counter = Regex("""<counter type="LINE" missed="\d+" covered="(\d+)"/>""").findAll(block).last()
        return counter.groupValues[1].toInt()
    }

    /** 開關的值不是 true 或 false 時建置失敗。 */
    @Test
    fun `invalid switch value fails the build`() = withFixture { root ->
        val result = runner(root, "tasks", "-P$COVERAGE_PROPERTY=yes").buildAndFail()

        assertTrue(result.output.contains("Invalid -P$COVERAGE_PROPERTY='yes'"), result.output)
    }

    /**
     * 建立一個一般模組 `:app` 與一個測試輔助模組 `:support:testing` 的 fixture，兩者都套用 Kotlin JVM convention。
     *
     * @param block 使用 fixture 根目錄的測試內容。
     */
    private fun withFixture(block: (File) -> Unit) {
        val root = createTempDirectory("mahjongcraft-coverage-test").toFile()
        try {
            root.resolve("gradle").mkdirs()
            root.resolve("gradle/libs.versions.toml").writeText(
                text = """
                [versions]
                core-java-toolchain = "17"
                core-java-release = "17"
                kotlin-api-version = "2.4"
                """.trimIndent() + "\n",
            )
            root.resolve("settings.gradle.kts").writeText(
                text = """
                dependencyResolutionManagement {
                    repositories {
                        mavenCentral()
                    }
                }

                rootProject.name = "coverage-fixture"
                include(":app")
                include(":support:testing")
                """.trimIndent() + "\n",
            )
            root.resolve("build.gradle.kts").writeText(
                text = """
                import com.doublemoon1119.mahjongcraft.buildlogic.registerCoverageAggregate

                plugins {
                    id("mahjongcraft.kotlin-jvm") apply false
                }

                registerCoverageAggregate()
                """.trimIndent() + "\n",
            )
            listOf("app", "support/testing").forEach { directory ->
                root.resolve(directory).mkdirs()
                root.resolve("$directory/build.gradle.kts").writeText(
                    text = """
                    plugins {
                        id("mahjongcraft.kotlin-jvm")
                    }
                    """.trimIndent() + "\n",
                )
            }
            block(root)
        } finally {
            root.deleteRecursively()
        }
    }

    /**
     * 建立使用 build-logic 外掛的 TestKit runner。
     *
     * @param root fixture 根目錄。
     * @param arguments Gradle 參數。
     * @return runner。
     */
    private fun runner(root: File, vararg arguments: String): GradleRunner = GradleRunner.create()
        .withProjectDir(root)
        .withPluginClasspath()
        // 在 Gradle 程序內編譯，不留下測試結束後仍在執行、開著暫存資料夾中記錄檔的 Kotlin 背景程序。
        .withArguments(*arguments, "--stacktrace", "-Pkotlin.compiler.execution.strategy=in-process")
        .forwardOutput()
}
