package com.doublemoon1119.mahjongcraft.platform.minecraft.api.tile.v0

/**
 * 一張麻將牌在世界中的尺寸，以 block 為單位。
 *
 * 牌的模型是 12×16×8 模型單位。[BASE] 是縮放 `1.0` 時的尺寸；規則可以用 [TableTileLayoutProfile.tileScale] 把桌上的牌
 * 整體縮小，例如牌數很多、標準尺寸的牌牆排不下的規則。
 *
 * @property width 牌的寬度。
 * @property height 牌的高度，直立時朝上、平放時朝向牌的上端。
 * @property depth 牌的厚度。
 * @property padding 相鄰兩張牌之間的小間距，避免牌面重疊閃爍。
 */
data class MahjongTileSize(val width: Double, val height: Double, val depth: Double, val padding: Double) {
    init {
        require(width > 0.0 && height > 0.0 && depth > 0.0 && padding >= 0.0) { "Tile sizes must be positive: $this" }
    }

    /**
     * @param scale 縮放倍率。
     * @return 四個尺寸都乘上 [scale] 的尺寸。
     */
    fun scaled(scale: Double): MahjongTileSize = MahjongTileSize(width * scale, height * scale, depth * scale, padding * scale)

    /** 縮放 `1.0` 時的尺寸。 */
    companion object {
        /** 模型單位換算成 block 的倍率。 */
        private const val MODEL_SCALE: Double = 0.15

        /** 一個模型單位。 */
        private const val MODEL_UNIT: Double = 1.0 / 16.0

        /** 縮放 `1.0` 時的尺寸。 */
        val BASE: MahjongTileSize = MahjongTileSize(
            width = 12.0 * MODEL_UNIT * MODEL_SCALE,
            height = 16.0 * MODEL_UNIT * MODEL_SCALE,
            depth = 8.0 * MODEL_UNIT * MODEL_SCALE,
            padding = 0.0025,
        )
    }
}
