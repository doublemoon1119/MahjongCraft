package com.doublemoon1119.mahjongcraft.buildlogic.platform.minecraft.verification

import com.doublemoon1119.mahjongcraft.buildlogic.platform.minecraft.packaging.MahjongCraftDependencyRange
import com.doublemoon1119.mahjongcraft.buildlogic.verification.TutorialVersion
import com.doublemoon1119.mahjongcraft.buildlogic.verification.releasedVersion
import com.doublemoon1119.mahjongcraft.buildlogic.verification.requiredVersion

/** 教學的 Minecraft 章節使用的 Minecraft 版本，與 `gradle/platform/minecraft` 中的資料夾同名。 */
internal const val TUTORIAL_MINECRAFT_VERSION: String = "v1.21.1"

/**
 * 教學的 Minecraft 章節中每個寫著版本的位置與應有的版本，不含與平台無關的函式庫。
 *
 * @param libraries `gradle/libs.versions.toml` 的版本。
 * @param minecraft 所有 Minecraft 版本共用的 catalog 與 [TUTORIAL_MINECRAFT_VERSION] 的 catalog 的版本。
 * @return 全部位置。
 * @throws IllegalArgumentException catalog 缺少需要的版本。
 */
internal fun minecraftTutorialVersions(libraries: Map<String, String>, minecraft: Map<String, String>): List<TutorialVersion> {
    val mod = libraries.releasedVersion("minecraft-mod-version")
    val minecraftVersion = minecraft.requiredVersion("minecraft")
    return listOf(
        TutorialVersion("id(\"fabric-loom\") version \"", minecraft.requiredVersion("fabric-loom")),
        TutorialVersion("\"com.mojang:minecraft:", minecraftVersion),
        TutorialVersion("\"net.fabricmc:fabric-loader:", minecraft.requiredVersion("fabric-loader")),
        TutorialVersion("\"net.fabricmc.fabric-api:fabric-api:", minecraft.requiredVersion("fabric-api-compile")),
        TutorialVersion("\"net.fabricmc:fabric-language-kotlin:", minecraft.requiredVersion("fabric-language-kotlin-compile")),
        TutorialVersion("\"com.doublemoon1119.mahjongcraft:mahjong-minecraft-api:", mod),
        TutorialVersion("\"maven.modrinth:mahjongcraft:", mod?.let { "$it+$minecraftVersion-fabric" }),
        TutorialVersion("\"mahjongcraft\": \"", mod?.let { "~$it" }),
        TutorialVersion("\"minecraft\": \"", minecraft.requiredVersion("require-fabric-minecraft")),
        TutorialVersion("\"fabric-language-kotlin\": \"", minecraft.requiredVersion("require-fabric-language-kotlin")),
        TutorialVersion("versionRange = \"", mod?.let(MahjongCraftDependencyRange::maven)),
    )
}
