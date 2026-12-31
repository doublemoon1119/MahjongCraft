package com.doublemoon1119.mahjongcraft.buildlogic.verification

import org.gradle.testkit.runner.BuildResult
import org.gradle.testkit.runner.GradleRunner
import org.gradle.testkit.runner.TaskOutcome
import java.io.File
import kotlin.io.path.createDirectories
import kotlin.io.path.createTempDirectory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** 以 TestKit 驗證 repository 驗證與 target 管理任務可在 configuration cache 下執行與重用。 */
class RepositoryTasksConfigurationCacheTest {
    /** 範例父模組與子模組同樣沿用 catalog 的 extension API 版本，不接受額外寫死的版本。 */
    @Test
    fun `example parent follows extension api catalog version`() = withFixture { root ->
        prepareBuild(root)
        root.resolve("settings.gradle.kts").appendText("include(\":example\")\n")
        val buildFile = root.resolve("example/build.gradle.kts")
        buildFile.writeText("version = libs.versions.extension.api.version.get()\n")

        runner(root, "verifyProjectVersionPolicy", "--configuration-cache").build()
        buildFile.writeText("version = \"0.0.0-dev\"\n")
        val failure = runner(root, "verifyProjectVersionPolicy", "--configuration-cache").buildAndFail()
        assertTrue(failure.output.contains(":example: expected 1.0.0, found 0.0.0-dev"), failure.output)
    }

    /** `check` 串接的驗證任務在第一次執行時存入 configuration cache，第二次直接重用且結果相同。 */
    @Test
    fun `verification tasks reuse configuration cache`() = withFixture { root ->
        prepareBuild(root)

        val first = runner(root, "check", "--configuration-cache").build()
        val second = runner(root, "check", "--configuration-cache").build()

        VERIFICATION_TASKS.forEach { task ->
            assertEquals(TaskOutcome.SUCCESS, first.task(task)?.outcome, task)
            assertEquals(TaskOutcome.SUCCESS, second.task(task)?.outcome, task)
        }
        assertStoredThenReused(first, second)
    }

    /** 從 configuration cache 重用時仍讀到最新的版本設定，版本不符照樣失敗。 */
    @Test
    fun `version policy still fails when versions mismatch`() = withFixture { root ->
        prepareBuild(root)
        root.resolve("mahjong-logic/build.gradle.kts").writeText("version = \"9.9.9\"\n")

        val result = runner(root, "verifyProjectVersionPolicy", "--configuration-cache").buildAndFail()

        assertTrue(result.output.contains(":mahjong-logic: expected 1.0.0, found 9.9.9"))
    }

