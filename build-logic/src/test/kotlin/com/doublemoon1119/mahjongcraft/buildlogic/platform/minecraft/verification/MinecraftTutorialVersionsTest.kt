package com.doublemoon1119.mahjongcraft.buildlogic.platform.minecraft.verification

import com.doublemoon1119.mahjongcraft.buildlogic.verification.TutorialVersion
import com.doublemoon1119.mahjongcraft.buildlogic.verification.catalogVersions
import com.doublemoon1119.mahjongcraft.buildlogic.verification.tutorialVersionProblems
import com.doublemoon1119.mahjongcraft.buildlogic.verification.tutorialVersions
import com.doublemoon1119.mahjongcraft.buildlogic.verification.updateTutorialVersions
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** 以同時有共用函式庫與 Minecraft 位置的頁面，驗證教學的版本如何比對與更新。 */
class MinecraftTutorialVersionsTest {
    /** 只讀 `[versions]`，不把函式庫的宣告當成版本。 */
    @Test
    fun `reads only the versions of a catalog`() {
        val text = "# Comment\r\n[versions]\r\n# kotlin = \"1.0\"\r\nkotlin = \"2.4.20\"\r\nfabric-loom = \"1.17.19\" # note\r\n\r\n[libraries]\r\nname = \"x\"\r\n"

        assertEquals(mapOf("kotlin" to "2.4.20", "fabric-loom" to "1.17.19"), catalogVersions(text))
    }

    /** 發布的版本寫進依賴、Modrinth 的版本與兩種依賴範圍。 */
    @Test
    fun `a released version reaches every place`() {
        val updated = updateTutorialVersions(PAGE, versions(mod = "0.5.1"))

        assertTrue("mahjong-minecraft-api:0.5.1\"" in updated)
        assertTrue("maven.modrinth:mahjongcraft:0.5.1+1.21.1-fabric\"" in updated)
        assertTrue("\"mahjongcraft\": \"~0.5.1\"" in updated)
        assertTrue("versionRange = \"[0.5.1,0.6.0-alpha)\"" in updated)
        assertEquals(emptyList(), tutorialVersionProblems(mapOf("page.md" to updated), versions(mod = "0.5.1")))
    }

    /** 開發中的版本不寫進頁面，也不要求更新。 */
    @Test
    fun `a version in development keeps the last release`() {
        val versions = versions(mod = "0.5.0-SNAPSHOT")

        assertEquals(PAGE, updateTutorialVersions(PAGE, versions))
        assertEquals(emptyList(), tutorialVersionProblems(mapOf("page.md" to PAGE), versions))
    }

    /** 與 catalog 不同的版本列出頁面、行號與正確的版本。 */
    @Test
    fun `an outdated version is reported with its line`() {
        val versions = versions(mod = "0.4.0", kotlin = "2.5.0")

        val problems = tutorialVersionProblems(mapOf("page.md" to PAGE), versions)

        assertEquals(
            listOf(
                "page.md:1: 2.4.20 should be 2.5.0; run updateTutorialVersions",
                "page.md:2: 2.4.20 should be 2.5.0; run updateTutorialVersions",
            ),
            problems,
        )
    }

    /** 新加入頁面但沒有列出的依賴，以及頁面已經沒有的依賴都要回報，清單才不會漏掉或過時。 */
    @Test
    fun `unlisted and unused places are reported`() {
        val page = PAGE.replace("com.mojang:minecraft:1.21.1", "org.example:new:1.0")

        val problems = tutorialVersionProblems(mapOf("page.md" to page), versions(mod = "0.4.0"))

        assertEquals(2, problems.size)
        assertTrue("\"org.example:new:1.0 is not listed" in problems[0])
        assertTrue("No page contains \"com.mojang:minecraft:" in problems[1])
    }

    /**
     * 以固定的 catalog 內容取得每個位置應有的版本。
     *
     * @param mod Minecraft 模組的版本。
     * @param kotlin Kotlin 的版本。
     * @return 每個寫著版本的位置。
     */
    private fun versions(mod: String, kotlin: String = "2.4.20"): List<TutorialVersion> {
        val libraries = mapOf(
            "kotlin" to kotlin,
            "kotlinx-serialization" to "1.11.0",
            "kotlinx-coroutines" to "1.11.0",
            "extension-api-version" to "0.4.0",
            "minecraft-mod-version" to mod,
        )
        val minecraft = mapOf(
            "fabric-loom" to "1.17.19",
            "minecraft" to "1.21.1",
            "fabric-loader" to "0.20.1",
            "fabric-api-compile" to "0.116.5+1.21.1",
            "fabric-language-kotlin-compile" to "1.13.14+kotlin.2.4.20",
            "require-fabric-minecraft" to "~1.21.1",
            "require-fabric-language-kotlin" to ">=1.13.14",
        )
        return tutorialVersions(libraries) + minecraftTutorialVersions(libraries, minecraft)
    }

    private companion object {
        /** 每個位置都出現一次的頁面，版本是 0.4.0 發布時的版本。 */
        val PAGE: String = """
            kotlin("jvm") version "2.4.20"
            kotlin("plugin.serialization") version "2.4.20"
            id("fabric-loom") version "1.17.19"
            minecraft("com.mojang:minecraft:1.21.1")
            modImplementation("net.fabricmc:fabric-loader:0.20.1")
            modImplementation("net.fabricmc.fabric-api:fabric-api:0.116.5+1.21.1")
            modImplementation("net.fabricmc:fabric-language-kotlin:1.13.14+kotlin.2.4.20")
            compileOnly("org.jetbrains.kotlinx:kotlinx-serialization-json:1.11.0")
            compileOnly("com.doublemoon1119.mahjongcraft:mahjong-extension-api:0.4.0")
            compileOnly("com.doublemoon1119.mahjongcraft:mahjong-minecraft-api:0.4.0")
            installedMods("maven.modrinth:mahjongcraft:0.4.0+1.21.1-fabric")
            testImplementation("com.doublemoon1119.mahjongcraft:mahjong-extension-testing:0.4.0")
            testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.11.0")
            "mahjongcraft": "~0.4.0",
            "minecraft": "~1.21.1",
            "fabric-language-kotlin": ">=1.13.14"
            versionRange = "[0.4.0,0.5.0-alpha)"
        """.trimIndent()
    }
}
