package com.doublemoon1119.mahjongcraft.buildlogic.platform

import org.gradle.testkit.runner.GradleRunner
import org.gradle.testkit.runner.TaskOutcome
import java.io.File
import kotlin.io.path.createDirectories
import kotlin.io.path.createTempDirectory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** 以 Gradle TestKit 驗證 Settings plugin 的實際選擇行為。 */
class PlatformTargetsSettingsPluginTest {
    /** 完全未指定 target 時必須使用內建 core。 */
    @Test
    fun `defaults to core target`() = withFixture { root ->
        prepareBuild(root)

        val result = runner(root).withArguments("selectedTarget").build()

        assertEquals(TaskOutcome.SUCCESS, result.task(":selectedTarget")?.outcome)
        assertTrue(result.output.contains("selected=core"))
    }

    /** CLI core target 必須覆寫 local Minecraft target。 */
    @Test
    fun `explicit core overrides local target`() = withFixture { root ->
        prepareBuild(root)
        root.resolve("local.dev.properties").writeText("mahjongcraftTarget=minecraft-test\n")

        val result = runner(root).withArguments("selectedTarget", "-PmahjongcraftTarget=core").build()

        assertTrue(result.output.contains("selected=core"))
        assertTrue(result.output.contains("Target: core"))
    }

    /** 未知 target 必須列出合法選項並使 Settings 階段失敗。 */
    @Test
    fun `rejects unknown target`() = withFixture { root ->
        prepareBuild(root)

        val result = runner(root).withArguments("help", "-PmahjongcraftTarget=unknown").buildAndFail()

        assertTrue(result.output.contains("Unknown MahjongCraft target 'unknown'"))
        assertTrue(result.output.contains("core, minecraft-test"))
    }

    /** 明確啟用範例時，Settings 應載入範例 project 並使用穩定 project path。 */
    @Test
    fun `loads examples only when explicitly enabled`() = withFixture { root ->
        prepareBuild(root)

        val result = runner(root).withArguments(
            "projects",
            "-PmahjongcraftTarget=minecraft-test",
            "-PmahjongcraftExample=true",
        ).build()

        assertTrue(result.output.contains(":example:example-mahjong-extension"), result.output)
        assertTrue(result.output.contains(":example-minecraft_common"), result.output)
        assertTrue(result.output.contains(":example-minecraft_v1.20.1_fabric"), result.output)
    }

    /** 未指定或明確關閉範例時，不應載入範例 project。 */
    @Test
    fun `does not load examples when disabled`() = withFixture { root ->
        prepareBuild(root)

        listOf(emptyList(), listOf("-PmahjongcraftExample=false")).forEach { flag ->
            val result = runner(root).withArguments(listOf("projects", "-PmahjongcraftTarget=minecraft-test") + flag).build()
            assertTrue(!result.output.contains(":example:example-mahjong-extension"), result.output)
            assertTrue(!result.output.contains(":example-minecraft_common"), result.output)
            assertTrue(!result.output.contains(":example-minecraft_v1.20.1_fabric"), result.output)
        }
    }

    /** 沒有宣告範例的正式 target 不能悄悄忽略啟用要求。 */
    @Test
    fun `rejects enabled examples when target has none`() = withFixture { root ->
        prepareBuild(root)
        val catalog = root.resolve("gradle/platform/minecraft/v1.20.1/targets.toml")
        catalog.writeText(catalog.readText().replace(Regex("example-modules = \\[.*?]", RegexOption.DOT_MATCHES_ALL), ""))

        val result = runner(root).withArguments(
            "projects",
            "-PmahjongcraftTarget=minecraft-test",
            "-PmahjongcraftExample=true",
        ).buildAndFail()
        assertTrue(result.output.contains("does not declare any example modules"), result.output)
    }

    /** 範例開關只接受字面值 true 或 false。 */
    @Test
    fun `rejects invalid examples property`() = withFixture { root ->
        prepareBuild(root)

        listOf("", "TRUE", "1", " true ").forEach { value ->
            val result = runner(root).withArguments("help", "-PmahjongcraftExample=$value").buildAndFail()
            assertTrue(result.output.contains("expected true or false"), result.output)
        }
    }