    /**
     * 相容程式的標記依模組所屬的版本線判斷。
     *
     * - 還沒到指定版本時通過並列出來。提高版本後，從 configuration cache 重用時也會失敗，指出位置與要做的事。
     * - 測試原始碼的標記不檢查。參數讀不出來，或模組不屬於任何版本線時失敗。
     */
    @Test
    fun `pending removals fail once the version line reaches their version`() = withFixture { root ->
        prepareBuild(root)
        val marked = "@RemoveIn(\"1.1.0\", \"Reject old data.\")\nfun old() = Unit\n"
        fun source(path: String, text: String) = root.resolve(path).apply { parentFile.mkdirs() }.writeText(text)
        source("mahjong-logic/src/commonTest/kotlin/OldTest.kt", marked.replace("1.1.0", "0.1.0"))
        source("mahjong-logic/src/commonMain/kotlin/build/Old.kt", marked)
        source("mahjong-logic/build/src/commonMain/kotlin/Generated.kt", marked)
        val libs = root.resolve("gradle/libs.versions.toml")
        fun setVersion(name: String, version: String) = libs.writeText(libs.readText().replace(Regex("$name = \".*\""), "$name = \"$version\""))

        val pending = runner(root, "verifyPendingRemovals", "--configuration-cache").build()
        setVersion("ai-version", "1.1.0-SNAPSHOT")
        runner(root, "verifyPendingRemovals", "--configuration-cache").build()
        setVersion("logic-version", "1.1.0-SNAPSHOT")
        val due = runner(root, "verifyPendingRemovals", "--configuration-cache").buildAndFail()

        assertTrue("mahjong-logic/src/commonMain/kotlin/build/Old.kt:1: to be removed in 1.1.0: Reject old data." in pending.output, pending.output)
        assertTrue("mahjong-logic/src/commonMain/kotlin/build/Old.kt:1: due in 1.1.0, now 1.1.0-SNAPSHOT: Reject old data." in due.output, due.output)
        assertTrue("OldTest.kt" !in due.output && "Generated.kt" !in due.output, due.output)

        setVersion("logic-version", "1.0.0")
        source("mahjong-logic/src/commonMain/kotlin/build/Old.kt", "@RemoveIn(VERSION, \"Reject old data.\")\nfun old() = Unit\n")
        source("platform/minecraft/orphan/src/main/kotlin/Orphan.kt", marked)
        val unreadable = runner(root, "verifyPendingRemovals", "--configuration-cache").buildAndFail()
        assertTrue("Old.kt:1: write it as @RemoveIn(" in unreadable.output, unreadable.output)
        assertTrue("Orphan.kt:1: the module belongs to no version line" in unreadable.output, unreadable.output)
    }

    /** 範例平台模組使用所屬 target 的發布線版本，而不是被誤判成 extension API 版本。 */
    @Test
    fun `example platform modules follow their release train`() = withFixture { root ->
        prepareBuild(root)
        root.resolve("gradle/libs.versions.toml").writeText(
            root.resolve("gradle/libs.versions.toml").readText()
                .replace("minecraft-mod-version = \"1.0.0\"", "minecraft-mod-version = \"2.0.0\""),
        )
        addExamplePlatformModule(root)
        root.resolve("example/build.gradle.kts").writeText("version = libs.versions.extension.api.version.get()\n")
        root.resolve("settings.gradle.kts").appendText("include(\":example\")\n")

        val result = runner(root, "verifyProjectVersionPolicy", "--configuration-cache").build()

        assertEquals(TaskOutcome.SUCCESS, result.task(":verifyProjectVersionPolicy")?.outcome)
    }

    /**
     * 從 configuration cache 重用時仍讀到最新的發布線宣告與版本。
     *
     * - target 改宣告 catalog 沒有版本的發布線時失敗，指出缺少的版本名稱。
     * - 補上版本後通過；之後改了版本，模組寫死的舊版本照樣失敗。
     */
    @Test
    fun `version policy follows the declared release train`() = withFixture { root ->
        prepareBuild(root)
        addExamplePlatformModule(root)
        val targets = root.resolve("gradle/platform/minecraft/v1.20.1/targets.toml")
        val libs = root.resolve("gradle/libs.versions.toml")
        root.resolve("example/platform/minecraft/common/build.gradle.kts").writeText("version = \"2.0.0\"\n")
        targets.writeText(targets.readText().replace("release-train = \"minecraft-mod\"", "release-train = \"minecraft-proxy\""))

        val missing = runner(root, "verifyProjectVersionPolicy", "--configuration-cache").buildAndFail()
        libs.writeText(libs.readText().replace("[versions]\n", "[versions]\nminecraft-proxy-version = \"2.0.0\"\n"))
        val declared = runner(root, "verifyProjectVersionPolicy", "--configuration-cache").build()
        libs.writeText(libs.readText().replace("minecraft-proxy-version = \"2.0.0\"", "minecraft-proxy-version = \"3.0.0\""))
        val changed = runner(root, "verifyProjectVersionPolicy", "--configuration-cache").buildAndFail()

        assertTrue(missing.output.contains("release train minecraft-proxy has no minecraft-proxy-version in gradle/libs.versions.toml"), missing.output)
        assertEquals(TaskOutcome.SUCCESS, declared.task(":verifyProjectVersionPolicy")?.outcome)
        assertTrue(changed.output.contains(":example-minecraft_common: expected 3.0.0, found 2.0.0"), changed.output)
    }

