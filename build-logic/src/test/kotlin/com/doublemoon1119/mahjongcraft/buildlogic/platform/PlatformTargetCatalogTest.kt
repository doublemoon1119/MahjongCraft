package com.doublemoon1119.mahjongcraft.buildlogic.platform

import org.gradle.api.GradleException
import java.io.File
import kotlin.io.path.createDirectories
import kotlin.io.path.createTempDirectory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** 驗證 target catalog、輸入優先序與本機設定更新。 */
class PlatformTargetCatalogTest {
    /** 路徑驗證與 Settings 必須使用同一份已去除首尾空白的目錄名稱。 */
    @Test
    fun `returns the normalized paths used during validation`() = withFixture { root ->
        createModule(root, "platform/test")
        createModule(root, "example/mahjong-extension")
        val catalog = writeCatalog(
            root,
            target("minecraft-test", " platform/test ").replace(
                "[targets.attributes]",
                "example-modules = [\" example/mahjong-extension/ \"]\n\n[targets.attributes]",
            ),
        )

        val result = PlatformTargetCatalog.load(catalog, root).single()
        assertEquals(listOf("platform/test"), result.modules)
        assertEquals(listOf("example/mahjong-extension"), result.exampleModules)
    }

    /** target 可以宣告建置工具另外需要的 JDK；沒有宣告時為空，超出範圍的版本被拒絕。 */
    @Test
    fun `loads additional java toolchains and rejects invalid ones`() = withFixture { root ->
        createModule(root, "platform/example")
        val declared = target("minecraft-example", "platform/example").replace("modules = [", "additional-java-toolchains = [21]\nmodules = [")
        val invalid = declared.replace("[21]", "[21, 7]")

        assertEquals(emptyList(), PlatformTargetCatalog.load(writeCatalog(root, target("minecraft-example", "platform/example")), root).single().additionalJavaToolchains)
        assertEquals(listOf(21), PlatformTargetCatalog.load(writeCatalog(root, declared), root).single().additionalJavaToolchains)
        val failure = assertFailsWith<GradleException> { PlatformTargetCatalog.load(writeCatalog(root, invalid), root) }
        assertEquals("Platform target minecraft-example has invalid additional-java-toolchains entry: 7", failure.message)
    }

    /** target 必須宣告產物執行的環境；沒有宣告、清單為空或不認得的名稱都被拒絕，打錯字不會變成不執行測試。 */
    @Test
    fun `loads runtime environments and rejects missing or unknown ones`() = withFixture { root ->
        createModule(root, "platform/example")
        val declared = target("minecraft-example", "platform/example")
        val line = "runtime-environments = [\"jvm\"]"

        /**
         * 載入把執行環境那一行換掉的 catalog。
         *
         * @param replacement 取代的內容。
         * @return 載入的 target。
         */
        fun load(replacement: String) = PlatformTargetCatalog.load(writeCatalog(root, declared.replace(line, replacement)), root).single()

        assertEquals(setOf("jvm"), load(line).runtimeEnvironments)
        assertEquals(setOf("jvm", "wasmJs"), load("runtime-environments = [\"jvm\", \"wasmJs\"]").runtimeEnvironments)
        assertFailsWith<GradleException> { load("") }
        assertEquals(
            "Platform target minecraft-example has no runtime-environments",
            assertFailsWith<GradleException> { load("runtime-environments = []") }.message,
        )
        assertEquals(
            "Platform target minecraft-example has unknown runtime-environments: [jmv]; expected some of [jvm, wasmJs]",
            assertFailsWith<GradleException> { load("runtime-environments = [\"jmv\"]") }.message,
        )
    }

    /** 合法 catalog 應完整解析 target 與 Java policy。 */
    @Test
    fun `loads valid catalog`() = withFixture { root ->
        createModule(root, "platform/example")
        val targets = writeCatalog(
            root,
            target("minecraft-example", "platform/example"),
        ).let { PlatformTargetCatalog.load(it, root) }

        assertEquals(1, targets.size)
        assertEquals("minecraft-example", targets.single().id)
        assertEquals(17, targets.single().javaToolchain)
        assertEquals(17, targets.single().javaRelease)
        assertEquals("v1.20.1", targets.single().attributes["minecraft-version"])
    }

