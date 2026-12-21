package com.doublemoon1119.mahjongcraft.buildlogic

import org.gradle.testkit.runner.GradleRunner
import org.gradle.testkit.runner.TaskOutcome
import java.io.File
import kotlin.io.path.createTempDirectory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** 驗證直接寫入權威狀態的 opt-in 只給允許的編譯，以及檢查工作抓得到其他編譯自行取得的 opt-in。 */
class RawAuthoritativeWriteOptInTest {
    /** flow server、開發工具模組與測試編譯允許；其他模組的主程式不允許。 */
    @Test
    fun `allows only the flow server debug modules and test compilations`() {
        assertTrue(rawWriteOptInAllowed(":mahjong-flow:mahjong-flow-server", "mahjong-flow-server", "compileKotlinJvm"))
        assertTrue(rawWriteOptInAllowed(":minecraft_v1.21.1_mod-debug", "minecraft_v1.21.1_mod-debug", "compileKotlin"))
        assertTrue(rawWriteOptInAllowed(":minecraft_v1.21.1_fabric-debug", "minecraft_v1.21.1_fabric-debug", "compileKotlin"))
        assertTrue(rawWriteOptInAllowed(":minecraft_v1.21.1_mod", "minecraft_v1.21.1_mod", "compileTestKotlin"))
        assertTrue(rawWriteOptInAllowed(":minecraft_common", "minecraft_common", "jvmTest"))
        assertFalse(rawWriteOptInAllowed(":minecraft_v1.21.1_mod", "minecraft_v1.21.1_mod", "compileKotlin"))
        assertFalse(rawWriteOptInAllowed(":minecraft_common", "minecraft_common", "commonMain"))
        assertFalse(rawWriteOptInAllowed(":mahjong-flow:mahjong-flow-common", "mahjong-flow-common", "compileKotlinJvm"))
        assertFalse(rawWriteOptInAllowed(":minecraft_common", "minecraft_common", "compileKotlinContest"))
        assertTrue(rawWriteOptInAllowed(":minecraft_common", "minecraft_common", "test"))
    }

    /** 不允許的主程式編譯以編譯參數取得 opt-in 時，檢查工作失敗並指出那個編譯。 */
    @Test
    fun `check fails when a disallowed compilation opts in`() = withFixture { root ->
        prepareFixture(root, extra = "kotlin { compilerOptions { freeCompilerArgs.add(\"-opt-in=$RAW_AUTHORITATIVE_WRITE_MARKER\") } }")

        val result = runner(root, VERIFY_RAW_AUTHORITATIVE_WRITE_OPT_IN_TASK_NAME).buildAndFail()

        assertTrue(result.output.contains("task compileKotlin"), result.output)
    }

    /** 原始碼集合編譯的共用原始碼（不在 `src/` 下）以 `@Suppress` 壓掉檢查 opt-in 的規則時，檢查工作失敗並指出位置。 */
    @Test
    fun `check fails when shared source suppresses the rule`() = withFixture { root ->
        prepareFixture(root, extra = "kotlin { sourceSets.named(\"main\") { kotlin.srcDir(\"shared/kotlin\") } }")
        root.resolve("shared/kotlin").mkdirs()
        root.resolve("shared/kotlin/Example.kt").writeText("@Suppress(\"$RAW_WRITE_RULE_NAME\")\nfun example() = Unit\n")

        val result = runner(root, VERIFY_RAW_AUTHORITATIVE_WRITE_OPT_IN_TASK_NAME).buildAndFail()

        assertTrue(result.output.contains("Example.kt:1"), result.output)
    }

    /** 沒有自行取得 opt-in 時檢查通過；測試編譯由慣例加上 opt-in，不算違規。 */
    @Test
    fun `check passes without opting in`() = withFixture { root ->
        prepareFixture(root, extra = "")

        val result = runner(root, VERIFY_RAW_AUTHORITATIVE_WRITE_OPT_IN_TASK_NAME).build()

        assertEquals(TaskOutcome.SUCCESS, result.task(":$VERIFY_RAW_AUTHORITATIVE_WRITE_OPT_IN_TASK_NAME")?.outcome)
    }

