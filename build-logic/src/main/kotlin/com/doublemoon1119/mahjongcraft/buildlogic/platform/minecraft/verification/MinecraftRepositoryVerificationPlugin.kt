package com.doublemoon1119.mahjongcraft.buildlogic.platform.minecraft.verification

import com.doublemoon1119.mahjongcraft.buildlogic.platform.minecraft.resources.SortMinecraftLangFilesTask
import com.doublemoon1119.mahjongcraft.buildlogic.platform.minecraft.resources.VerifyMinecraftLangFileKeyOrderTask
import com.doublemoon1119.mahjongcraft.buildlogic.platform.minecraft.resources.VerifyMinecraftLangKeysUsedTask
import com.doublemoon1119.mahjongcraft.buildlogic.verification.TutorialVersionsTask
import com.doublemoon1119.mahjongcraft.buildlogic.verification.versionsOfCatalog
import org.gradle.api.Plugin
import org.gradle.api.Project

/**
 * 在 root project 加上只屬於 Minecraft 的 repository 檢查，以及語系檔排序任務。
 *
 * - 語系檔依 key 排序，而且每個 key 都有使用。檢查串接至 root `check`。
 * - 教學 Minecraft 章節中的版本，加入教學版本的檢查與更新。
 *
 * 檢查只讀取檔案，沒有選擇 Minecraft target 時也能執行。
 */
class MinecraftRepositoryVerificationPlugin : Plugin<Project> {
    /** 註冊任務並加入教學版本。 */
    override fun apply(project: Project) {
        require(project == project.rootProject) { "mahjongcraft.minecraft-repository-verification can only be applied to the root project" }
        project.pluginManager.apply("mahjongcraft.repository-verification")
        addTutorialVersions(project)
        registerLangFileChecks(project)
    }

    /** 讓教學版本的任務也比對 Minecraft 章節中的版本。 */
    private fun addTutorialVersions(project: Project) {
        val libraries = project.versionsOfCatalog("gradle/libs.versions.toml")
        val shared = project.versionsOfCatalog("gradle/platform/minecraft/versions.toml")
        val version = project.versionsOfCatalog("gradle/platform/minecraft/$TUTORIAL_MINECRAFT_VERSION/versions.toml")
        val places = libraries.zip(shared.zip(version) { plugins, minecraft -> plugins + minecraft }, ::minecraftTutorialVersions)
        project.tasks.withType(TutorialVersionsTask::class.java).configureEach { versions.addAll(places) }
    }

    /** 註冊語系檔的排序任務與檢查。 */
    private fun registerLangFileChecks(project: Project) {
        val rootDirectory = project.layout.projectDirectory
        val sortedLangDirectories = SORTED_MINECRAFT_LANG_DIRECTORIES.map { rootDirectory.dir(it).asFile }
        project.tasks.register("sortMinecraftLangFiles", SortMinecraftLangFilesTask::class.java) {
            group = "formatting"
            description = "Sorts MahjongCraft Minecraft language files by translation key."
            langDirectories.set(sortedLangDirectories)
        }
        val verifyMinecraftLangFileKeyOrder = project.tasks.register(
            "verifyMinecraftLangFileKeyOrder",
            VerifyMinecraftLangFileKeyOrderTask::class.java,
        ) {
            group = "verification"
            description = "Verifies MahjongCraft Minecraft language files are sorted by translation key."
            this.rootDirectory.set(rootDirectory)
            langDirectories.set(sortedLangDirectories)
        }
        val verifyMinecraftLangKeysUsed = project.tasks.register(
            "verifyMinecraftLangKeysUsed",
            VerifyMinecraftLangKeysUsedTask::class.java,
        ) {
            group = "verification"
            description = "Verifies every Minecraft language key is referenced in full by production sources or resources."
            this.rootDirectory.set(rootDirectory)
            langDirectories.set(MINECRAFT_LANG_DIRECTORIES.map { rootDirectory.dir(it).asFile })
        }
        project.tasks.named("check").configure { dependsOn(verifyMinecraftLangFileKeyOrder, verifyMinecraftLangKeysUsed) }
    }
}

/** Minecraft 平台語系檔目錄，相對於 root project。 */
private const val MINECRAFT_LANG_DIRECTORY: String = "platform/minecraft/common/src/jvmMain/resources/assets/mahjongcraft/lang"

/** 開發專用 debug 模組的語系檔目錄，相對於 root project。 */
private const val DEBUG_MINECRAFT_LANG_DIRECTORY: String = "platform/minecraft/common-debug/src/jvmMain/resources/assets/mahjongcraft/lang"

/** 內建規則的 Minecraft 顯示模組的語系檔目錄，相對於 root project。 */
private val RULE_MINECRAFT_LANG_DIRECTORIES: List<String> = listOf("riichi", "taiwan", "sichuan", "guobiao", "hongkong").map { rule ->
    "mahjong-rules/$rule/platform/minecraft/common/src/jvmMain/resources/assets/mahjongcraft/lang"
}

/** 依 key 排序的語系檔目錄：MahjongCraft 本體、內建規則與開發專用 debug 模組，相對於 root project。 */
private val SORTED_MINECRAFT_LANG_DIRECTORIES: List<String> =
    listOf(MINECRAFT_LANG_DIRECTORY) + RULE_MINECRAFT_LANG_DIRECTORIES + DEBUG_MINECRAFT_LANG_DIRECTORY

/** 檢查 key 是否有使用的語系檔目錄：MahjongCraft 本體、內建規則、開發專用 debug 模組與範例擴充，相對於 root project。 */
private val MINECRAFT_LANG_DIRECTORIES: List<String> = SORTED_MINECRAFT_LANG_DIRECTORIES +
    "example/platform/minecraft/common/src/jvmMain/resources/assets/mahjongcraft_example/lang"