    /** target 可以宣告另外載入的範例模組。 */
    @Test
    fun `loads example modules`() = withFixture { root ->
        createModule(root, "platform/example")
        createModule(root, "example/mahjong-extension")
        createModule(root, "example/platform/minecraft/common")
        createModule(root, "example/platform/minecraft/v1.20.1/fabric")
        val targets = writeCatalog(
            root,
            target("minecraft-example", "platform/example").replace(
                "[targets.attributes]",
                """
                example-modules = [
                    "example/mahjong-extension",
                    "example/platform/minecraft/common",
                    "example/platform/minecraft/v1.20.1/fabric",
                ]

                [targets.attributes]
                """.trimIndent(),
            ),
        ).let { PlatformTargetCatalog.load(it, root) }

        assertEquals(
            listOf(
                "example/mahjong-extension",
                "example/platform/minecraft/common",
                "example/platform/minecraft/v1.20.1/fabric",
            ),
            targets.single().exampleModules,
        )
    }

    /** 正式模組與範例模組不能重複宣告同一個目錄。 */
    @Test
    fun `rejects formal and example module overlap`() = withFixture { root ->
        createModule(root, "example/mahjong-extension")
        val catalog = writeCatalog(
            root,
            target("minecraft-example", "example/mahjong-extension").replace(
                "[targets.attributes]",
                "example-modules = [\"example/mahjong-extension\"]\n\n[targets.attributes]",
            ),
        )

        assertFailsWith<GradleException> { PlatformTargetCatalog.load(catalog, root) }
    }

    /** 範例清單不能把一般平台模組誤標成範例。 */
    @Test
    fun `rejects non example path in example modules`() = withFixture { root ->
        createModule(root, "platform/example")
        val catalog = writeCatalog(
            root,
            target("minecraft-example", "platform/example").replace(
                "[targets.attributes]",
                "example-modules = [\"platform/example\"]\n\n[targets.attributes]",
            ),
        )

        assertFailsWith<GradleException> { PlatformTargetCatalog.load(catalog, root) }
    }

    /** Minecraft 範例路徑必須同時指定平台與實際 module。 */
    @Test
    fun `rejects example platform prefix without module`() = withFixture { root ->
        val catalog = writeCatalog(
            root,
            target("minecraft-example", "platform/example").replace(
                "[targets.attributes]",
                "example-modules = [\"example/platform/minecraft\"]\n\n[targets.attributes]",
            ),
        )
        createModule(root, "platform/example")

        assertFailsWith<GradleException> { PlatformTargetCatalog.load(catalog, root) }
    }

    /** 正式 module 清單不能誤用範例目錄。 */
    @Test
    fun `rejects example path in formal modules`() = withFixture { root ->
        createModule(root, "example/mahjong-extension")
        val catalog = writeCatalog(root, target("minecraft-example", "example/mahjong-extension"))

        assertFailsWith<GradleException> { PlatformTargetCatalog.load(catalog, root) }
    }

    /** target 可以記錄執行環境提供的函式庫版本。沒有記錄時為空。 */
    @Test
    fun `loads provided versions`() = withFixture { root ->
        createModule(root, "platform/one")
        createModule(root, "platform/two")
        val catalog = writeCatalog(
            root,
            target("minecraft-one", "platform/one") + "\n[targets.provided-versions]\nkotlin = \" 2.4.20 \"\n\n" +
                target("minecraft-two", "platform/two"),
        )

        val targets = PlatformTargetCatalog.load(catalog, root)

        assertEquals(mapOf("kotlin" to "2.4.20"), targets.first().providedVersions)
        assertEquals(emptyMap(), targets.last().providedVersions)
    }

