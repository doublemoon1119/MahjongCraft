package com.doublemoon1119.mahjongcraft.buildlogic.verification

import com.doublemoon1119.mahjongcraft.buildlogic.platform.minecraft.packaging.MahjongCraftDependencyRange

/**
 * 教學頁面中寫著版本的位置。
 *
 * @property before 版本前面的文字，包含開頭的引號。
 * @property version 應有的版本。MahjongCraft 自己的版本還在開發時為 null，頁面保留上一個發布的版本。
 */
internal data class TutorialVersion(val before: String, val version: String?)

/** 教學的 Minecraft 章節使用的 Minecraft 版本，與 `gradle/platform/minecraft` 中的資料夾同名。 */
internal const val TUTORIAL_MINECRAFT_VERSION: String = "v1.21.1"

/** 版本本身，到結尾引號為止。 */
private const val VERSION_PATTERN = "([^\"\\n]+)(?=\")"

/** 一定要列在 [tutorialVersions] 中的寫法：Gradle 外掛與依賴的版本。 */
private val VERSIONED_CODE = Regex("(?:\\) version \"|\"[\\w.-]+:[\\w.-]+:)$VERSION_PATTERN")

/** version catalog 中的一個版本，例如 `kotlin = "2.4.20"`。 */
private val CATALOG_VERSION = Regex("^([\\w.-]+) = \"([^\"]*)\"", RegexOption.MULTILINE)

/**
 * 讀取一份 version catalog 的 `[versions]`。
 *
 * @param text catalog 的內容。
 * @return 以名稱為 key 的版本。
 */
internal fun catalogVersions(text: String): Map<String, String> = CATALOG_VERSION
    .findAll(text.replace("\r\n", "\n").substringAfter("[versions]").substringBefore("\n["))
    .associate { it.groupValues[1] to it.groupValues[2] }

/**
 * 教學頁面中每個寫著版本的位置與應有的版本。
 *
 * @param libraries `gradle/libs.versions.toml` 的版本。
 * @param minecraft [TUTORIAL_MINECRAFT_VERSION] 的 catalog 的版本。
 * @return 全部位置。
 * @throws IllegalArgumentException catalog 缺少需要的版本。
 */
internal fun tutorialVersions(libraries: Map<String, String>, minecraft: Map<String, String>): List<TutorialVersion> {
    fun Map<String, String>.version(name: String): String = requireNotNull(get(name)) { "The version catalogs have no $name" }

    /** 已發布的版本；還在開發時為 null。 */
    fun released(name: String): String? = libraries.version(name).takeUnless { it.endsWith("-SNAPSHOT") }

    val extensionApi = released("extension-api-version")
    val mod = released("minecraft-mod-version")
    val minecraftVersion = minecraft.version("minecraft")
    return listOf(
        TutorialVersion("kotlin(\"jvm\") version \"", libraries.version("kotlin")),
        TutorialVersion("kotlin(\"plugin.serialization\") version \"", libraries.version("kotlin")),
        TutorialVersion("\"org.jetbrains.kotlinx:kotlinx-serialization-json:", libraries.version("kotlinx-serialization")),
        TutorialVersion("\"org.jetbrains.kotlinx:kotlinx-coroutines-test:", libraries.version("kotlinx-coroutines")),
        TutorialVersion("\"com.doublemoon1119.mahjongcraft:mahjong-extension-api:", extensionApi),
        TutorialVersion("\"com.doublemoon1119.mahjongcraft:mahjong-extension-testing:", extensionApi),
        TutorialVersion("id(\"fabric-loom\") version \"", libraries.version("fabric-loom")),
        TutorialVersion("\"com.mojang:minecraft:", minecraftVersion),
        TutorialVersion("\"net.fabricmc:fabric-loader:", minecraft.version("fabric-loader")),
        TutorialVersion("\"net.fabricmc.fabric-api:fabric-api:", minecraft.version("fabric-api-compile")),
        TutorialVersion("\"net.fabricmc:fabric-language-kotlin:", minecraft.version("fabric-language-kotlin-compile")),
        TutorialVersion("\"com.doublemoon1119.mahjongcraft:mahjong-minecraft-api:", mod),
        TutorialVersion("\"maven.modrinth:mahjongcraft:", mod?.let { "$it+$minecraftVersion-fabric" }),
        TutorialVersion("\"mahjongcraft\": \"", mod?.let { "~$it" }),
        TutorialVersion("\"minecraft\": \"", minecraft.version("require-fabric-minecraft")),
        TutorialVersion("\"fabric-language-kotlin\": \"", minecraft.version("require-fabric-language-kotlin")),
        TutorialVersion("versionRange = \"", mod?.let(MahjongCraftDependencyRange::maven)),
    )
}

/**
 * 把一頁中的版本換成應有的版本。
 *
 * @param text 頁面的內容。
 * @param versions 每個寫著版本的位置。
 * @return 更新後的內容。版本都正確時與 [text] 相同。
 */
internal fun updateTutorialVersions(text: String, versions: List<TutorialVersion>): String = versions.fold(text) { current, place ->
    if (place.version == null) current else place.pattern().replace(current) { place.before + place.version }
}

/**
 * 找出教學頁面中的版本問題。
 *
 * @param pages 以路徑為 key 的頁面內容。
 * @param versions 每個寫著版本的位置。
 * @return 每個問題一行：與 catalog 不同的版本、沒有列出的版本，以及哪一頁都沒有的位置。沒有問題時為空。
 */
internal fun tutorialVersionProblems(pages: Map<String, String>, versions: List<TutorialVersion>): List<String> {
    val differences = pages.flatMap { (page, text) ->
        versions.filter { it.version != null }.flatMap { place ->
            place.pattern().findAll(text).filter { it.groupValues[1] != place.version }.map {
                "$page:${text.lineAt(it)}: ${it.groupValues[1]} should be ${place.version}; run updateTutorialVersions"
            }
        }
    }
    val unlisted = pages.flatMap { (page, text) ->
        VERSIONED_CODE.findAll(text)
            .filter { match -> versions.none { place -> match.versionStart().let { text.startsWith(place.before, it - place.before.length) } } }
            .map { "$page:${text.lineAt(it)}: ${it.value} is not listed in TutorialVersions.kt, so nothing keeps it up to date" }
    }
    val unused = versions.filter { place -> pages.values.none { place.before in it } }.map { "No page contains ${it.before}; remove it from TutorialVersions.kt" }
    return differences + unlisted + unused
}

/** 比對這個位置與它的版本；版本在第一個群組。 */
private fun TutorialVersion.pattern(): Regex = Regex(Regex.escape(before) + VERSION_PATTERN)

/** 版本在頁面中開始的位置。 */
private fun MatchResult.versionStart(): Int = range.last + 1 - groupValues[1].length

/** 一個比對結果所在的行號，從 1 開始。 */
private fun String.lineAt(match: MatchResult): Int = take(match.range.first).count { it == '\n' } + 1
