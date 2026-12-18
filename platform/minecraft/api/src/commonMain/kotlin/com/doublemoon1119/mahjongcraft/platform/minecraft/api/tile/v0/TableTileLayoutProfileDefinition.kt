package com.doublemoon1119.mahjongcraft.platform.minecraft.api.tile.v0

import com.doublemoon1119.mahjongcraft.logic.id.NamespacedId

/**
 * 將規則模組 ID 綁定到桌面牌位配置，並說明桌面最多要容納多少移出手牌的牌。
 *
 * @property ruleModuleId 適用規則模組的穩定識別碼。
 * @property profile 該規則的桌面牌位配置。
 * @property setAsideTileLimit 一位玩家在一局中最多移出手牌、擺在副露後面的牌數，例如台灣麻將的八張花牌。
 * 檢查桌面擺放時用它算出最擠的情況。規則不移出牌時為 `0`。
 * @property passingAreaIds 正在交給其他玩家的牌所在的玩家牌區，例如四川麻將換三張時換出去的牌。
 * - 這些牌區的牌背面朝上、與牌牆同樣擺法，放在持有人手牌前方、手牌與牌牆之間的走道，不擺在副露後面，也不計入 [setAsideTileLimit]。
 * - 牌從一位玩家的走道交給其他玩家時升到空中，沿各家走道圍成的一圈繞過桌角，到對方的走道上落下。交給對家時繞過兩個桌角。
 * - 規則應讓這些牌區的牌面不公開。
 */
data class TableTileLayoutProfileDefinition(
    val ruleModuleId: String,
    val profile: TableTileLayoutProfile,
    val setAsideTileLimit: Int = 0,
    val passingAreaIds: Set<String> = emptySet(),
) {
    init {
        require(setAsideTileLimit >= 0) { "Set-aside tile limit must not be negative: $setAsideTileLimit" }
        passingAreaIds.forEach { NamespacedId.requireValid(it) { "Passing area ID must be namespaced: $it" } }
    }
}
