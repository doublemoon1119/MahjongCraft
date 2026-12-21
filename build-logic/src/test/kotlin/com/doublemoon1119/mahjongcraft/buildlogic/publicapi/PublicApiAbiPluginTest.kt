package com.doublemoon1119.mahjongcraft.buildlogic.publicapi

import org.gradle.testkit.runner.BuildResult
import org.gradle.testkit.runner.GradleRunner
import org.gradle.testkit.runner.TaskOutcome
import java.io.File
import kotlin.io.path.createTempDirectory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/** 以 Gradle TestKit 驗證公開 API ABI convention 的基準、過濾範圍與設定快取行為。 */
class PublicApiAbiPluginTest {
    /** JVM 模組可用指定範圍建立基準，並在 `check` 中執行 ABI 檢查。 */
    @Test
    fun `jvm public api baseline is checked and reused`() = withFixture { root ->
        writeJvmFixture(root)

        runner(root, "updateKotlinAbi").build()

        val baseline = root.resolve("api/fixture.api")
        assertTrue(baseline.isFile, "The JVM ABI baseline should be generated")
        val baselineText = baseline.readText()
        assertTrue(baselineText.contains("fixture/api/event/PublicEvent"))
        assertTrue(baselineText.contains("fixture/api/seating/PublicSeat"))
        assertTrue(baselineText.contains("fixture/extension/PublicExtension"))
        assertTrue(!baselineText.contains("fixture/internal/InternalPublicType"))
        assertTrue(!baselineText.contains("fixture/api/other/PublicOther"))

        val first = runner(root, "check", "--configuration-cache").build()
        val second = runner(root, "check", "--configuration-cache").build()

        assertTaskRan(first, ":checkKotlinAbi")
        assertTaskRan(second, ":checkKotlinAbi")
        assertTrue(first.output.contains("Configuration cache entry stored"), first.output)
        assertTrue(second.output.contains("Configuration cache entry reused"), second.output)
    }

    /** 範圍外套件的公開函式簽名變更不應改變 ABI 檢查結果。 */
    @Test
    fun `jvm non api public change passes abi check`() = withFixture { root ->
        writeJvmFixture(root)
        runner(root, "updateKotlinAbi").build()
        root.resolve(INTERNAL_SOURCE).writeText(internalSource("fun changed(): String = \"changed\""))

        assertTaskRan(runner(root, "checkKotlinAbi").build(), ":checkKotlinAbi")
    }

    /** 範圍內套件的公開函式簽名變更應使 ABI 檢查失敗。 */
    @Test
    fun `jvm api signature change fails abi check`() = withFixture { root ->
        writeJvmFixture(root)
        runner(root, "updateKotlinAbi").build()
        root.resolve(API_SOURCE).writeText(apiSource("fun stable(value: Int): String = value.toString()"))

        val result = runner(root, "checkKotlinAbi").buildAndFail()

        assertEquals(TaskOutcome.FAILED, result.task(":checkKotlinAbi")?.outcome, result.output)
        assertTrue(result.output.contains("stable"), result.output)
    }

    /** 座位 API 與精確指定的公開入口簽名變更都應使 ABI 檢查失敗。 */
    @Test
    fun `jvm seating and exact entry signature changes fail abi check`() = withFixture { root ->
        writeJvmFixture(root)
        runner(root, "updateKotlinAbi").build()

        root.resolve(SEATING_SOURCE).writeText(seatingSource("fun stable(value: Int): String = value.toString()"))
        assertTrue(runner(root, "checkKotlinAbi").buildAndFail().output.contains("PublicSeat"))

        runner(root, "updateKotlinAbi").build()
        root.resolve(ENTRY_SOURCE).writeText(entrySource("fun stable(value: Int): String = value.toString()"))
        assertTrue(runner(root, "checkKotlinAbi").buildAndFail().output.contains("PublicExtension"))
    }

