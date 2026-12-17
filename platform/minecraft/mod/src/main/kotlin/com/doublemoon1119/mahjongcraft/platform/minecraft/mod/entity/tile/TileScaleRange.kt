package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.tile

import com.doublemoon1119.mahjongcraft.platform.minecraft.api.tile.v0.TableTileLayoutProfile

/**
 * 判斷保存或指定的牌縮放倍率是否在支援範圍內。
 *
 * @receiver 牌相對標準大小的縮放倍率。
 * @return 介於 [TableTileLayoutProfile.MIN_TILE_SCALE] 與 `1.0` 之間的有限值時為 `true`。
 */
internal fun Double.isValidTileScale(): Boolean = isFinite() && this in TableTileLayoutProfile.MIN_TILE_SCALE..1.0