    /**
     * 平台資料夾底下有建置檔、卻沒有列在任何 target 的模組沒有發布線，即使沒有載入也失敗。
     *
     * - 以資料夾比對：名稱對應到同一個 Gradle project 的另一個資料夾也算沒有列出。
     */
    @Test
    fun `version policy rejects platform modules that no target lists`() = withFixture { root ->
        prepareBuild(root)
        root.resolve("platform/catalog-only/build.gradle.kts").writeText("")
        root.resolve("platform/minecraft/orphan/build.gradle.kts").apply { parentFile.mkdirs() }.writeText("")
        root.resolve("platform/catalog_only/build.gradle.kts").apply { parentFile.mkdirs() }.writeText("")

        val result = runner(root, "verifyProjectVersionPolicy", "--configuration-cache").buildAndFail()

        assertTrue(result.output.contains("platform/minecraft/orphan has a build file but no target lists it"), result.output)
        assertTrue(result.output.contains("platform/catalog_only has a build file but no target lists it"), result.output)
        assertTrue(!result.output.contains("platform/catalog-only has a build file"), result.output)
    }

    /** 只列出規則平台模組的 target 沒有任何模組沿用發布線，它宣告的發布線仍必須有版本。 */
    @Test
    fun `version policy checks the release train of every target`() = withFixture { root ->
        prepareBuild(root)
        root.resolve("mahjong-rules/riichi/platform/test/common").toPath().createDirectories()
        val targets = root.resolve("gradle/platform/minecraft/v1.20.1/targets.toml")
        targets.appendText(
            """

            [[targets]]
            id = "rules-only"
            platform = "test"
            release-train = "rules-only"
            java-toolchain = 17
            java-release = 17
            runtime-environments = ["jvm"]
            modules = ["mahjong-rules/riichi/platform/test/common"]
            """.trimIndent() + "\n",
        )

        val result = runner(root, "verifyProjectVersionPolicy", "--configuration-cache").buildAndFail()

        assertTrue(result.output.contains("release train rules-only has no rules-only-version"), result.output)
    }

    /** 只改 target 宣告的發布線時，configuration cache 失效，模組改依新發布線的版本檢查。 */
    @Test
    fun `changing only the declared release train invalidates the cache`() = withFixture { root ->
        prepareBuild(root)
        addExamplePlatformModule(root)
        val targets = root.resolve("gradle/platform/minecraft/v1.20.1/targets.toml")
        val libs = root.resolve("gradle/libs.versions.toml")
        libs.writeText(libs.readText().replace("[versions]\n", "[versions]\nminecraft-proxy-version = \"3.0.0\"\n"))
        libs.writeText(libs.readText().replace("minecraft-mod-version = \"1.0.0\"", "minecraft-mod-version = \"2.0.0\""))

        val first = runner(root, "verifyProjectVersionPolicy", "--configuration-cache").build()
        val second = runner(root, "verifyProjectVersionPolicy", "--configuration-cache").build()
        targets.writeText(targets.readText().replace("release-train = \"minecraft-mod\"", "release-train = \"minecraft-proxy\""))
        val changed = runner(root, "verifyProjectVersionPolicy", "--configuration-cache").buildAndFail()

        assertStoredThenReused(first, second)
        assertTrue(changed.output.contains(":example-minecraft_common: expected 3.0.0, found 2.0.0"), changed.output)
    }

