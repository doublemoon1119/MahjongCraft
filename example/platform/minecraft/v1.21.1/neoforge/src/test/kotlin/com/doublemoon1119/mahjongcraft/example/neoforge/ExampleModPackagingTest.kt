package com.doublemoon1119.mahjongcraft.example.neoforge

import com.electronwill.nightconfig.core.Config
import com.electronwill.nightconfig.toml.TomlFormat
import org.apache.maven.artifact.versioning.DefaultArtifactVersion
import org.apache.maven.artifact.versioning.VersionRange
import java.util.zip.ZipFile
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** 檢查轉成 NeoForge 執行時名稱後的兩份 mod JAR，確保範例內容不滲入正式產物。 */
class ExampleModPackagingTest {
    /** 各層範例合併成單一 mod，既不遺漏共用類別，也不重複包入本體與相依套件。 */
    @Test
    fun `example jar contains all layers without bundling main mod dependencies`() {
        ZipFile(System.getProperty("mahjongcraft.exampleJar")).use { jar ->
            val paths = jar.entries().asSequence().map { it.name }.toList()
            listOf(
                "com/doublemoon1119/mahjongcraft/example/ExampleMahjongExtension.class",
                "com/doublemoon1119/mahjongcraft/example/minecraft/ExampleMinecraftMahjongExtension.class",
                "com/doublemoon1119/mahjongcraft/example/minecraft/mod/ExampleNativeMahjongExtension.class",
                "com/doublemoon1119/mahjongcraft/example/minecraft/mod/ExampleNativeMahjongClientExtension.class",
                "com/doublemoon1119/mahjongcraft/example/minecraft/mod/character/ExampleActorEntity.class",
                "com/doublemoon1119/mahjongcraft/example/minecraft/mod/furniture/ExampleBenchBlock.class",
                "com/doublemoon1119/mahjongcraft/example/neoforge/ExampleMod.class",
                "com/doublemoon1119/mahjongcraft/example/neoforge/ExampleModClient.class",
                "META-INF/neoforge.mods.toml",
                "assets/mahjongcraft_example/icon.png",
                "assets/mahjongcraft_example/lang/en_us.json",
                "assets/mahjongcraft_example/blockstates/bench.json",
                "assets/mahjongcraft_example/models/item/actor.json",
                "data/mahjongcraft_example/loot_table/blocks/chair.json",
            ).forEach { path -> assertEquals(1, paths.count { it == path }, path) }
            listOf(
                "com/doublemoon1119/mahjongcraft/logic/",
                "com/doublemoon1119/mahjongcraft/flow/",
                "com/doublemoon1119/mahjongcraft/platform/",
                "kotlin/",
                "kotlinx/",
                "org/koin/",
                "META-INF/jarjar/",
            ).forEach { prefix -> assertFalse(paths.any { it.startsWith(prefix) }, prefix) }
        }
    }

    /** 範例以 `modproperties` 宣告擴充，並要求同一系列版本的本體先載入。 */
    @Test
    fun `example metadata declares the extensions and requires the main mod`() {
        val metadata = readNeoForgeModsToml(System.getProperty("mahjongcraft.exampleJar"))
        val mod = metadata.get<List<Config>>("mods").single()
        assertEquals("mahjongcraft_example", mod.get<String>("modId"))
        val properties = metadata.get<Config>(listOf("modproperties", "mahjongcraft_example"))
        assertEquals(
            expected = "com.doublemoon1119.mahjongcraft.example.minecraft.mod.ExampleNativeMahjongExtension",
            actual = properties.get<String>(listOf("mahjongcraft:extension")),
        )
        assertEquals(
            expected = "com.doublemoon1119.mahjongcraft.example.minecraft.mod.ExampleNativeMahjongClientExtension",
            actual = properties.get<String>(listOf("mahjongcraft:client_extension")),
        )
        val dependencies = metadata.get<List<Config>>(listOf("dependencies", "mahjongcraft_example")).associateBy { it.get<String>("modId") }
        val mainMod = dependencies.getValue("mahjongcraft")
        assertVersionRange(mainMod.get<String>("versionRange"), mainVersion = mod.get<String>("version"))
        assertEquals("AFTER", mainMod.get<String>("ordering"))
        assertEquals("required", mainMod.get<String>("type"))
        assertNeoForgeDependencyRequirements(dependencies)
    }