    /** 非 Minecraft 平台不需要提供 Minecraft 專屬欄位。 */
    @Test
    fun `loads platform neutral target`() = withFixture { root ->
        createModule(root, "platform/desktop")
        val catalog = writeCatalog(
            root,
            """
            [[targets]]
            id = "desktop-release"
            platform = "desktop"
            release-train = "minecraft-mod"
            java-toolchain = 21
            java-release = 21
            runtime-environments = ["jvm"]
            modules = ["platform/desktop"]

            [targets.attributes]
            package-format = "zip"
            """.trimIndent() + "\n",
        )

        val target = PlatformTargetCatalog.load(catalog, root).single()

        assertEquals("desktop", target.platform)
        assertEquals(mapOf("package-format" to "zip"), target.attributes)
    }

    /** 重複 target ID 必須立即失敗。 */
    @Test
    fun `rejects duplicate target ids`() = withFixture { root ->
        createModule(root, "platform/one")
        createModule(root, "platform/two")
        val catalog = writeCatalog(
            root,
            target("duplicate", "platform/one") + target("duplicate", "platform/two"),
        )

        assertFailsWith<GradleException> { PlatformTargetCatalog.load(catalog, root) }
    }

    /** 不合理的 Java version 必須立即失敗。 */
    @Test
    fun `rejects invalid java version`() = withFixture { root ->
        createModule(root, "platform/example")
        val catalog = writeCatalog(
            root,
            target("minecraft-example", "platform/example").replace("java-release = 17", "java-release = 0"),
        )

        assertFailsWith<GradleException> { PlatformTargetCatalog.load(catalog, root) }
    }

    /** 指向不存在 module 的 catalog 必須立即失敗。 */
    @Test
    fun `rejects missing module`() = withFixture { root ->
        val catalog = writeCatalog(root, target("minecraft-example", "platform/missing"))

        assertFailsWith<GradleException> { PlatformTargetCatalog.load(catalog, root) }
    }

    /** module 路徑不能透過 parent segment 離開 repository。 */
    @Test
    fun `rejects module path escape`() = withFixture { root ->
        val catalog = writeCatalog(root, target("minecraft-example", "../outside"))

        assertFailsWith<GradleException> { PlatformTargetCatalog.load(catalog, root) }
    }

    /** 已知平台缺少必要 attributes 時必須立即失敗。 */
    @Test
    fun `rejects missing known platform attribute`() = withFixture { root ->
        createModule(root, "platform/example")
        val catalog = writeCatalog(
            root,
            target("minecraft-example", "platform/example").replace("loader = \"fabric\"", ""),
        )

        assertFailsWith<GradleException> { PlatformTargetCatalog.load(catalog, root) }
    }

    /** 各平台版本資料夾的 target 檔案依路徑順序合併。 */
    @Test
    fun `loads targets from every platform version directory`() = withFixture { root ->
        createModule(root, "platform/new")
        createModule(root, "platform/old")
        writeVersionTargets(root, "minecraft/v1.21.1", target("minecraft-new", "platform/new"))
        writeVersionTargets(root, "minecraft/v1.20.1", target("minecraft-old", "platform/old"))
        root.resolve("gradle/platform/minecraft/notes.toml").writeText("not a target file\n")

        assertEquals(listOf("minecraft-old", "minecraft-new"), PlatformTargetCatalog.loadAll(root).map(PlatformTarget::id))
    }

    /** 不同檔案宣告同一個 target ID 時拒絕。 */
    @Test
    fun `rejects duplicate target ids across files`() = withFixture { root ->
        createModule(root, "platform/test")
        writeVersionTargets(root, "minecraft/v1.20.1", target("minecraft-test", "platform/test"))
        writeVersionTargets(root, "minecraft/v1.21.1", target("minecraft-test", "platform/test"))

        assertFailsWith<GradleException> { PlatformTargetCatalog.loadAll(root) }
    }