    /** 納入整個套件後，排除的子套件與 `internal` 子套件不出現在基準中，巢狀類別仍保留。 */
    @Test
    fun `excluded names are left out of an included package`() = withFixture { root ->
        writeJvmFixture(
            root,
            publicApiConfiguration = """
                publicApiAbi {
                    includedNames.add("fixture.api.**")
                    excludedNames.add("fixture.api.other.**")
                }
            """.trimIndent(),
        )
        root.resolve(SEATING_SOURCE).writeText(
            "package fixture.api.seating\n\nclass PublicSeat {\n    class Nested\n}\n",
        )
        root.resolve("src/main/kotlin/fixture/api/seating/internal/SharedHelper.kt").also { it.parentFile.mkdirs() }
            .writeText("package fixture.api.seating.internal\n\nclass SharedHelper\n")

        runner(root, "updateKotlinAbi").build()

        val baselineText = root.resolve("api/fixture.api").readText()
        assertTrue(baselineText.contains("fixture/api/seating/PublicSeat\$Nested"), baselineText)
        assertTrue(!baselineText.contains("fixture/api/other/PublicOther"), baselineText)
        assertTrue(!baselineText.contains("fixture/api/seating/internal/SharedHelper"), baselineText)
    }

    /** 以完整名稱納入或排除的型別涵蓋它的成員與巢狀類別，JVM 與 klib 的基準都一樣。 */
    @Test
    fun `exact names cover members and nested classes in jvm and klib baselines`() = withFixture { root ->
        writeMultiplatformFixture(
            root,
            publicApiConfiguration = """
                publicApiAbi {
                    includedNames.add("fixture.extension.PublicExtension")
                    includedNames.add("fixture.api.seating.**")
                    excludedNames.add("fixture.api.seating.HiddenSeat")
                }
            """.trimIndent(),
            targets = "jvm()\n    wasmJs { nodejs() }",
        )
        val sources = root.resolve("src/commonMain/kotlin/fixture")
        sources.resolve("extension/PublicExtension.kt").writeText(
            "package fixture.extension\n\nclass PublicExtension {\n    fun stable(): String = \"\"\n\n    class Nested {\n        fun nestedStable(): String = \"\"\n    }\n}\n",
        )
        sources.resolve("api/seating/HiddenSeat.kt").writeText(
            "package fixture.api.seating\n\nclass HiddenSeat {\n    fun hidden(): String = \"\"\n\n    class Nested {\n        fun nestedHidden(): String = \"\"\n    }\n}\n",
        )

        runner(root, "updateKotlinAbi").build()

        listOf("api/fixture.api", "api/fixture.klib.api").forEach { path ->
            val baseline = root.resolve(path).readText()
            assertTrue(baseline.contains("PublicSeat"), "$path: $baseline")
            assertTrue(baseline.contains(" stable") || baseline.contains("/stable"), "$path: $baseline")
            assertTrue(baseline.contains("nestedStable"), "$path: $baseline")
            assertTrue(!baseline.contains("HiddenSeat"), "$path: $baseline")
            assertTrue(!baseline.contains("idden()"), "$path: $baseline")
        }
    }

    /** 未設定或明確設定空範圍時，ABI 任務應明確報錯而不是跳過檢查。 */
    @Test
    fun `missing and empty public api ranges fail clearly`() = withFixture { root ->
        writeJvmFixture(root, publicApiConfiguration = "")
        val missing = runner(root, "updateKotlinAbi").buildAndFail()
        assertTrue(missing.output.contains("publicApiAbi.includedNames"), missing.output)

        writeJvmFixture(root, publicApiConfiguration = "publicApiAbi { includedNames.set(emptyList()) }\n")
        val empty = runner(root, "updateKotlinAbi").buildAndFail()
        assertTrue(empty.output.contains("publicApiAbi.includedNames"), empty.output)
    }

    /** Kotlin Multiplatform 的 JVM target 也應建立相同的公開 API ABI 基準。 */
    @Test
    fun `multiplatform jvm target generates configured public api baseline`() = withFixture { root ->
        writeMultiplatformFixture(root)

        runner(root, "updateKotlinAbi").build()

        val baseline = root.resolve("api/fixture.api")
        assertTrue(baseline.isFile, "The KMP ABI baseline should be generated")
        assertTrue(baseline.readText().contains("fixture/api/event/PublicEvent"))
        assertTrue(baseline.readText().contains("fixture/api/seating/PublicSeat"))
        assertTrue(baseline.readText().contains("fixture/extension/PublicExtension"))
        assertTrue(!baseline.readText().contains("fixture/internal/InternalPublicType"))
        assertTrue(!baseline.readText().contains("fixture/api/other/PublicOther"))
        assertTaskRan(runner(root, "checkKotlinAbi").build(), ":checkKotlinAbi")
    }

