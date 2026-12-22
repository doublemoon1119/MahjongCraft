package com.doublemoon1119.mahjongcraft.buildlogic.platform.minecraft.publishing

import org.gradle.testkit.runner.GradleRunner
import java.io.File
import java.util.zip.ZipFile
import kotlin.io.path.createTempDirectory
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** 驗證 Minecraft API 的發布內容，以及無法單獨編譯的 API 會被擋下。 */
class PublishedMinecraftApiPluginTest {
    /** 發布的名稱由專案名稱決定，發布後不能更改。 */
    @Test
    fun `published names follow the project names`() {
        assertEquals("mahjong-minecraft-api", publishedMinecraftApiName("minecraft_api"))
        assertEquals("mahjong-minecraft-v1.21.1-api", publishedMinecraftApiName("minecraft_v1.21.1_mod"))
    }

    /**
     * 只發布受保護的類別、它們的原始碼與依賴。另一個專案以 `compileOnly` 引用時可以編譯，包含套件層級的函式；以 `implementation`
     * 引用時失敗。
     */
    @Test
    fun `only the protected classes and their sources are published`() = withFixture { root ->
        writeProducer(root, "class Api { fun shared(): Shared = Shared() }\n\nfun Api.twice(): Int = 2\n")

        runner(root, "updateKotlinAbi").build()
        val publish = arrayOf("publishAllPublicationsToMinecraftApiVerificationRepository", "--configuration-cache")
        runner(root, *publish).build()
        assertContains(runner(root, *publish).build().output, "Configuration cache entry reused")

        val repository = root.resolve("build/$MINECRAFT_API_VERIFICATION_REPOSITORY_PATH")
        val published = repository.resolve("com/doublemoon1119/mahjongcraft/mahjong-minecraft-v1-api/1.0.0")
        val api = "$PACKAGE_PATH/mod/api"
        assertEquals(
            setOf("META-INF/MANIFEST.MF", "META-INF/com.doublemoon1119.mahjongcraft_minecraft_v1_mod.kotlin_module", "$api/Api.class", "$api/ApiKt.class"),
            entries(published.resolve("mahjong-minecraft-v1-api-1.0.0.jar")),
        )
        assertEquals(setOf("META-INF/MANIFEST.MF", "$api/Api.kt"), entries(published.resolve("mahjong-minecraft-v1-api-1.0.0-sources.jar")))
        val pom = published.resolve("mahjong-minecraft-v1-api-1.0.0.pom").readText()
        assertContains(pom, "<artifactId>mahjong-minecraft-api-jvm</artifactId>")
        assertFalse("runtime" in pom, pom)

        val consumer = root.resolve("consumer").also { writeConsumer(it, repository) }
        runner(consumer, "compileKotlin").build()
        val bundled = runner(consumer, "dependencies", "--configuration", "runtimeClasspath", "-Pscope=implementation").build()
        assertContains(bundled.output, "mahjong-minecraft-v1-api:1.0.0 FAILED")
    }

    /** 註解用到沒有發布的型別時失敗；簽章以外的檢查看不到這種引用。 */
    @Test
    fun `an annotation that is not published fails`() = withFixture { root ->
        writeProducer(root, "@Hidden\nclass Api\n")

        runner(root, "updateKotlinAbi").build()
        val result = runner(root, "collectMinecraftApiClasses").buildAndFail()

        assertContains(result.output, "mod.api.Api uses com.doublemoon1119.mahjongcraft.fixture.mod.Hidden, which is not published")
    }

    /** 註解參數的預設值用到沒有發布的型別時失敗。 */
    @Test
    fun `an annotation default with a type that is not published fails`() = withFixture { root ->
        writeProducer(root, "annotation class Api(val type: kotlin.reflect.KClass<*> = Unpublished::class)\n")

        runner(root, "updateKotlinAbi").build()
        val result = runner(root, "collectMinecraftApiClasses").buildAndFail()

        assertContains(result.output, "mod.api.Api uses com.doublemoon1119.mahjongcraft.fixture.mod.Unpublished, which is not published")
    }