    /** core target 沒有範例模組時，明確啟用範例應失敗。 */
    @Test
    fun `rejects examples with core target`() = withFixture { root ->
        prepareBuild(root)

        val result = runner(root).withArguments("help", "-PmahjongcraftExample=true").buildAndFail()

        assertTrue(result.output.contains("require a platform target"), result.output)
    }

    /** target 清單的 JSON 也應列出範例模組。 */
    @Test
    fun `lists example modules in json`() = withFixture { root ->
        prepareBuild(root)

        val result = runner(root).withArguments("listPlatformTargets", "--format=json").build()

        assertTrue(result.output.contains("\"exampleModules\""), result.output)
        assertTrue(result.output.contains("example/mahjong-extension"), result.output)
    }

    /** 範例開關在 configuration cache 重用時仍維持相同的 project mapping。 */
    @Test
    fun `reuses configuration cache with examples enabled`() = withFixture { root ->
        prepareBuild(root)
        val arguments = arrayOf(
            "projects",
            "--configuration-cache",
            "-PmahjongcraftTarget=minecraft-test",
            "-PmahjongcraftExample=true",
        )

        val first = runner(root).withArguments(*arguments).build()
        val second = runner(root).withArguments(*arguments).build()

        assertTrue(first.output.contains(":example-minecraft_common"), first.output)
        assertTrue(second.output.contains(":example-minecraft_common"), second.output)
        assertTrue(second.output.contains("Configuration cache entry reused"), second.output)
    }

    /** 正式與範例的同名 Minecraft module 必須映射到不同的 Gradle project path。 */
    @Test
    fun `keeps formal and example minecraft project names distinct`() = withFixture { root ->
        prepareBuild(root)
        root.toPath().resolve("platform/minecraft/common").createDirectories()
        root.resolve("platform/minecraft/common/build.gradle.kts").writeText("")
        root.resolve("gradle/platform/minecraft/v1.20.1/targets.toml").apply { parentFile.mkdirs() }.writeText(
            root.resolve("gradle/platform/minecraft/v1.20.1/targets.toml").readText()
                .replace("modules = [\"platform/test\"]", "modules = [\"platform/test\", \"platform/minecraft/common\"]"),
        )

        val result = runner(root).withArguments(
            "projects",
            "-PmahjongcraftTarget=minecraft-test",
            "-PmahjongcraftExample=true",
        ).build()

        assertTrue(result.output.contains(":minecraft_common"), result.output)
        assertTrue(result.output.contains(":example-minecraft_common"), result.output)
    }

    /** 以逗號分隔的多個 target 載入模組的聯集，共用的模組只載入一次，各模組取得自己 target 的設定。 */
    @Test
    fun `loads the union of several targets`() = withFixture { root ->
        prepareBuild(root)
        addSecondTarget(root, javaToolchain = 17)

        val result = runner(root).withArguments(
            "selectedTarget",
            "projects",
            "-PmahjongcraftTarget=minecraft-test, minecraft-test-forge",
            "-PmahjongcraftExample=true",
        ).build()

        assertTrue(result.output.contains("selected=minecraft-test,minecraft-test-forge"), result.output)
        assertTrue(result.output.contains("Target: minecraft-test, minecraft-test-forge"), result.output)
        assertTrue(result.output.contains(":test"), result.output)
        assertTrue(result.output.contains(":test-forge"), result.output)
        assertTrue(result.output.contains(":shared"), result.output)
        assertTrue(result.output.contains(":example-minecraft_v1.20.1_fabric"), result.output)
        assertTrue(result.output.contains(":example-minecraft_v1.20.1_forge"), result.output)
        assertTrue(result.output.contains("environments=[jvm, wasmJs]"), result.output)
        val toolchains = result.output.lines().single { it.startsWith("toolchains=") }
        listOf(":example:example-mahjong-extension", ":shared", ":test", ":test-forge").forEach { project ->
            assertTrue(toolchains.contains("$project=17"), toolchains)
        }
        // 共用模組在兩個 target 中執行環境提供的函式庫不同，沒有單一答案。
        assertTrue(result.output.contains(":shared=null"), result.output)
        assertTrue(result.output.contains(":test={kotlin=2.0.0}"), result.output)
        assertTrue(result.output.contains(":test-forge={kotlin=2.1.0}"), result.output)
        // 只屬於一個 target 的模組取得該 target 依 ID 排序的位置，共用模組沒有位置。
        val indexes = result.output.lines().single { it.startsWith("indexes=") }
        listOf(":test=0", ":test-forge=1", ":shared=null", ":example:example-mahjong-extension=null").forEach { entry ->
            assertTrue(indexes.contains(entry), indexes)
        }
    }

