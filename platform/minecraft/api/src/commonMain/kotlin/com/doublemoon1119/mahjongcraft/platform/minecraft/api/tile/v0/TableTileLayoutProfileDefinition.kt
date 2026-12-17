package com.doublemoon1119.mahjongcraft.platform.minecraft.api.tile.v0

/**
 * 將規則模組 ID 綁定到桌面牌位配置，並說明桌面最多要容納多少移出手牌的牌。
 *
 * @property ruleModuleId 適用規則模組的穩定識別碼。
 * @property profile 該規則的桌面牌位配置。
 * @property setAsideTileLimit 一位玩家在一局中最多移出手牌、擺在副露後面的牌數，例如台灣麻將的八張花牌。
 * 檢查桌面擺放時用它算出最擠的情況。規則不移出牌時為 `0`。
 */
data class TableTileLayoutProfileDefinition(
    val ruleModuleId: String,
    val profile: TableTileLayoutProfile,
    val setAsideTileLimit: Int = 0,
) {
    init {
        require(setAsideTileLimit >= 0) { "Set-aside tile limit must not be negative: $setAsideTileLimit" }
    }
}
