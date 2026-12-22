package com.doublemoon1119.mahjongcraft.buildlogic.formatcontracts

import org.gradle.testkit.runner.GradleRunner
import org.gradle.testkit.runner.TaskOutcome
import java.io.File
import kotlin.io.path.createTempDirectory
import kotlin.test.Test
import kotlin.test.assertEquals

/** 以 TestKit 驗證 [FormatContractsPlugin] 登記的 `updateFormatContracts`。 */
class FormatContractsPluginTest {
    /** 測試任務的工作目錄還不存在時，例如測試結果取自快取，`updateFormatContracts` 仍能啟動測試程序。 */
    @Test
    fun `update runs when the borrowed working directory does not exist yet`() = withFixture { root ->
        root.resolve("settings.gradle.kts").writeText(
            text = """
            dependencyResolutionManagement {
                repositories {
                    mavenCentral()
                }
            }

            rootProject.name = "format-contracts-fixture"
            """.trimIndent() + "\n",
        )
        root.resolve("build.gradle.kts").writeText(
            text = """
            plugins {
                id("org.jetbrains.kotlin.jvm")
                id("mahjongcraft.format-contracts")
            }

            dependencies {
                testImplementation("junit:junit:4.13.2")
            }

            tasks.test {
                workingDir = layout.buildDirectory.dir("test-runs/test").get().asFile
            }
            """.trimIndent() + "\n",
        )
        val source = root.resolve("src/test/java/ExampleFormatSnapshotTest.java")
        source.parentFile.mkdirs()
        source.writeText(
            text = """
            public class ExampleFormatSnapshotTest {
                @org.junit.Test
                public void writes() {
                }
            }
            """.trimIndent() + "\n",
        )

        val result = GradleRunner.create()
            .withProjectDir(root)
            .withPluginClasspath()
            .withArguments(
                "updateFormatContracts",
                "--stacktrace",
                // 在 Gradle 程序內編譯，不留下測試結束後仍在執行、開著暫存資料夾中記錄檔的 Kotlin 背景程序。
                "-Pkotlin.compiler.execution.strategy=in-process",
            )
            .forwardOutput()
            .build()

        assertEquals(TaskOutcome.SUCCESS, result.task(":updateFormatContracts")?.outcome)
    }

    /**
     * 建立並清理一次性的 Gradle fixture。
     *
     * @param block 使用 fixture 的測試工作。
     */
    private fun withFixture(block: (File) -> Unit) {
        createTempDirectory("mahjongcraft-format-contracts-test").toFile().apply {
            try {
                block(this)
            } finally {
                deleteRecursively()
            }
        }
    }
}