    /** target 的位置依整份 catalog 決定，只選後面的 target 時位置不變。 */
    @Test
    fun `keeps target indexes independent of the selection`() = withFixture { root ->
        prepareBuild(root)
        addSecondTarget(root, javaToolchain = 17)

        val result = runner(root).withArguments("selectedTarget", "-PmahjongcraftTarget=minecraft-test-forge").build()

        val indexes = result.output.lines().single { it.startsWith("indexes=") }
        assertTrue(indexes.contains(":test-forge=1"), indexes)
    }

    /** 清單中的重複、空白項目與和其他 target 並列的 core 都使 Settings 階段失敗。 */
    @Test
    fun `rejects malformed target lists`() = withFixture { root ->
        prepareBuild(root)
        addSecondTarget(root, javaToolchain = 17)

        mapOf(
            "minecraft-test,minecraft-test" to "repeats",
            "minecraft-test,,minecraft-test-forge" to "separate target IDs with single commas",
            "core,minecraft-test" to "cannot be combined",
            "minecraft-test,unknown" to "Unknown MahjongCraft target 'unknown'",
        ).forEach { (selection, message) ->
            val result = runner(root).withArguments("help", "-PmahjongcraftTarget=$selection").buildAndFail()
            assertTrue(result.output.contains(message), result.output)
        }
    }

    /** 共用模組所屬的 target 使用不同的 Java 版本時，以最新的 toolchain 編譯成最舊的 release。各 target 自己的模組不受影響。 */
    @Test
    fun `compiles shared modules for every selected java version`() = withFixture { root ->
        prepareBuild(root)
        addSecondTarget(root, javaToolchain = 21, javaRelease = 21)

        val result = runner(root).withArguments("selectedTarget", "-PmahjongcraftTarget=minecraft-test,minecraft-test-forge").build()

        val toolchains = result.output.lines().single { it.startsWith("toolchains=") }
        val releases = result.output.lines().single { it.startsWith("releases=") }
        listOf(":shared=21", ":test=17", ":test-forge=21").forEach { assertTrue(toolchains.contains(it), toolchains) }
        listOf(":shared=17", ":test=17", ":test-forge=21").forEach { assertTrue(releases.contains(it), releases) }
    }

    /** 選擇的 target 都沒有範例模組時，啟用範例仍然失敗。 */
    @Test
    fun `rejects enabled examples when no selected target has any`() = withFixture { root ->
        prepareBuild(root)
        addSecondTarget(root, javaToolchain = 17)
        val catalog = root.resolve("gradle/platform/minecraft/v1.20.1/targets.toml")
        catalog.writeText(catalog.readText().replace(Regex("example-modules = \\[.*?]", RegexOption.DOT_MATCHES_ALL), ""))

        val result = runner(root).withArguments(
            "help",
            "-PmahjongcraftTarget=minecraft-test,minecraft-test-forge",
            "-PmahjongcraftExample=true",
        ).buildAndFail()

        assertTrue(result.output.contains("does not declare any example modules"), result.output)
    }