    /** 升級來源可以在別的檔案；載入全部 target 時讀出並驗證。 */
    @Test
    fun `loads upgrade sources across files`() = withFixture { root ->
        createModule(root, "platform/new")
        createModule(root, "platform/old")
        writeVersionTargets(root, "minecraft/v1.20.1", target("minecraft-old", "platform/old"))
        writeVersionTargets(root, "minecraft/v1.21.1", target("minecraft-new", "platform/new", upgradeFrom = listOf("minecraft-old")))

        assertEquals(listOf(emptyList(), listOf("minecraft-old")), PlatformTargetCatalog.loadAll(root).map(PlatformTarget::upgradeSources))
    }

    /** 升級來源不存在、指向自己、重複或屬於別的平台時拒絕。 */
    @Test
    fun `rejects invalid upgrade sources`() {
        fun target(id: String, platform: String = "minecraft", upgradeSources: List<String> = emptyList()) = PlatformTarget(
            id = id,
            platform = platform,
            releaseTrain = "minecraft-mod",
            javaToolchain = 21,
            javaRelease = 21,
            runtimeEnvironments = setOf("jvm"),
            modules = emptyList(),
            attributes = emptyMap(),
            upgradeSources = upgradeSources,
        )
        val old = target("minecraft-old")
        val messages = listOf(
            listOf(old, target("minecraft-new", upgradeSources = listOf("minecraft-missing"))),
            listOf(target("minecraft-new", upgradeSources = listOf("minecraft-new"))),
            listOf(old, target("minecraft-new", upgradeSources = listOf("minecraft-old", "minecraft-old"))),
            listOf(target("web-old", platform = "web"), target("minecraft-new", upgradeSources = listOf("web-old"))),
        ).map { targets -> assertFailsWith<GradleException> { PlatformTargetCatalog.validateUpgradeSources(targets) }.message }

        assertEquals(
            listOf(
                "Platform target minecraft-new upgrades from unknown target minecraft-missing",
                "Platform target minecraft-new cannot upgrade from itself",
                "Platform target minecraft-new repeats upgrade sources: [minecraft-old]",
                "Platform target minecraft-new upgrades from web-old of platform web",
            ),
            messages,
        )
    }

    /** 沒有任何 target 檔案時只剩 core。 */
    @Test
    fun `loads no targets without target files`() = withFixture { root ->
        assertEquals(emptyList(), PlatformTargetCatalog.loadAll(root))
    }

    /** Gradle property 應依序覆寫環境變數與 local fallback。 */
    @Test
    fun `resolves target by documented precedence`() {
        assertEquals(
            "cli",
            PlatformTargetCatalog.resolveSelectedTargetId(" cli ", "environment", "local"),
        )
        assertEquals(
            "environment",
            PlatformTargetCatalog.resolveSelectedTargetId(" ", "environment", "local"),
        )
        assertEquals(
            "local",
            PlatformTargetCatalog.resolveSelectedTargetId(null, null, "local"),
        )
        assertEquals(
            PlatformTargetCatalog.CORE_TARGET_ID,
            PlatformTargetCatalog.resolveSelectedTargetId(null, " ", null),
        )
    }

    /** 切換與清除 target 時必須保留其他 local properties。 */
    @Test
    fun `updates only target property`() = withFixture { root ->
        val localFile = root.resolve("local.dev.properties")
        localFile.writeText("customProperty=kept\nmahjongcraftTarget=old\n")

        updateLocalProperty(localFile, "new-target")
        assertTrue(localFile.readText().contains("customProperty=kept"))
        assertTrue(localFile.readText().contains("mahjongcraftTarget=new-target"))
        assertFalse(localFile.readText().contains("mahjongcraftTarget=old"))

        updateLocalProperty(localFile, null)
        assertEquals("customProperty=kept", localFile.readText().trim())
    }

