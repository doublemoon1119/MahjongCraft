package com.doublemoon1119.mahjongcraft.example.fabric

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import net.fabricmc.loader.api.SemanticVersion
import net.fabricmc.loader.api.metadata.version.VersionPredicate
import java.util.zip.ZipFile
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** 檢查實際重新映射的兩份 mod JAR，確保範例內容不滲入正式產物。 */
class ExampleModPackagingTest {
    /** 開發用執行環境須帶入本體內建規則與執行套件，不只包含對外 API。 */
    @Test
    fun `development runtime includes main mod implementation dependencies`() {
        listOf(
            "com/doublemoon1119/mahjongcraft/rules/riichi/extension/RiichiMahjongExtension.class",
            "org/koin/core/Koin.class",
            "com/akuleshov7/ktoml/Toml.class",
            "org/sqlite/JDBC.class",
        ).forEach { path ->
            assertTrue(javaClass.classLoader.getResources(path).hasMoreElements(), "Missing runtime class: $path")
        }
    }

    /** 各層範例合併成單一 mod，既不遺漏共用類別，也不重複包入本體與相依套件。 */
    @Test
    fun `example jar contains all layers without bundling main mod dependencies`() {
        ZipFile(System.getProperty("mahjongcraft.exampleJar")).use { jar ->
            val paths = jar.entries().asSequence().map { it.name }.toList()
            listOf(
                "com/doublemoon1119/mahjongcraft/example/ExampleMahjongExtension.class",
                "com/doublemoon1119/mahjongcraft/example/minecraft/ExampleMinecraftMahjongExtension.class",
                "com/doublemoon1119/mahjongcraft/example/minecraft/mod/ExampleNativeMahjongExtension.class",
                "com/doublemoon1119/mahjongcraft/example/fabric/ExampleMod.class",
                "com/doublemoon1119/mahjongcraft/example/fabric/ExampleModClient.class",
                "com/doublemoon1119/mahjongcraft/example/minecraft/mod/ExampleNativeMahjongClientExtension.class",
                "com/doublemoon1119/mahjongcraft/example/minecraft/mod/character/ExampleActorEntity.class",
                "com/doublemoon1119/mahjongcraft/example/minecraft/mod/furniture/ExampleBenchBlock.class",
                "fabric.mod.json",
                "assets/mahjongcraft_example/icon.png",
                "assets/mahjongcraft_example/lang/en_us.json",
                "assets/mahjongcraft_example/lang/zh_tw.json",
                "assets/mahjongcraft_example/lang/zh_cn.json",
                "assets/mahjongcraft_example/lang/ja_jp.json",
                "assets/mahjongcraft_example/models/item/mahjong_tile/mahjong_tile_inverted_one_man.json",
                "assets/mahjongcraft_example/textures/item/mahjong_tile/mahjong_tile_inverted_one_man.png",
                "assets/mahjongcraft_example/textures/item/mahjong_tile/mahjong_tile_cover.png",
                "assets/mahjongcraft_example/textures/item/mahjong_tile/mahjong_tile_unknown.png",
                "assets/mahjongcraft_example/textures/font/tile_emoji.png",
                "assets/minecraft/font/default.json",
                "assets/mahjongcraft_example/blockstates/bench.json",
                "assets/mahjongcraft_example/models/block/bench.json",
                "assets/mahjongcraft_example/models/block/bench_left.json",
                "assets/mahjongcraft_example/models/block/bench_right.json",
                "assets/mahjongcraft_example/models/block/bench_single.json",
                "assets/mahjongcraft_example/models/item/bench.json",
                "assets/mahjongcraft_example/models/item/actor.json",
                "${ExampleFabricPackaging.BLOCK_LOOT_TABLES}/bench.json",
                "assets/mahjongcraft_example/blockstates/chair.json",
                "assets/mahjongcraft_example/models/block/chair.json",
                "assets/mahjongcraft_example/models/item/chair.json",
                "assets/mahjongcraft_example/models/item/cushion.json",
                "${ExampleFabricPackaging.BLOCK_LOOT_TABLES}/chair.json",
            ).forEach { path -> assertEquals(1, paths.count { it == path }, path) }
            listOf(
                "com/doublemoon1119/mahjongcraft/logic/",
                "com/doublemoon1119/mahjongcraft/flow/",
                "com/doublemoon1119/mahjongcraft/platform/",
                "kotlin/",
                "kotlinx/",
                "org/koin/",
                "META-INF/jars/",
            ).forEach { prefix -> assertFalse(paths.any { it.startsWith(prefix) }, prefix) }
            val metadata = Json.parseToJsonElement(jar.getInputStream(jar.getEntry("fabric.mod.json")).reader().readText()).jsonObject
            assertEquals("mahjongcraft_example", metadata.getValue("id").jsonPrimitive.content)
            assertTrue("mahjongcraft" in metadata.getValue("depends").jsonObject)
            assertFabricDependencyRequirements(metadata)
            assertEquals(
                expected = "com.doublemoon1119.mahjongcraft.example.fabric.ExampleModClient",
                actual = metadata.getValue("entrypoints").jsonObject.getValue("client").jsonArray.single().jsonPrimitive.content,
            )
        }
    }