    /** 平台模組的發布線依整份 catalog 決定：只建置核心、選一個或兩個 target、調換順序或啟用範例，結果都相同。 */
    @Test
    fun `release trains do not depend on the selection`() = withFixture { root ->
        prepareBuild(root)
        addSecondTarget(root, javaToolchain = 17)
        val expected = "trains={:example-minecraft_common=minecraft-mod, :example-minecraft_v1.20.1_fabric=minecraft-mod, " +
            ":example-minecraft_v1.20.1_forge=minecraft-mod, :shared=minecraft-mod, :test=minecraft-mod, :test-forge=minecraft-mod}"

        listOf(
            listOf("-PmahjongcraftTarget=core"),
            listOf("-PmahjongcraftTarget=minecraft-test"),
            listOf("-PmahjongcraftTarget=minecraft-test-forge,minecraft-test"),
            listOf("-PmahjongcraftTarget=minecraft-test,minecraft-test-forge", "-PmahjongcraftExample=true"),
        ).forEach { arguments ->
            val result = runner(root).withArguments(listOf("selectedTarget") + arguments).build()
            assertEquals(expected, result.output.lines().single { it.startsWith("trains=") }, arguments.toString())
        }
    }

    /** 平台模組依發布線取得 version catalog 中的版本；第二條發布線的模組使用自己的版本。 */
    @Test
    fun `platform modules take the version of their release train`() = withFixture { root ->
        prepareBuild(root)
        addSecondTarget(root, javaToolchain = 17)
        val catalog = root.resolve("gradle/platform/minecraft/v1.20.1/targets.toml")
        catalog.writeText(
            catalog.readText()
                .replace("modules = [\"platform/test\", \"platform/shared\"]", "modules = [\"platform/test\"]")
                .replace("modules = [\"platform/test-forge\", \"platform/shared\"]", "modules = [\"platform/test-forge\"]")
                // 第二個產品不共用範例模組，否則發布線衝突。
                .replace("    \"example/platform/minecraft/common\",\n    \"example/platform/minecraft/v1.20.1/forge\",", "    \"example/platform/minecraft/v1.20.1/forge\",")
                .replace(Regex("(id = \"minecraft-test-forge\"\\s+platform = \"minecraft\"\\s+)release-train = \"minecraft-mod\""), "$1release-train = \"minecraft-proxy\""),
        )
        root.resolve("gradle/libs.versions.toml").writeText(
            """
            [versions]
            minecraft-mod-version = "1.2.0"
            minecraft-proxy-version = "0.3.0"
            kotlin-api-version = "2.4"
            """.trimIndent() + "\n",
        )
        listOf("platform/test", "platform/test-forge").forEach { module ->
            root.resolve("$module/build.gradle.kts").writeText(
                """
                plugins { id("mahjongcraft.base") }
                tasks.register("printVersion") { val v = version.toString(); doLast { println("version " + path + "=" + v) } }
                """.trimIndent() + "\n",
            )
        }

        val result = runner(root).withArguments("printVersion", "-PmahjongcraftTarget=minecraft-test,minecraft-test-forge").build()

        assertTrue(result.output.contains("version :test:printVersion=1.2.0"), result.output)
        assertTrue(result.output.contains("version :test-forge:printVersion=0.3.0"), result.output)
        root.resolve("gradle/libs.versions.toml").writeText(
            root.resolve("gradle/libs.versions.toml").readText().replace("minecraft-proxy-version = \"0.3.0\"\n", ""),
        )
        val failure = runner(root).withArguments("printVersion", "-PmahjongcraftTarget=minecraft-test-forge").buildAndFail()
        assertTrue(failure.output.contains(":test-forge ships in release train minecraft-proxy, but gradle/libs.versions.toml has no minecraft-proxy-version"), failure.output)
    }

    /** 沒有選到的 target 中，同一個平台模組屬於兩條發布線，只建置核心時也失敗。 */
    @Test
    fun `core build rejects a module shared by two release trains`() = withFixture { root ->
        prepareBuild(root)
        addSecondTarget(root, javaToolchain = 17)
        val catalog = root.resolve("gradle/platform/minecraft/v1.20.1/targets.toml")
        catalog.writeText(
            catalog.readText().replace(
                Regex("(id = \"minecraft-test-forge\"\\s+platform = \"minecraft\"\\s+)release-train = \"minecraft-mod\""),
                "$1release-train = \"minecraft-proxy\"",
            ),
        )

        val result = runner(root).withArguments("help", "-PmahjongcraftTarget=core").buildAndFail()

        assertTrue(result.output.contains("Platform module platform/shared belongs to several release trains"), result.output)
    }