    /** Kotlin 的 `internal` 成員對 Java 仍是公開的，用到沒有發布的型別時失敗；私有成員不受影響。 */
    @Test
    fun `an internal member with a type that is not published fails`() = withFixture { root ->
        writeProducer(root, "class Api\n\ninternal fun Api.leaked(value: Unpublished) = value.hashCode()\n\nprivate fun Api.own(value: OnlyPrivate) = value.hashCode()\n")

        runner(root, "updateKotlinAbi").build()
        root.resolve("minecraft_v1_mod/api/minecraft_v1_mod.api").appendText("public final class $PACKAGE_PATH/mod/api/ApiKt {\n}\n")
        val result = runner(root, "collectMinecraftApiClasses").buildAndFail()

        assertContains(result.output, "mod.api.ApiKt uses com.doublemoon1119.mahjongcraft.fixture.mod.Unpublished, which is not published")
        assertFalse("OnlyPrivate" in result.output, result.output)
    }

    /** 合併多個檔案的類別失敗，不發布對應關係不完整的 Kotlin 模組資訊。 */
    @Test
    fun `a multi-file class fails`() = withFixture { root ->
        writeProducer(root, "fun merged(): Int = 1\n", fileAnnotations = "@file:JvmMultifileClass\n@file:JvmName(\"Merged\")\n\n")

        runner(root, "updateKotlinAbi").build()
        val result = runner(root, "collectMinecraftApiClasses").buildAndFail()

        assertContains(result.output, "Published classes cannot use @JvmMultifileClass")
    }

    /** 公開的內聯函式與內聯屬性失敗；`internal` 的不受影響。 */
    @Test
    fun `public inline declarations fail`() = withFixture { root ->
        writeProducer(
            root,
            """
            class Api {
                inline fun copied(block: () -> Unit) = block()

                internal inline fun hidden(block: () -> Unit) = block()
            }

            inline val Api.copiedToo: Int get() = 1
            """.trimIndent() + "\n",
        )

        runner(root, "updateKotlinAbi").build()
        val result = runner(root, "collectMinecraftApiClasses").buildAndFail()

        assertContains(result.output, "mod.api.Api declares the public inline declaration copied")
        assertContains(result.output, "mod.api.ApiKt declares the public inline declaration copiedToo")
        assertFalse("declaration hidden" in result.output, result.output)
    }

    /** 基準沒有列出任何類別時失敗，不發布空的檔案。 */
    @Test
    fun `an empty abi dump fails`() = withFixture { root ->
        writeProducer(root, "internal class Api\n")

        runner(root, "updateKotlinAbi").build()
        val result = runner(root, "collectMinecraftApiClasses").buildAndFail()

        assertContains(result.output, "The ABI dump lists no class to publish")
    }