    /**
     * 加入列在測試 target 中的範例平台模組 `:example-minecraft_common`，並載入它。
     *
     * @param root 測試專案根目錄。
     */
    private fun addExamplePlatformModule(root: File) {
        root.resolve("example/platform/minecraft/common").toPath().createDirectories()
        root.resolve("example/platform/minecraft/common/build.gradle.kts").writeText("version = \"2.0.0\"\n")
        val targets = root.resolve("gradle/platform/minecraft/v1.20.1/targets.toml")
        targets.writeText(
            targets.readText().replace(
                "modules = [\"platform/catalog-only\"]",
                "modules = [\"platform/catalog-only\"]\nexample-modules = [\"example/platform/minecraft/common\"]",
            ),
        )
        root.resolve("settings.gradle.kts").appendText(
            """
            include(":example-minecraft_common")
            project(":example-minecraft_common").projectDir = file("example/platform/minecraft/common")
            """.trimIndent() + "\n",
        )
    }

    /** target 管理任務與 CI 目標矩陣可在 configuration cache 下執行與重用。 */
    @Test
    fun `target tasks reuse configuration cache`() = withFixture { root ->
        prepareBuild(root)

        val first = runner(root, "listPlatformTargets", "--configuration-cache").build()
        val second = runner(root, "listPlatformTargets", "--configuration-cache").build()
        runner(root, "switchTarget", "-PtoTarget=test-target", "--configuration-cache").build()
        val switched = root.resolve("local.dev.properties").readText()
        runner(root, "clearTarget", "--configuration-cache").build()
        val firstMatrix = runner(root, "writeCiTargetMatrix", "--configuration-cache").build()
        val secondMatrix = runner(root, "writeCiTargetMatrix", "--configuration-cache").build()

        assertTrue(first.output.contains("test-target"))
        assertStoredThenReused(first, second)
        assertTrue(switched.contains("mahjongcraftTarget=test-target"))
        assertTrue(!root.resolve("local.dev.properties").exists())
        assertStoredThenReused(firstMatrix, secondMatrix)
        assertTrue(root.resolve("build/ci/target-matrix.json").readText().contains("\"target\":\"test-target\""))
    }

    /**
     * 確認第一次建置儲存 configuration cache，第二次建置重用該快取。
     *
     * @param first 第一次執行的結果。
     * @param second 第二次執行的結果。
     */
    private fun assertStoredThenReused(
        first: BuildResult,
        second: BuildResult,
    ) {
        assertTrue(first.output.contains("Configuration cache entry stored"), first.output)
        assertTrue(second.output.contains("Configuration cache entry reused"), second.output)
    }