    /**
     * 在 catalog 加入第二個 target，與原本的 target 共用 `platform/shared` 模組。
     *
     * @param root 測試專案根目錄。
     * @param javaToolchain 第二個 target 的 Java toolchain。
     * @param javaRelease 第二個 target 的 Java release。
     */
    private fun addSecondTarget(root: File, javaToolchain: Int, javaRelease: Int = 17) {
        root.toPath().resolve("platform/test-forge").createDirectories()
        root.toPath().resolve("platform/shared").createDirectories()
        root.toPath().resolve("example/platform/minecraft/v1.20.1/forge").createDirectories()
        root.resolve("platform/test-forge/build.gradle.kts").writeText("")
        root.resolve("platform/shared/build.gradle.kts").writeText("")
        root.resolve("example/platform/minecraft/v1.20.1/forge/build.gradle.kts").writeText("")
        val catalog = root.resolve("gradle/platform/minecraft/v1.20.1/targets.toml")
        catalog.writeText(
            catalog.readText()
                .replace("modules = [\"platform/test\"]", "modules = [\"platform/test\", \"platform/shared\"]")
                .replace(
                    "loader = \"fabric\"\n",
                    "loader = \"fabric\"\n\n[targets.provided-versions]\nkotlin = \"2.0.0\"\n",
                ) +
                """

                [[targets]]
                id = "minecraft-test-forge"
                platform = "minecraft"
                release-train = "minecraft-mod"
                java-toolchain = $javaToolchain
                java-release = $javaRelease
                runtime-environments = ["wasmJs"]
                modules = ["platform/test-forge", "platform/shared"]
                example-modules = [
                    "example/mahjong-extension",
                    "example/platform/minecraft/common",
                    "example/platform/minecraft/v1.20.1/forge",
                ]

                [targets.attributes]
                minecraft-version = "v1.20.1"
                loader = "forge"

                [targets.provided-versions]
                kotlin = "2.1.0"
                """.trimIndent() + "\n",
        )
    }

    /** 平台 target 只驗證 root 與自己的模組，啟用範例時包括範例；核心模組不驗證。 */
    @Test
    fun `verifies only the modules of a platform target`() = withFixture { root ->
        prepareBuild(root)
        addVerifiedModules(root)

        val target = verifiedTasks(root, "-PmahjongcraftTarget=minecraft-test")
        val withExamples = verifiedTasks(root, "-PmahjongcraftTarget=minecraft-test", "-PmahjongcraftExample=true")

        assertEquals(setOf(":build", ":test:build", ":test:detektAll"), target)
        assertEquals(target + setOf(":example:example-mahjong-extension:build", ":example:example-mahjong-extension:detektAll"), withExamples)
    }

    /** core 驗證每個模組，也包括 root 自己的 detekt。 */
    @Test
    fun `verifies every module of the core target`() = withFixture { root ->
        prepareBuild(root)
        addVerifiedModules(root)

        val verified = verifiedTasks(root, "-PmahjongcraftTarget=core")

        assertEquals(setOf(":build", ":detektAll", ":library:build", ":library:detektAll"), verified)
    }

    /**
     * 加入一個核心模組 `:library`，並讓 root、核心模組、平台模組與一個範例模組都有 `build` 與 `detektAll`。
     *
     * @param root 測試專案根目錄。
     */
    private fun addVerifiedModules(root: File) {
        val tasks = "tasks.register(\"build\")\ntasks.register(\"detektAll\")\n"
        root.resolve("settings.gradle.kts").appendText("include(\":library\")\n")
        root.resolve("build.gradle.kts").appendText(tasks)
        listOf("library", "platform/test", "example/mahjong-extension").forEach { module ->
            root.resolve(module).mkdirs()
            root.resolve("$module/build.gradle.kts").writeText(tasks)
        }
    }