    /**
     * 建立一個多平台的共用 API 模組，以及依賴它的 JVM 模組。
     *
     * @param root fixture 根目錄。
     * @param api JVM 模組中受保護的 `Api.kt` 的內容，不含套件與 import。
     * @param fileAnnotations `Api.kt` 開頭的檔案註解。
     */
    private fun writeProducer(root: File, api: String, fileAnnotations: String = "") {
        root.resolve("settings.gradle.kts").writeText(
            """
            pluginManagement { repositories { gradlePluginPortal() } }
            dependencyResolutionManagement { repositories { mavenCentral() } }
            rootProject.name = "fixture"
            include(":minecraft_api", ":minecraft_v1_mod")
            // 建置外掛由 target 設定取得每個模組的 Java 版本。
            (gradle as ExtensionAware).extensions.extraProperties["mahjongcraft.targetJavaRelease"] = mapOf(":minecraft_v1_mod" to 17)
            """.trimIndent() + "\n",
        )
        root.resolve("build.gradle.kts").writeText("subprojects {\n    group = \"com.doublemoon1119.mahjongcraft\"\n    version = \"1.0.0\"\n}\n")
        root.resolve("minecraft_api/build.gradle.kts").writeWithParents(
            """
            plugins {
                id("org.jetbrains.kotlin.multiplatform")
                id("mahjongcraft.published-minecraft-api")
            }

            kotlin { jvm() }
            """.trimIndent() + "\n",
        )
        root.resolve("minecraft_api/src/commonMain/kotlin/Shared.kt").writeWithParents("package $PACKAGE.shared\n\nclass Shared\n")
        root.resolve("minecraft_v1_mod/build.gradle.kts").writeWithParents(
            """
            plugins {
                id("org.jetbrains.kotlin.jvm")
                id("mahjongcraft.public-api-abi")
                id("mahjongcraft.published-minecraft-api")
            }

            publicApiAbi { includedNames.add("$PACKAGE.mod.api.**") }

            dependencies {
                implementation(project(":minecraft_api"))
                minecraftApi(project(":minecraft_api"))
            }
            """.trimIndent() + "\n",
        )
        val sources = root.resolve("minecraft_v1_mod/src/main/kotlin/$PACKAGE_PATH/mod")
        sources.resolve("Hidden.kt").writeWithParents("package $PACKAGE.mod\n\nannotation class Hidden\n\nclass Unpublished\n\nclass OnlyPrivate\n")
        sources.resolve("api/Api.kt").writeWithParents(
            "${fileAnnotations}package $PACKAGE.mod.api\n\nimport $PACKAGE.mod.Hidden\nimport $PACKAGE.mod.OnlyPrivate\nimport $PACKAGE.mod.Unpublished\nimport $PACKAGE.shared.Shared\n\n$api",
        )
    }

    /**
     * 建立一個只從 [repository] 取得 API 的專案。
     *
     * @param root 專案根目錄。
     * @param repository 存放發布結果的 repository。
     */
    private fun writeConsumer(root: File, repository: File) {
        root.resolve("settings.gradle.kts").writeWithParents(
            """
            pluginManagement { repositories { gradlePluginPortal() } }
            dependencyResolutionManagement { repositories { maven(file("${repository.invariantSeparatorsPath}")); mavenCentral() } }
            rootProject.name = "consumer"
            """.trimIndent() + "\n",
        )
        root.resolve("build.gradle.kts").writeText(
            """
            plugins { id("org.jetbrains.kotlin.jvm") }

            dependencies {
                add(providers.gradleProperty("scope").getOrElse("compileOnly"), "com.doublemoon1119.mahjongcraft:mahjong-minecraft-v1-api:1.0.0")
            }
            """.trimIndent() + "\n",
        )
        root.resolve("src/main/kotlin/Usage.kt").writeWithParents(
            "import $PACKAGE.mod.api.Api\nimport $PACKAGE.mod.api.twice\nimport $PACKAGE.shared.Shared\n\n" +
                "fun shared(api: Api): Shared = api.shared()\n\nfun number(api: Api): Int = api.twice()\n",
        )
    }

    /** 建立上層目錄後寫入文字。 */
    private fun File.writeWithParents(text: String) {
        parentFile.mkdirs()
        writeText(text)
    }

    /**
     * 列出壓縮檔中的檔案，不含資料夾。
     *
     * @param archive 壓縮檔。
     * @return 檔案路徑。
     */
    private fun entries(archive: File): Set<String> {
        assertTrue(archive.isFile, "$archive")
        return ZipFile(archive).use { zip -> zip.entries().asSequence().filterNot { it.isDirectory }.map { it.name }.toSet() }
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
        createTempDirectory("mahjongcraft-published-minecraft-api-test").toFile().apply {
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

        /** [PACKAGE] 對應的路徑。 */
        val PACKAGE_PATH: String = PACKAGE.replace('.', '/')
    }
}