    /**
     * 範例依賴本體的範圍由 Fabric Loader 自己判斷：接受建置出的本體版本與同一系列之後的版本，
     * 拒絕下一個不相容系列與它的預發布版本。
     */
    @Test
    fun `example accepts the main mod version and stops before the next series`() {
        val mainVersion = readFabricModJson(System.getProperty("mahjongcraft.mainJar")).getValue("version").jsonPrimitive.content
        val range = readFabricModJson(System.getProperty("mahjongcraft.exampleJar")).getValue("depends").jsonObject.getValue("mahjongcraft").jsonPrimitive.content
        val predicate = VersionPredicate.parse(range)
        val (major, minor) = mainVersion.split('.').take(2).map { it.takeWhile(Char::isDigit).toInt() }
        val next = if (major == 0) "0.${minor + 1}.0" else "${major + 1}.0.0"

        assertTrue(predicate.test(SemanticVersion.parse(mainVersion)), "$range accepts $mainVersion")
        assertTrue(predicate.test(SemanticVersion.parse("$major.$minor.99")), range)
        assertFalse(predicate.test(SemanticVersion.parse("$next-beta.1")), range)
        assertFalse(predicate.test(SemanticVersion.parse(next)), range)
    }

    /**
     * 讀出 JAR 中的 `fabric.mod.json`。
     *
     * @param path JAR 路徑。
     * @return metadata 內容。
     */
    private fun readFabricModJson(path: String): JsonObject = ZipFile(path).use { jar ->
        Json.parseToJsonElement(jar.getInputStream(jar.getEntry("fabric.mod.json")).reader().readText()).jsonObject
    }

    /** 正式 mod 即使與範例一起建置，也不能含有範例類別或資源。 */
    @Test
    fun `main jar never contains example classes or resources`() {
        ZipFile(System.getProperty("mahjongcraft.mainJar")).use { jar ->
            val paths = jar.entries().asSequence().map { it.name }.toList()
            assertFalse(paths.any { it.startsWith("com/doublemoon1119/mahjongcraft/example/") })
            assertFalse(paths.any { it.startsWith("assets/mahjongcraft_example/") })
            assertFalse(paths.any { it.startsWith("data/mahjongcraft_example/") })
            assertFalse(paths.any { it.contains("example", ignoreCase = true) && it.endsWith(".jar") })
            val metadata = Json.parseToJsonElement(jar.getInputStream(jar.getEntry("fabric.mod.json")).reader().readText()).jsonObject
            assertEquals("mahjongcraft", metadata.getValue("id").jsonPrimitive.content)
            assertFabricDependencyRequirements(metadata)
            assertFalse("mahjongcraft_example" in metadata.getValue("depends").jsonObject)
        }
    }

    /** 正式 mod 宣告 ModMenu 進入點並把 ModMenu 列為建議安裝，但不包含 ModMenu 本身，也不要求玩家安裝。 */
    @Test
    fun `main jar offers the ModMenu integration without bundling or requiring ModMenu`() {
        ZipFile(System.getProperty("mahjongcraft.mainJar")).use { jar ->
            val paths = jar.entries().asSequence().map { it.name }.toList()
            val metadata = Json.parseToJsonElement(jar.getInputStream(jar.getEntry("fabric.mod.json")).reader().readText()).jsonObject
            val entrypoint = metadata.getValue("entrypoints").jsonObject.getValue("modmenu").jsonArray.single().jsonObject
            val integration = entrypoint.getValue("value").jsonPrimitive.content

            assertEquals("kotlin", entrypoint.getValue("adapter").jsonPrimitive.content)
            assertTrue("${integration.replace('.', '/')}.class" in paths, integration)
            assertEquals("*", metadata.getValue("suggests").jsonObject.getValue("modmenu").jsonPrimitive.content)
            assertFalse("modmenu" in metadata.getValue("depends").jsonObject)
            assertFalse(paths.any { it.startsWith("com/terraformersmc/") })
            assertFalse(paths.any { it.startsWith("META-INF/jars/") && it.contains("modmenu", ignoreCase = true) })
        }
    }

    /** 確認 Fabric metadata 的執行依賴已注入實際需求，而不是留下模板 placeholder。 */
    private fun assertFabricDependencyRequirements(metadata: JsonObject) {
        val dependencies = metadata.getValue("depends").jsonObject
        ExampleFabricPackaging.DEPENDENCY_REQUIREMENTS.forEach { (id, requirement) ->
            assertEquals(requirement, dependencies.getValue(id).jsonPrimitive.content, id)
        }
        assertFalse(
            actual = dependencies.values.any { it.jsonPrimitive.content.contains("\${") },
            message = dependencies.toString(),
        )
    }

    /** 預覽只由 client extension 發現，不放入共用或 main 入口。 */
    @Test
    fun `actor preview extension is listed only under the client extension entrypoint`() {
        ZipFile(System.getProperty("mahjongcraft.exampleJar")).use { jar ->
            val metadata = Json.parseToJsonElement(jar.getInputStream(jar.getEntry("fabric.mod.json")).bufferedReader().readText()).jsonObject
            val entries = metadata.getValue("entrypoints").jsonObject
            val clientClass = "com.doublemoon1119.mahjongcraft.example.minecraft.mod.ExampleNativeMahjongClientExtension"
            assertEquals(listOf(clientClass), entries.getValue("mahjongcraft:client_extension").jsonArray.map { it.jsonPrimitive.content })
            listOf("main", "mahjongcraft:extension").forEach { key ->
                assertFalse(entries.getValue(key).jsonArray.any { it.jsonPrimitive.content == clientClass })
            }
        }
    }
}
