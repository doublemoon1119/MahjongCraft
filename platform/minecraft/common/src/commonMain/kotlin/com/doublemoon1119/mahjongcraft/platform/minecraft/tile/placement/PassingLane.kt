package com.doublemoon1119.mahjongcraft.platform.minecraft.tile.placement

import com.doublemoon1119.mahjongcraft.platform.minecraft.api.tile.v0.TableTileLayoutProfileDefinition

/**
 * 牌放在正要交給其他玩家的走道上，見 [TableTileLayoutProfileDefinition.passingAreaIds]。各家的走道繞著桌心圍成一圈，
 * 交給其他玩家時沿著這一圈繞過桌角。
 *
 * @property centerX 桌心的世界 X 座標。
 * @property centerZ 桌心的世界 Z 座標。
 */
data class PassingLane(val centerX: Double, val centerZ: Double)
