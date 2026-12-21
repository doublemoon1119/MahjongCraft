package com.doublemoon1119.mahjongcraft.buildlogic.platform.minecraft.packaging

/**
 * 第三方 mod 宣告依賴 MahjongCraft 的版本範圍，寫法見 `docs/contributing/versioning.md` 的 Depending on MahjongCraft。
 *
 * - 下限是建置時的 MahjongCraft 版本，不含 `+` 之後的建置資訊。
 * - 上限排除下一個不相容系列與它的所有預發布版本：主版本為 0 時是下一個次版本，否則是下一個主版本。
 */
object MahjongCraftDependencyRange {
    /** 解析版本開頭的 `MAJOR.MINOR.PATCH`。 */
    private val RELEASE = Regex("""^(\d+)\.(\d+)\.(\d+)""")

    /**
     * Fabric `fabric.mod.json` 的範圍，例如 `>=0.4.0 <0.5.0-`。
     *
     * @param version MahjongCraft 的版本。
     * @return Fabric Loader 的版本條件。
     */
    fun fabric(version: String): String = ">=${lowerBound(version)} <${nextIncompatible(version)}-"

    /**
     * Forge `mods.toml` 與 NeoForge `neoforge.mods.toml` 的範圍，例如 `[0.4.0,0.5.0-alpha)`。
     *
     * @param version MahjongCraft 的版本。
     * @return Maven 版本範圍。
     */
    fun maven(version: String): String = "[${lowerBound(version)},${nextIncompatible(version)}-alpha)"

    /**
     * 去掉建置資訊後的版本。
     *
     * @param version MahjongCraft 的版本。
     * @return 範圍的下限。
     */
    private fun lowerBound(version: String): String = version.substringBefore('+')

    /**
     * 下一個不相容系列的第一個正式版本。
     *
     * @param version MahjongCraft 的版本。
     * @return 例如 `0.4.2` 時為 `0.5.0`，`1.2.0` 時為 `2.0.0`。
     * @throws IllegalArgumentException 版本不是以 `MAJOR.MINOR.PATCH` 開頭。
     */
    private fun nextIncompatible(version: String): String {
        val (major, minor) = requireNotNull(RELEASE.find(version)) { "Not a semantic version: $version" }.destructured
        return if (major == "0") "0.${minor.toInt() + 1}.0" else "${major.toInt() + 1}.0.0"
    }
}
