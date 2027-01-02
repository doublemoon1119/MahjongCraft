package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.vanilla

import net.minecraft.core.Direction

/**
 * 最接近指定向量的方向。
 *
 * @param x 東西向的分量。
 * @param y 垂直的分量。
 * @param z 南北向的分量。
 * @return 六個方向之一。
 */
internal fun nearestDirection(x: Double, y: Double, z: Double): Direction = Direction.getApproximateNearest(x, y, z)