    /**
     * 執行 `verifyTargetModules`，列出它執行的其他任務。
     *
     * @param root 測試專案根目錄。
     * @param arguments 選擇 target 的參數。
     * @return 任務路徑。
     */
    private fun verifiedTasks(root: File, vararg arguments: String): Set<String> =
        runner(root).withArguments("verifyTargetModules", *arguments).build().tasks.map { it.path }.toSet() - ":verifyTargetModules"

    /**
     * 建立 Settings plugin 測試所需的 catalog 與 Gradle 專案。
     *
     * @param root 測試專案根目錄。
     */
    private fun prepareBuild(root: File) {
        root.resolve("gradle").mkdirs()
        root.toPath().resolve("platform/test").createDirectories()
        root.toPath().resolve("example/mahjong-extension").createDirectories()
        root.toPath().resolve("example/platform/minecraft/common").createDirectories()
        root.toPath().resolve("example/platform/minecraft/v1.20.1/fabric").createDirectories()
        root.resolve("gradle/platform/minecraft/v1.20.1/targets.toml").apply { parentFile.mkdirs() }.writeText(
            """
            schema-version = 1

            [[targets]]
            id = "minecraft-test"
            platform = "minecraft"
            release-train = "minecraft-mod"
            java-toolchain = 17
            java-release = 17
            runtime-environments = ["jvm"]
            modules = ["platform/test"]
            example-modules = [
                "example/mahjong-extension",
                "example/platform/minecraft/common",
                "example/platform/minecraft/v1.20.1/fabric",
            ]

            [targets.attributes]
            minecraft-version = "v1.20.1"
            loader = "fabric"
            """.trimIndent() + "\n",
        )
        root.resolve("settings.gradle.kts").writeText(
            """
            plugins { id("mahjongcraft.platform-targets") }
            rootProject.name = "fixture"
            """.trimIndent() + "\n",
        )
        root.resolve("build.gradle.kts").writeText(
            """
            plugins {
                id("mahjongcraft.target-management")
            }
            tasks.register("selectedTarget") {
                doLast {
                    val extras = gradle.extensions.extraProperties
                    println("selected=" + (extras["mahjongcraft.selectedTargetIds"] as List<*>).joinToString(","))
                    println("environments=" + extras["mahjongcraft.testedEnvironments"])
                    println("toolchains=" + (extras["mahjongcraft.targetJavaToolchain"] as Map<*, *>).toSortedMap(compareBy { it.toString() }))
                    println("releases=" + (extras["mahjongcraft.targetJavaRelease"] as Map<*, *>).toSortedMap(compareBy { it.toString() }))
                    println("provided=" + (extras["mahjongcraft.targetProvidedVersions"] as Map<*, *>).toSortedMap(compareBy { it.toString() }))
                    println("indexes=" + (extras["mahjongcraft.targetIndex"] as Map<*, *>).toSortedMap(compareBy { it.toString() }))
                    println("trains=" + (extras["mahjongcraft.releaseTrains"] as Map<*, *>).toSortedMap(compareBy { it.toString() }))
                }
            }
            """.trimIndent() + "\n",
        )
        root.resolve("platform/test/build.gradle.kts").writeText("")
        root.resolve("example/mahjong-extension/build.gradle.kts").writeText("")
        root.resolve("example/platform/minecraft/common/build.gradle.kts").writeText("")
        root.resolve("example/platform/minecraft/v1.20.1/fabric/build.gradle.kts").writeText("")
    }

    /**
     * 建立執行測試 fixture 的 Gradle runner。
     *
     * @param root 測試專案根目錄。
     * @return 已設定專案目錄與 plugin classpath 的 runner。
     */
    private fun runner(root: File): GradleRunner = GradleRunner.create()
        .withProjectDir(root)
        .withPluginClasspath()
        .forwardOutput()

    /**
     * 建立並在測試完成後刪除暫存專案。
     *
     * @param block 使用暫存專案根目錄的測試動作。
     */
    private fun withFixture(block: (File) -> Unit) {
        createTempDirectory("mahjongcraft-settings-test").toFile().apply {
            try {
                block(this)
            } finally {
                deleteRecursively()
            }
        }
    }
}
