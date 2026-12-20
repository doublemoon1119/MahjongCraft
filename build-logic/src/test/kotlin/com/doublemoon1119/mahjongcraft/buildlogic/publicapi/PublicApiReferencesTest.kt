package com.doublemoon1119.mahjongcraft.buildlogic.publicapi

import org.gradle.testkit.runner.GradleRunner
import org.gradle.testkit.runner.TaskOutcome
import java.io.File
import kotlin.io.path.createTempDirectory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** 驗證受保護的公開簽章只能引用受保護的型別。 */
class PublicApiReferencesTest {
    /** 基準解析出類別、巢狀類別與成員，不含父型別與大括號。 */
    @Test
    fun `abi dump lists classes and their members`() {
        val dump = parseAbiDump(
            listOf(
                "public abstract interface class com/example/api/Face {",
                "}",
                "",
                "public final class com/example/api/Face\$Tile : com/example/api/Face {",
                "\tpublic static final field INSTANCE Lcom/example/api/Face\$Tile;",
                "\tpublic fun <init> (Ljava/lang/String;)V",
                "\tpublic final fun getKey ()Ljava/lang/String;",
                "}",
            ).joinToString("\n"),
        )

        assertEquals(setOf("com/example/api/Face", "com/example/api/Face\$Tile"), dump.keys)
        assertEquals(
            setOf(
                AbiMember("INSTANCE", "Lcom/example/api/Face\$Tile;"),
                AbiMember("<init>", "(Ljava/lang/String;)V"),
                AbiMember("getKey", "()Ljava/lang/String;"),
            ),
            dump.getValue("com/example/api/Face\$Tile"),
        )
    }

    /** 引用自己與其他模組受保護的型別時通過，泛型參數也一樣；設定快取可重用。 */
    @Test
    fun `references to protected types pass across modules`() = withFixture { root ->
        writeFixture(root, appApi = "fun all(): List<CoreApi> = emptyList()\n    fun self(): AppApi = this")

        runner(root, "updateKotlinAbi").build()
        val first = runner(root, "check", "--configuration-cache").build()
        val second = runner(root, "check", "--configuration-cache").build()

        assertEquals(TaskOutcome.SUCCESS, first.task(":app:verifyPublicApiReferences")?.outcome, first.output)
        assertTrue(second.output.contains("Configuration cache entry reused"), second.output)
    }

    /** 多平台模組旁的 klib 傾印（同樣以 `.api` 結尾）不當成 JVM 傾印讀取，檢查照常通過。 */
    @Test
    fun `klib dumps next to the jvm dumps are ignored`() = withFixture { root ->
        writeFixture(root, appApi = "fun self(): AppApi = this")

        runner(root, "updateKotlinAbi").build()
        root.resolve("app/api/app.klib.api").writeText(
            "// Library unique name: <app>\nfinal class com.doublemoon1119.mahjongcraft.fixture.app.api/Missing // com.doublemoon1119.mahjongcraft.fixture.app.api/Missing|null[0]\n",
        )
        val result = runner(root, ":app:verifyPublicApiReferences").build()

        assertEquals(TaskOutcome.SUCCESS, result.task(":app:verifyPublicApiReferences")?.outcome, result.output)
    }

    /** 只出現在泛型參數裡的不受保護型別也會被找出。 */
    @Test
    fun `unprotected type inside a type argument fails`() = withFixture { root ->
        writeFixture(root, appApi = "fun hidden(): List<AppInternal> = emptyList()")

        runner(root, "updateKotlinAbi").build()
        val result = runner(root, ":app:verifyPublicApiReferences").buildAndFail()

        assertTrue(result.output.contains("com.doublemoon1119.mahjongcraft.fixture.app.AppInternal"), result.output)
        assertTrue(result.output.contains("AppApi.hidden()"), result.output)
    }

    /** 其他模組沒有保護的型別也算缺口。 */
    @Test
    fun `unprotected type from another module fails`() = withFixture { root ->
        writeFixture(root, appApi = "fun core(): CoreInternal = CoreInternal()")

        runner(root, "updateKotlinAbi").build()
        val result = runner(root, ":app:verifyPublicApiReferences").buildAndFail()

        assertTrue(result.output.contains("com.doublemoon1119.mahjongcraft.fixture.core.CoreInternal"), result.output)
        assertFalse(result.output.contains("CoreApi"), result.output)
    }

    /**
     * 建立兩個模組的 fixture：`app` 依賴 `core`，各自只保護自己的 `api` 套件。
     *
     * @param root fixture 根目錄。
     * @param appApi `AppApi` 類別內的成員宣告。
     */
    private fun writeFixture(root: File, appApi: String) {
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
            include(":core", ":app")
            """.trimIndent() + "\n",
        )
        root.resolve("build.gradle.kts").writeText("")
        writeModule(root, "core", dependencies = "")
        writeModule(root, "app", dependencies = "dependencies { api(project(\":core\")) }")
        writeSource(root, "core", "api/CoreApi.kt", "package $PACKAGE.core.api\n\nclass CoreApi\n")
        writeSource(root, "core", "CoreInternal.kt", "package $PACKAGE.core\n\nclass CoreInternal\n")
        writeSource(root, "app", "AppInternal.kt", "package $PACKAGE.app\n\nclass AppInternal\n")
        writeSource(
            root,
            "app",
            "api/AppApi.kt",
            """
            package $PACKAGE.app.api

            import $PACKAGE.app.AppInternal
            import $PACKAGE.core.CoreInternal
            import $PACKAGE.core.api.CoreApi

            class AppApi {
                $appApi
            }
            """.trimIndent() + "\n",
        )
    }

    /**
     * 寫入一個只保護自己 `api` 套件的 JVM 模組。
     *
     * @param root fixture 根目錄。
     * @param name 模組名稱。
     * @param dependencies 模組的依賴宣告。
     */
    private fun writeModule(root: File, name: String, dependencies: String) {
        root.resolve("$name/build.gradle.kts").also { it.parentFile.mkdirs() }.writeText(
            """
            plugins {
                id("org.jetbrains.kotlin.jvm")
                id("mahjongcraft.public-api-abi")
            }

            publicApiAbi {
                includedNames.add("$PACKAGE.$name.api.**")
            }


            $dependencies
            """.trimIndent() + "\n",
        )
    }

    /**
     * 寫入模組的 Kotlin 原始碼。
     *
     * @param root fixture 根目錄。
     * @param module 模組名稱。
     * @param path 相對於模組套件根目錄的路徑。
     * @param text 原始碼內容。
     */
    private fun writeSource(root: File, module: String, path: String, text: String) {
        root.resolve("$module/src/main/kotlin/${PACKAGE.replace('.', '/')}/$module/$path").also { it.parentFile.mkdirs() }.writeText(text)
    }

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
     * 建立並在測試結束後清理臨時 fixture。
     *
     * @param block 使用 fixture 根目錄的測試動作。
     */
    private fun withFixture(block: (File) -> Unit) {
        createTempDirectory("mahjongcraft-public-api-references-test").toFile().apply {
            try {
                block(this)
            } finally {
                deleteRecursively()
            }
        }
    }

    /** 測試 fixture 的固定名稱。 */
    private companion object {
        /** fixture 的套件根，落在檢查比對的 MahjongCraft 前綴內。 */
        const val PACKAGE = "com.doublemoon1119.mahjongcraft.fixture"
    }
}
