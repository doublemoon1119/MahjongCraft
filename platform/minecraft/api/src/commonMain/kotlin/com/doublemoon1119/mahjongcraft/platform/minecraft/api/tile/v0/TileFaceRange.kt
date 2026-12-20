package com.doublemoon1119.mahjongcraft.platform.minecraft.api.tile.v0

/**
 * 一段連續的牌，畫成「第一張牌面 ~ 最後一張牌面」，例如用一萬到九萬代表整個萬子。
 *
 * @property firstAssetKey 第一張的牌面素材 key。
 * @property lastAssetKey 最後一張的牌面素材 key。
 */
data class TileFaceRange(
    val firstAssetKey: String,
    val lastAssetKey: String,
) {
    init {
        require(firstAssetKey.isNotBlank()) { "Tile face range first asset key must not be blank" }
        require(lastAssetKey.isNotBlank()) { "Tile face range last asset key must not be blank" }
    }
}