    /** 建置腳本執行完之後才加上的 opt-in 也抓得到，重用建置設定快取時同樣失敗。 */
    @Test
    fun `check fails for a late opt in with and without a reused configuration`() = withFixture { root ->
        prepareFixture(root, extra = "afterEvaluate { kotlin { compilerOptions { freeCompilerArgs.add(\"-opt-in=$RAW_AUTHORITATIVE_WRITE_MARKER\") } } }")

        val stored = runner(root, VERIFY_RAW_AUTHORITATIVE_WRITE_OPT_IN_TASK_NAME, "--configuration-cache").buildAndFail()
        val reused = runner(root, VERIFY_RAW_AUTHORITATIVE_WRITE_OPT_IN_TASK_NAME, "--configuration-cache").buildAndFail()

        assertTrue(stored.output.contains("task compileKotlin"), stored.output)
        assertTrue(reused.output.contains("task compileKotlin"), reused.output)
        assertTrue(reused.output.contains("Reusing configuration cache"), reused.output)
    }

    /** 兩次執行之間才改寫的原始碼，重用建置設定快取時仍檢查得到。 */
    @Test
    fun `a reused configuration still checks sources changed since`() = withFixture { root ->
        prepareFixture(root, extra = "")
        val source = root.resolve("src/main/kotlin/Example.kt")
        source.parentFile.mkdirs()
        source.writeText("fun example() = Unit\n")

        runner(root, VERIFY_RAW_AUTHORITATIVE_WRITE_OPT_IN_TASK_NAME, "--configuration-cache").build()
        source.writeText("@Suppress(\"$RAW_WRITE_RULE_NAME\")\nfun example() = Unit\n")
        val reused = runner(root, VERIFY_RAW_AUTHORITATIVE_WRITE_OPT_IN_TASK_NAME, "--configuration-cache").buildAndFail()

        assertTrue(reused.output.contains("Example.kt:1"), reused.output)
        assertTrue(reused.output.contains("Reusing configuration cache"), reused.output)
    }

    /**
     * 建立套用 JVM 慣例的 fixture。
     *
     * @param root fixture 目錄。
     * @param extra 附加在建置腳本最後的設定。
     */
    private fun prepareFixture(root: File, extra: String) {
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
            pluginManagement {
                repositories {
                    gradlePluginPortal()
                    mavenCentral()
                }
            }

            dependencyResolutionManagement {
                repositories {
                    flatDir {
                        dirs(file(System.getProperty("mahjongcraft.detektRulesJar")).parentFile)
                    }
                    mavenCentral()
                }
            }

            rootProject.name = "raw-write-fixture"
            """.trimIndent() + "\n",
        )
        root.resolve("build.gradle.kts").writeText("plugins {\n    id(\"mahjongcraft.kotlin-jvm\")\n}\n\n$extra\n")
    }

    /**
     * 建立 fixture 的 Gradle 執行器。
     *
     * @param root fixture 目錄。
     * @param arguments 工作與參數。
     * @return 執行器。
     */
    private fun runner(root: File, vararg arguments: String): GradleRunner = GradleRunner.create()
        .withProjectDir(root)
        .withPluginClasspath()
        .withArguments(
            *arguments,
            "--stacktrace",
            "-Pkotlin.compiler.execution.strategy=in-process",
            "-Dmahjongcraft.detektRulesJar=${checkNotNull(System.getProperty("mahjongcraft.detektRulesJar")) { "mahjongcraft.detektRulesJar system property is required" }}",
        )

    /**
     * 建立並清理一次性的 Gradle fixture。
     *
     * @param block 使用 fixture 的測試工作。
     */
    private fun withFixture(block: (File) -> Unit) {
        createTempDirectory("mahjongcraft-raw-write-test").toFile().apply {
            try {
                block(this)
            } finally {
                deleteRecursively()
            }
        }
    }
}