    /** 每個 target 都要宣告發布線；缺少或格式錯誤時，錯誤訊息指出檔案、target 與對應的版本名稱。 */
    @Test
    fun `requires a well-formed release train`() = withFixture { root ->
        createModule(root, "platform/example")
        val declared = target("minecraft-example", "platform/example")
        val line = "release-train = \"minecraft-mod\"\n"

        assertEquals("minecraft-mod", PlatformTargetCatalog.load(writeCatalog(root, declared), root).single().releaseTrain)
        val missingCatalog = writeCatalog(root, declared.replace(line, ""))
        val missing = assertFailsWith<GradleException> { PlatformTargetCatalog.load(missingCatalog, root) }
        assertTrue(missing.message!!.startsWith("Platform target minecraft-example in $missingCatalog has no release-train"), missing.message)
        assertTrue(missing.message!!.contains("minecraft-mod-version entry in gradle/libs.versions.toml"), missing.message)
        listOf("Minecraft-Mod", "minecraft--mod", "minecraft_mod", " ").forEach { train ->
            val invalid = assertFailsWith<GradleException> {
                PlatformTargetCatalog.load(writeCatalog(root, declared.replace(line, "release-train = \"$train\"\n")), root)
            }
            assertTrue(invalid.message!!.contains("release-train"), invalid.message)
        }
    }

    /**
     * 只有 `platform/` 與 `example/platform/` 底下的模組沿用 target 的發布線，結果只依整份 catalog 決定。
     *
     * - 內建規則的平台呈現與 `example/rule` 列在 target 中，仍保留自己的版本線。
     * - 不同發布線的 target 各自擁有自己的模組，例如同一個平台資料夾底下的第二個產品。
     */
    @Test
    fun `assigns release trains to platform modules only`() {
        val fabric = trainTarget(
            id = "minecraft-v1-fabric",
            modules = listOf("platform/minecraft/api", "platform/minecraft/v1/fabric", "mahjong-rules/riichi/platform/minecraft/common"),
            exampleModules = listOf("example/rule", "example/platform/minecraft/v1/fabric"),
        )
        val forge = trainTarget(id = "minecraft-v1-forge", modules = listOf("platform/minecraft/api", "platform/minecraft/v1/forge"))
        val proxy = trainTarget(id = "minecraft-proxy", releaseTrain = "minecraft-proxy", modules = listOf("platform/minecraft/proxy"))

        val expected = mapOf(
            ":minecraft_api" to "minecraft-mod",
            ":minecraft_v1_fabric" to "minecraft-mod",
            ":minecraft_v1_forge" to "minecraft-mod",
            ":example-minecraft_v1_fabric" to "minecraft-mod",
            ":minecraft_proxy" to "minecraft-proxy",
        )
        assertEquals(expected, PlatformTargetCatalog.releaseTrains(listOf(fabric, forge, proxy)))
        assertEquals(expected, PlatformTargetCatalog.releaseTrains(listOf(proxy, forge, fabric)))
        assertEquals("minecraft-proxy-version", PlatformTargetCatalog.releaseTrainVersionAlias("minecraft-proxy"))
    }

    /** 兩條發布線共用同一個平台模組時失敗，即使兩條線目前的版本相同；錯誤指出模組、target 與發布線。 */
    @Test
    fun `rejects a platform module shared by two release trains`() {
        val mod = trainTarget(id = "minecraft-v1-fabric", modules = listOf("platform/minecraft/common"))
        val proxy = trainTarget(id = "minecraft-proxy", releaseTrain = "minecraft-proxy", modules = listOf("platform/minecraft/common"))

        val failure = assertFailsWith<GradleException> { PlatformTargetCatalog.releaseTrains(listOf(mod, proxy)) }

        assertEquals(
            "Platform module platform/minecraft/common belongs to several release trains: " +
                "minecraft-v1-fabric (minecraft-mod), minecraft-proxy (minecraft-proxy). Move code that both need into a module of its own",
            failure.message,
        )
    }