    /**
     * 建立帶有 JVM Kotlin 外掛與公開 API convention 的 TestKit fixture。
     *
     * @param root fixture 根目錄。
     * @param publicApiConfiguration 明確指定範圍的 Gradle 設定。空字串代表未設定。
     */
    private fun writeJvmFixture(
        root: File,
        publicApiConfiguration: String = defaultPublicApiConfiguration(),
    ) {
        writeCommonFixture(root)
        root.resolve("build.gradle.kts").writeText(
            """
            plugins {
                id("org.jetbrains.kotlin.jvm")
                id("mahjongcraft.public-api-abi")
            }

            $publicApiConfiguration

            repositories {
                mavenCentral()
            }

            """.trimIndent() + "\n",
        )
        writeSources(root, "src/main/kotlin")
    }

    /**
     * 建立 Kotlin Multiplatform TestKit fixture。
     *
     * @param root fixture 根目錄。
     * @param publicApiConfiguration 明確指定範圍的 Gradle 設定。
     * @param targets `kotlin` 區塊中的 target 宣告。
     */
    private fun writeMultiplatformFixture(
        root: File,
        publicApiConfiguration: String = defaultPublicApiConfiguration(),
        targets: String = "jvm()",
    ) {
        writeCommonFixture(root)
        root.resolve("build.gradle.kts").writeText(
            """
            plugins {
                id("org.jetbrains.kotlin.multiplatform")
                id("mahjongcraft.public-api-abi")
            }

            $publicApiConfiguration

            repositories {
                mavenCentral()
            }

            kotlin {
                $targets
            }
            """.trimIndent() + "\n",
        )
        writeSources(root, "src/commonMain/kotlin")
    }

    /**
     * 建立 fixture 的 Gradle 設定與 plugin resolution repository。
     *
     * @param root fixture 根目錄。
     */
    private fun writeCommonFixture(root: File) {
        root.resolve("settings.gradle.kts").writeText(
            """
            pluginManagement {
                repositories {
                    gradlePluginPortal()
                }
            }

            dependencyResolutionManagement {
                repositories {
                    mavenCentral()
                }
            }

            rootProject.name = "fixture"
            """.trimIndent() + "\n",
        )
    }

    /**
     * 寫入 API 與非 API 套件的最小 Kotlin 原始碼。
     *
     * @param root fixture 根目錄。
     * @param sourceDirectory Kotlin source set 的相對目錄。
     */
    private fun writeSources(
        root: File,
        sourceDirectory: String,
    ) {
        root.resolve(sourceDirectory).resolve("fixture/api/event/PublicEvent.kt").also {
            it.parentFile.mkdirs()
            it.writeText(apiSource("fun stable(): String = \"stable\""))
        }
        root.resolve(sourceDirectory).resolve("fixture/internal/InternalPublicType.kt").also {
            it.parentFile.mkdirs()
            it.writeText(internalSource("val value: String = \"initial\""))
        }
        root.resolve(sourceDirectory).resolve("fixture/api/seating/PublicSeat.kt").also {
            it.parentFile.mkdirs()
            it.writeText(seatingSource("fun stable(): String = \"stable\""))
        }
        root.resolve(sourceDirectory).resolve("fixture/extension/PublicExtension.kt").also {
            it.parentFile.mkdirs()
            it.writeText(entrySource("fun stable(): String = \"stable\""))
        }
        root.resolve(sourceDirectory).resolve("fixture/api/other/PublicOther.kt").also {
            it.parentFile.mkdirs()
            it.writeText(otherSource("fun stable(): String = \"stable\""))
        }
    }

    /**
     * 產生事件 API fixture 原始碼。
     *
     * @param functionDeclaration 公開成員函式宣告。
     * @return 可編譯的 Kotlin 原始碼。
     */
    private fun apiSource(functionDeclaration: String): String =
        "package fixture.api.event\n\nclass PublicEvent {\n    $functionDeclaration\n}\n"

