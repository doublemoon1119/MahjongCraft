package com.doublemoon1119.mahjongcraft.buildlogic.publishing

import org.gradle.testkit.runner.BuildResult
import org.gradle.testkit.runner.GradleRunner
import java.io.File
import kotlin.io.path.createTempDirectory
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertFalse

/** 以 TestKit 驗證發布計畫任務讀到每個模組實際的發布內容，並可重用 configuration cache。 */
class WriteReleasePlanTaskTest {
    /** 重用 configuration cache 時計畫相同；版本改變後寫出新的版本；失敗時不留下舊的計畫。 */
    @Test
    fun `writes the published modules and follows version changes`() {
        val root = createTempDirectory("mahjongcraft-release-plan-test").toFile()
        try {
            prepareBuild(root)
            val plan = root.resolve("build/release/plan.json")

            run(root).build()
            assertContains(plan.readText(), "\"coordinates\": \"com.example:logic:1.0.0\"")
            assertContains(plan.readText(), "\"tag\": \"logic/v1.0.0\"")
            plan.writeText("stale")
            val reused: BuildResult = run(root).build()
            assertContains(reused.output, "Configuration cache entry reused")
            assertContains(plan.readText(), "\"tag\": \"logic/v1.0.0\"")

            replaceVersion(root, "logic-version = \"1.0.0\"", "logic-version = \"1.1.0\"")
            run(root).build()
            assertContains(plan.readText(), "\"coordinates\": \"com.example:logic:1.1.0\"")

            replaceVersion(root, "minecraft-mod-version = \"1.0.0-SNAPSHOT\"", "minecraft-mod-version = \"1.0.0\"")
            val failure = run(root).buildAndFail()
            assertContains(failure.output, "select these too: test-target")
            assertFalse(plan.exists())
        } finally {
            root.deleteRecursively()
        }
    }

    /** 執行發布計畫任務。 */
    private fun run(root: File): GradleRunner = GradleRunner.create()
        .withProjectDir(root)
        .withPluginClasspath()
        .withArguments("writeReleasePlan", "-PmahjongcraftTarget=core", "--configuration-cache")
        .forwardOutput()

    /** 取代 version catalog 中的一個版本。 */
    private fun replaceVersion(root: File, old: String, new: String) {
        val catalog = root.resolve("gradle/libs.versions.toml")
        catalog.writeText(catalog.readText().replace(old, new))
    }

    /** 建立有一個發布的模組與一個平台 target 的專案。 */
    private fun prepareBuild(root: File) {
        root.resolve("platform/test").mkdirs()
        root.resolve("gradle/platform/test/v1").mkdirs()
        root.resolve("gradle/platform/test/v1/targets.toml").writeText(
            """
            schema-version = 1

            [[targets]]
            id = "test-target"
            platform = "test"
            release-train = "minecraft-mod"
            java-toolchain = 17
            java-release = 17
            runtime-environments = ["jvm"]
            modules = ["platform/test"]
            """.trimIndent() + "\n",
        )
        val lines = listOf("ai", "flow", "format", "extension-api", "rules", "storage").joinToString("\n") { "$it-version = \"1.0.0-SNAPSHOT\"" }
        root.resolve("gradle/libs.versions.toml").writeText(
            "[versions]\nlogic-version = \"1.0.0\"\nminecraft-mod-version = \"1.0.0-SNAPSHOT\"\n$lines\n",
        )
        root.resolve("settings.gradle").writeText(
            """
            plugins { id("mahjongcraft.platform-targets") }
            rootProject.name = "fixture"
            include(":mahjong-logic")
            """.trimIndent() + "\n",
        )
        root.resolve("build.gradle").writeText(
            """
            plugins { id("mahjongcraft.target-management") }
            com.doublemoon1119.mahjongcraft.buildlogic.publishing.WriteReleasePlanTaskKt.registerReleasePlan(project)
            """.trimIndent() + "\n",
        )
        root.resolve("mahjong-logic").mkdirs()
        root.resolve("mahjong-logic/build.gradle").writeText(
            """
            plugins { id("mahjongcraft.published-library") }
            version = libs.versions.logic.version.get()
            publishing.publications.create("test", MavenPublication) {
                groupId = "com.example"
                artifactId = "logic"
            }
            """.trimIndent() + "\n",
        )
    }
}