    /** 不同 target 用不同寫法指向同一個 Gradle project 時失敗，不會讓兩種寫法各自得到發布線。 */
    @Test
    fun `rejects module paths that map to the same project across targets`() {
        val first = trainTarget(id = "minecraft-v1-fabric", modules = listOf("platform/minecraft/common"))
        val second = trainTarget(id = "minecraft-v1-forge", modules = listOf("platform/Minecraft/common"))

        val failure = assertFailsWith<GradleException> { PlatformTargetCatalog.releaseTrains(listOf(first, second)) }

        assertEquals(
            "Platform modules [platform/minecraft/common, platform/Minecraft/common] map to the same Gradle project :minecraft_common: " +
                "minecraft-v1-fabric (platform/minecraft/common), minecraft-v1-forge (platform/Minecraft/common)",
            failure.message,
        )
    }

    /**
     * 建立只有發布線相關欄位有意義的 target。
     *
     * @param id target ID。
     * @param releaseTrain 發布線 ID。
     * @param modules 正式模組路徑。
     * @param exampleModules 範例模組路徑。
     * @return 其餘欄位使用固定值的 target。
     */
    private fun trainTarget(
        id: String,
        releaseTrain: String = "minecraft-mod",
        modules: List<String>,
        exampleModules: List<String> = emptyList(),
    ) = PlatformTarget(
        id = id,
        platform = "minecraft",
        releaseTrain = releaseTrain,
        javaToolchain = 17,
        javaRelease = 17,
        runtimeEnvironments = setOf("jvm"),
        modules = modules,
        exampleModules = exampleModules,
        attributes = emptyMap(),
    )

    /**
     * 建立 Minecraft 平台 target 的 TOML 片段。
     *
     * @param id target ID。
     * @param module target 載入的 module 路徑。
     * @param upgradeFrom 升級來源的 target ID。
     * @return 含預設 Java 與 Minecraft loader attribute 的 target 定義。
     */
    private fun target(id: String, module: String, upgradeFrom: List<String> = emptyList()): String = """
        [[targets]]
        id = "$id"
        platform = "minecraft"
        release-train = "minecraft-mod"
        java-toolchain = 17
        java-release = 17
        runtime-environments = ["jvm"]
        modules = ["$module"]
        upgrade-from = [${upgradeFrom.joinToString { "\"$it\"" }}]

        [targets.attributes]
        minecraft-version = "v1.20.1"
        loader = "fabric"
    """.trimIndent() + "\n"

    /**
     * 將 target 定義寫入測試 catalog。
     *
     * @param root 測試專案根目錄。
     * @param targets 要寫入的 TOML target 定義。
     * @return 寫入後的 catalog 檔案。
     */
    private fun writeCatalog(root: File, targets: String): File = root.resolve("platform-targets.toml").apply {
        writeText("schema-version = 1\n\n$targets")
    }

    /**
     * 將 target 定義寫入某個平台版本資料夾的 target 檔案。
     *
     * @param root 測試專案根目錄。
     * @param platformVersion 相對於 `gradle/platform` 的平台與版本資料夾，例如 `minecraft/v1.20.1`。
     * @param targets 要寫入的 TOML target 定義。
     */
    private fun writeVersionTargets(root: File, platformVersion: String, targets: String) {
        root.resolve("gradle/platform/$platformVersion/targets.toml").apply { parentFile.mkdirs() }
            .writeText("schema-version = 1\n\n$targets")
    }

    /**
     * 建立 catalog target 引用的測試 module 目錄。
     *
     * @param root 測試專案根目錄。
     * @param path 相對於根目錄的 module 路徑。
     */
    private fun createModule(root: File, path: String) {
        root.toPath().resolve(path).createDirectories()
    }

    /**
     * 建立並在測試完成後刪除暫存專案。
     *
     * @param block 使用暫存專案根目錄的測試動作。
     */
    private fun withFixture(block: (File) -> Unit) {
        createTempDirectory("mahjongcraft-target-test").toFile().apply {
            try {
                block(this)
            } finally {
                deleteRecursively()
            }
        }
    }
}