    /** 正式 mod 即使與範例一起建置，也不能含有範例類別或資源。 */
    @Test
    fun `main jar never contains example classes or resources`() {
        val mainJar = System.getProperty("mahjongcraft.mainJar")
        ZipFile(mainJar).use { jar ->
            val paths = jar.entries().asSequence().map { it.name }.toList()
            assertFalse(paths.any { it.startsWith("com/doublemoon1119/mahjongcraft/example/") })
            assertFalse(paths.any { it.startsWith("assets/mahjongcraft_example/") })
            assertFalse(paths.any { it.startsWith("data/mahjongcraft_example/") })
            assertFalse(paths.any { it.contains("example", ignoreCase = true) && it.endsWith(".jar") })
        }
        val metadata = readNeoForgeModsToml(mainJar)
        assertEquals("mahjongcraft", metadata.get<List<Config>>("mods").single().get<String>("modId"))
        val dependencies = metadata.get<List<Config>>(listOf("dependencies", "mahjongcraft")).associateBy { it.get<String>("modId") }
        assertFalse("mahjongcraft_example" in dependencies)
        assertNeoForgeDependencyRequirements(dependencies)
    }

    /**
     * 讀出 JAR 中的 `META-INF/mods.toml`。
     *
     * @param jarPath JAR 的路徑。
     * @return 解析後的設定。
     */
    private fun readNeoForgeModsToml(jarPath: String): Config = ZipFile(jarPath).use { jar ->
        TomlFormat.instance().createParser().parse(jar.getInputStream(jar.getEntry("META-INF/neoforge.mods.toml")).reader().readText())
    }

    /**
     * 確認 NeoForge metadata 的執行依賴已注入實際需求，而不是留下模板 placeholder。
     *
     * @param dependencies 依 mod ID 排列的依賴宣告。
     */
    private fun assertNeoForgeDependencyRequirements(dependencies: Map<String, Config>) {
        mapOf(
            "neoforge" to "[21.1,)",
            "minecraft" to "[1.21.1,1.21.2)",
            "kotlinforforge" to "[5.13,)",
        ).forEach { (id, requirement) ->
            assertEquals(requirement, dependencies.getValue(id).get<String>("versionRange"), id)
        }
        assertFalse(dependencies.values.any { it.get<String>("versionRange").contains("\${") }, dependencies.toString())
    }

    /** 版本字串帶著目標與建置資訊時，正式版本仍被接受，下限之前的預發布版本與自動建置版本仍被拒絕。 */
    @Test
    fun `build information does not change which versions a range accepts`() {
        val range = VersionRange.createFromVersionSpec("[0.4.0,0.5.0-alpha)")

        listOf("0.4.0+1.21.1-neoforge", "0.4.0+1.21.1-neoforge.ci.local", "0.4.1-beta.1+1.21.1-neoforge")
            .forEach { assertTrue(range.containsVersion(DefaultArtifactVersion(it)), it) }
        listOf("0.4.0-beta.1+1.21.1-neoforge", "0.4.0-alpha.20261214.1+1.21.1-neoforge.a1b2c3d", "0.5.0-beta.1+1.21.1-neoforge")
            .forEach { assertFalse(range.containsVersion(DefaultArtifactVersion(it)), it) }
    }

    /**
     * 以載入器使用的 Maven 版本比較判斷範例依賴本體的範圍：接受建置出的本體版本與同一系列之後的版本，
     * 拒絕下一個不相容系列與它的預發布版本。
     *
     * @param spec 範例宣告的範圍。
     * @param mainVersion 一起建置的本體版本。
     */
    private fun assertVersionRange(spec: String, mainVersion: String) {
        val range = VersionRange.createFromVersionSpec(spec)
        val (major, minor) = mainVersion.split('.').take(2).map { it.takeWhile(Char::isDigit).toInt() }
        val next = if (major == 0) "0.${minor + 1}.0" else "${major + 1}.0.0"

        assertTrue(range.containsVersion(DefaultArtifactVersion(mainVersion)), "$spec accepts $mainVersion")
        assertTrue(range.containsVersion(DefaultArtifactVersion("$major.$minor.99")), spec)
        assertFalse(range.containsVersion(DefaultArtifactVersion("$next-beta.1")), spec)
        assertFalse(range.containsVersion(DefaultArtifactVersion(next)), spec)
    }
}