    /**
     * 產生非事件 API fixture 原始碼。
     *
     * @param declaration 非 API 類別內的公開成員宣告。
     * @return 可編譯的 Kotlin 原始碼。
     */
    private fun internalSource(declaration: String): String =
        "package fixture.internal\n\nclass InternalPublicType {\n    $declaration\n}\n"

    /**
     * 產生座位 API fixture 原始碼。
     *
     * @param functionDeclaration 公開成員函式宣告。
     * @return 可編譯的 Kotlin 原始碼。
     */
    private fun seatingSource(functionDeclaration: String): String =
        "package fixture.api.seating\n\nclass PublicSeat {\n    $functionDeclaration\n}\n"

    /**
     * 產生精確納入的公開入口 fixture 原始碼。
     *
     * @param functionDeclaration 公開成員函式宣告。
     * @return 可編譯的 Kotlin 原始碼。
     */
    private fun entrySource(functionDeclaration: String): String =
        "package fixture.extension\n\nclass PublicExtension {\n    $functionDeclaration\n}\n"

    /**
     * 產生未納入檢查的 API 套件 fixture 原始碼。
     *
     * @param functionDeclaration 公開成員函式宣告。
     * @return 可編譯的 Kotlin 原始碼。
     */
    private fun otherSource(functionDeclaration: String): String =
        "package fixture.api.other\n\nclass PublicOther {\n    $functionDeclaration\n}\n"

    /**
     * 產生 fixture 的預設 ABI 範圍設定。
     *
     * @return 同時納入事件、座位與精確入口的 Gradle 設定。
     */
    private fun defaultPublicApiConfiguration(): String =
        """
        publicApiAbi {
            includedNames.add("**.api.event.**")
            includedNames.add("**.api.seating.**")
            includedNames.add("fixture.extension.PublicExtension")
        }
        """.trimIndent()

    /**
     * 建立執行 fixture Gradle 任務的 TestKit runner。
     *
     * @param root fixture 根目錄。
     * @param arguments 要傳給 Gradle 的任務與選項。
     * @return 已設定 fixture 與 plugin classpath 的 runner。
     */
    private fun runner(
        root: File,
        vararg arguments: String,
    ): GradleRunner = GradleRunner.create()
        .withProjectDir(root)
        .withPluginClasspath()
        // 在 Gradle 程序內編譯，不留下測試結束後仍在執行、開著暫存資料夾中記錄檔的 Kotlin 背景程序。
        .withArguments(*arguments, "-Pkotlin.compiler.execution.strategy=in-process")
        .forwardOutput()

    /**
     * 確認指定 Gradle 任務存在並成功完成。
     *
     * @param result TestKit 執行結果。
     * @param taskPath 要檢查的 Gradle 任務路徑。
     */
    private fun assertTaskRan(
        result: BuildResult,
        taskPath: String,
    ) {
        assertNotNull(result.task(taskPath), "Expected task $taskPath to run")
        assertTrue(
            result.task(taskPath)?.outcome in setOf(TaskOutcome.SUCCESS, TaskOutcome.UP_TO_DATE, TaskOutcome.FROM_CACHE),
            result.output,
        )
    }

    /**
     * 建立並在測試結束後清理臨時 fixture。
     *
     * @param block 使用 fixture 根目錄的測試動作。
     */
    private fun withFixture(block: (File) -> Unit) {
        createTempDirectory("mahjongcraft-public-api-abi-test").toFile().apply {
            try {
                block(this)
            } finally {
                deleteRecursively()
            }
        }
    }

    /** 測試 fixture 的固定原始碼路徑。 */
    private companion object {
        /** JVM fixture 的事件 API Kotlin 原始碼相對路徑。 */
        const val API_SOURCE = "src/main/kotlin/fixture/api/event/PublicEvent.kt"

        /** JVM fixture 的非事件 API Kotlin 原始碼相對路徑。 */
        const val INTERNAL_SOURCE = "src/main/kotlin/fixture/internal/InternalPublicType.kt"

        /** JVM fixture 的座位 API Kotlin 原始碼相對路徑。 */
        const val SEATING_SOURCE = "src/main/kotlin/fixture/api/seating/PublicSeat.kt"

        /** JVM fixture 的精確公開入口 Kotlin 原始碼相對路徑。 */
        const val ENTRY_SOURCE = "src/main/kotlin/fixture/extension/PublicExtension.kt"
    }
}