    /**
     * 建立 repository 驗證與 target 管理測試所需的最小專案。
     *
     * @param root 測試專案根目錄。
     */
    private fun prepareBuild(root: File) {
        listOf(
            "gradle",
            "mahjong-logic",
            "build-logic",
            "platform/minecraft",
            "example/platform/minecraft",
            "example",
            "platform/catalog-only",
            LANG_DIRECTORY,
        )
            .forEach { root.resolve(it).toPath().createDirectories() }
        root.resolve("gradle/platform/minecraft/v1.20.1/targets.toml").apply { parentFile.mkdirs() }.writeText(
            """
            schema-version = 1

            [[targets]]
            id = "test-target"
            platform = "test"
            release-train = "minecraft-mod"
            java-toolchain = 17
            java-release = 17
            runtime-environments = ["jvm"]
            modules = ["platform/catalog-only"]
            """.trimIndent() + "\n",
        )
        root.resolve("gradle/libs.versions.toml").writeText(
            """
            [versions]
            minecraft-mod-version = "1.0.0"
            logic-version = "1.0.0"
            flow-version = "1.0.0"
            format-version = "1.0.0"
            ai-version = "1.0.0"
            extension-api-version = "1.0.0"
            rules-version = "1.0.0"
            storage-version = "1.0.0"
            core-java-toolchain = "17"
            kotlin-api-version = "2.4"
            """.trimIndent() + "\n",
        )
        root.resolve("settings.gradle.kts").writeText(
            """
            rootProject.name = "fixture"
            include("mahjong-logic")
            """.trimIndent() + "\n",
        )
        root.resolve("build.gradle.kts").writeText(
            """
            plugins {
                id("mahjongcraft.repository-verification")
                id("mahjongcraft.minecraft-repository-verification")
                id("mahjongcraft.target-management")
            }
            version = "0.0.0-dev"
            """.trimIndent() + "\n",
        )
        root.resolve("mahjong-logic/build.gradle.kts").writeText("version = \"1.0.0\"\n")
        listOf(
            ".",
            "mahjong-logic",
            "build-logic",
            "platform",
            "platform/minecraft",
            "example/platform",
            "example/platform/minecraft",
            "example",
            "platform/catalog-only",
        )
            .forEach { root.resolve(it).resolve("README.md").writeText("# Test\n") }
        listOf("mahjong-logic", "mahjong-ai", "mahjong-flow", "mahjong-format", "mahjong-extension", "mahjong-rules", "mahjong-storage")
            .forEach { root.resolve(it).apply { mkdirs() }.resolve("CHANGELOG.md").writeText(CHANGELOG) }
        root.resolve("platform/minecraft/CHANGELOG.md").writeText(MINECRAFT_CHANGELOG)
        root.resolve(LANG_DIRECTORY).resolve("en_us.json").writeText("{\n  \"a.key\": \"A\",\n  \"b.key\": \"B\"\n}\n")
        root.resolve(KEY_SOURCE).apply { parentFile.mkdirs() }.writeText("object Keys { val A = \"a.key\"; val B = \"b.key\" }\n")
    }

    /**
     * 建立執行測試 fixture Gradle 任務的 runner。
     *
     * @param root 測試專案根目錄。
     * @param arguments 傳給 Gradle 的任務與選項。
     * @return 已設定專案目錄與 plugin classpath 的 runner。
     */
    private fun runner(
        root: File,
        vararg arguments: String,
    ): GradleRunner = GradleRunner.create()
        .withProjectDir(root)
        .withPluginClasspath()
        .withArguments(*arguments)
        .forwardOutput()

    /**
     * 建立並在測試完成後刪除暫存專案。
     *
     * @param block 使用暫存專案根目錄的測試動作。
     */
    private fun withFixture(block: (File) -> Unit) {
        createTempDirectory("mahjongcraft-configuration-cache-test").toFile().apply {
            try {
                block(this)
            } finally {
                deleteRecursively()
            }
        }
    }

    private companion object {
        /** 符合版本指南格式的更新說明。 */
        private const val CHANGELOG = "# Changelog\n\n## Unreleased\n\n### Breaking changes\n\n### Deprecated\n"

        /** Minecraft 模組的更新說明，英文之後接相同順序的繁體中文。 */
        private const val MINECRAFT_CHANGELOG = "$CHANGELOG\n### 不相容改動\n\n### 已棄用\n"

        /** fixture 中的 Minecraft 語系檔目錄。 */
        const val LANG_DIRECTORY = "platform/minecraft/common/src/jvmMain/resources/assets/mahjongcraft/lang"

        /** 引用 fixture 語系 key 的正式原始碼，讓語系 key 使用檢查通過。 */
        const val KEY_SOURCE = "platform/minecraft/common/src/commonMain/kotlin/Keys.kt"

        /** `check` 串接的所有驗證任務。 */
        val VERIFICATION_TASKS = listOf(
            ":verifyNoDocsTempReferences",
            ":verifyJsonFormatBoundary",
            ":verifyProjectVersionPolicy",
            ":verifyModuleDependencies",
            ":verifyModuleReadmes",
            ":verifyMarkdownLinks",
            ":verifyTutorialVersions",
            ":verifyChangelogs",
            ":verifyPendingRemovals",
            ":verifyMinecraftLangFileKeyOrder",
            ":verifyMinecraftLangKeysUsed",
        )
    }
}
